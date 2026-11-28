package org.example.rsis.application.sync;

import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.port.persistence.StoreCatalogRepository.SourceRecordDetail;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.SourcePriority;
import org.example.rsis.domain.sync.StoreValueResolver;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * 관리자 매장 병합: 같은 가게가 매장 두 곳으로 들어간 경우(출처 원본의 중복 등)를 하나로 합친다. {@code SYSTEM_ADMIN} 전용.
 *
 * <ol>
 *   <li>없어지는 매장의 출처 레코드·메뉴·리뷰·즐겨찾기·매장 관리자·관리자 수정값을 남길 매장으로 옮긴다
 *       (즐겨찾기 등 같은 키가 이미 있으면 남길 매장 쪽을 유지).</li>
 *   <li>옮겨 온 출처 레코드의 값으로 남길 매장의 <b>빈 칸만</b> 채운다. 남길 매장의 기존 대표값은 바꾸지 않는다.</li>
 *   <li>없어지는 매장은 숨긴다({@code deleted_at}). 같은 출처 레코드가 옮겨졌으므로 재동기화로 되살아나지 않는다.</li>
 *   <li>두 매장의 인증 배지를 다시 계산한다.</li>
 * </ol>
 *
 * 같은 출처 레코드가 한 매장에 여럿 붙으면 먼저 연결된 레코드가 그 출처의 대표가 된다({@link CatalogImportService}).
 */
public final class StoreMergeService {

    public record MergeResult(long keptStoreId, int movedSourceRecords, int linkedSources) { }

    private final TransactionRunner tx;
    private final AccessGuard access;
    private final StoreCatalogRepository catalog;
    private final SourcePayloadDecoder decoder;
    private final StoreValueResolver values;
    private final Clock clock;

    public StoreMergeService(TransactionRunner tx, AccessGuard access, StoreCatalogRepository catalog,
                             SourcePayloadDecoder decoder, SourcePriority priority, Clock clock) {
        this.tx = tx;
        this.access = access;
        this.catalog = catalog;
        this.decoder = decoder;
        this.values = new StoreValueResolver(priority);
        this.clock = clock;
    }

    public MergeResult merge(Optional<UserSession> session, long keepStoreId, long removeStoreId) {
        if (keepStoreId == removeStoreId) {
            throw new IllegalArgumentException("같은 매장끼리는 병합할 수 없습니다.");
        }
        return tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            var keep = catalog.findStoreState(keepStoreId).orElseThrow(() -> new IllegalStateException("남길 매장이 없습니다."));
            if (keep.deleted()) {
                throw new IllegalStateException("숨긴 매장으로는 병합할 수 없습니다.");
            }
            var remove = catalog.findStoreState(removeStoreId).orElseThrow(() -> new IllegalStateException("합칠 매장이 없습니다."));
            if (keep.manual() || remove.manual() || remove.deleted()) {
                throw new IllegalStateException("공개 중인 공공데이터 매장끼리만 병합할 수 있습니다.");
            }
            List<SourceRecordDetail> moved = catalog.findLinkedRecords(removeStoreId);
            Instant now = clock.instant();

            catalog.moveStoreReferences(removeStoreId, keepStoreId);
            for (SourceRecordDetail record : moved) {
                ImportedStoreRecord incoming = decoder.decode(record.source(), record.payload());
                var state = catalog.findStoreState(keepStoreId).orElseThrow();
                var fields = values.fieldsToWrite(incoming, state.blank(), state.overridden(), state.linkedSources());
                fields.retainAll(state.blank());
                catalog.writeStoreFields(keepStoreId, incoming, fields, now);
            }
            catalog.hideStore(removeStoreId, session.orElseThrow().userId(), now);
            catalog.refreshCertifications(keepStoreId);
            catalog.refreshCertifications(removeStoreId);
            int linked = catalog.findStoreSnapshot(keepStoreId).map(s -> s.linkedSources().size()).orElse(0);
            return new MergeResult(keepStoreId, moved.size(), linked);
        });
    }
}
