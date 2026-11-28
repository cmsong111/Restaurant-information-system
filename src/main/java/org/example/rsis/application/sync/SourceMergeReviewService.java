package org.example.rsis.application.sync;

import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.port.persistence.StoreCatalogRepository.SourceRecordDetail;
import org.example.rsis.application.port.persistence.StoreCatalogRepository.StoreSnapshot;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.sync.ImportPolicy;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.MatchStatus;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SourcePriority;
import org.example.rsis.domain.sync.StoreMatcher;
import org.example.rsis.domain.sync.StoreValueResolver;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * 출처 병합 검토(Figma {@code Widget/SourceMergeCard}, 25-829). 자동 연결하기 애매해 {@code PENDING_REVIEW}로 남은
 * 출처 레코드를 시스템 관리자가 확정한다. 모든 작업은 {@code SYSTEM_ADMIN}만 할 수 있다.
 *
 * <ul>
 *   <li>같은 매장으로 연결: 후보 매장에 {@code LINKED}, 필드별 우선순위로 대표값 반영, 배지 재계산</li>
 *   <li>별도 매장으로 유지: {@link ImportPolicy#CREATE_OR_ENRICH} 출처면 새 매장을 만들어 연결,
 *       {@link ImportPolicy#ENRICH_EXISTING_ONLY} 출처면 {@code REJECTED_MERGE}로 닫는다</li>
 *   <li>연결 해제: 방금 연결한 레코드를 다시 검토 대기로 돌리고 배지를 재계산한다. 연결 때 빈 칸에 채운 값은 되돌리지 않는다</li>
 * </ul>
 *
 * 후보 매장은 저장하지 않고 화면을 열 때마다 {@link StoreMatcher}로 다시 계산한다(그 사이 다른 병합으로 후보가 바뀔 수 있다).
 */
public final class SourceMergeReviewService {

    /** 검토 카드 한쪽 면. */
    public record Side(String sourceLabel, String name, String address, String detail) { }

    /**
     * @param storeId 후보 매장. 지금 후보가 없으면 빈 값(별도 매장으로만 처리 가능)
     */
    public record Candidate(long recordId, PublicDataSource source, Side incoming, Optional<Long> storeId,
                            Optional<Side> store, Optional<BigDecimal> confidence, String basis) { }

    public enum Outcome { LINKED, SEPARATED, REJECTED }

    /** @param linkedSources 처리 후 매장에 연결된 출처 수 */
    public record Resolution(Outcome outcome, Optional<Long> storeId, int linkedSources) { }

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final TransactionRunner tx;
    private final AccessGuard access;
    private final StoreCatalogRepository catalog;
    private final SourcePayloadDecoder decoder;
    private final StoreValueResolver values;
    private final Clock clock;

    public SourceMergeReviewService(TransactionRunner tx, AccessGuard access, StoreCatalogRepository catalog,
                                    SourcePayloadDecoder decoder, SourcePriority priority, Clock clock) {
        this.tx = tx;
        this.access = access;
        this.catalog = catalog;
        this.decoder = decoder;
        this.values = new StoreValueResolver(priority);
        this.clock = clock;
    }

    public PageResult<Candidate> pending(Optional<UserSession> session, PageRequest page) {
        return tx.readOnly(() -> {
            access.requireSystemAdmin(session);
            PageResult<SourceRecordDetail> records = catalog.findPendingReviews(page);
            if (records.items().isEmpty()) {
                return records.map(r -> (Candidate) null);
            }
            var matcher = new StoreMatcher(catalog.loadMatchCandidates());
            return records.map(record -> candidate(record, matcher));
        });
    }

    public Resolution link(Optional<UserSession> session, long recordId, long storeId) {
        return tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            SourceRecordDetail record = pendingRecord(recordId);
            var state = catalog.findStoreState(storeId)
                    .orElseThrow(() -> new IllegalStateException("후보 매장이 없습니다."));
            if (state.manual()) {
                throw new IllegalStateException("직접 등록한 매장에는 공공데이터 출처를 연결할 수 없습니다.");
            }
            if (state.linkedSources().contains(record.source())) {
                throw new IllegalStateException("이미 같은 출처가 연결된 매장입니다.");
            }
            catalog.setSourceRecordLink(recordId, storeId, MatchStatus.LINKED);
            if (!state.deleted()) {
                ImportedStoreRecord incoming = decoder.decode(record.source(), record.payload());
                var linked = EnumSet.noneOf(PublicDataSource.class);
                linked.addAll(state.linkedSources());
                linked.add(record.source());
                catalog.writeStoreFields(storeId, incoming,
                        values.fieldsToWrite(incoming, state.blank(), state.overridden(), linked), clock.instant());
            }
            catalog.refreshCertifications(storeId);
            return new Resolution(Outcome.LINKED, Optional.of(storeId), linkedCount(storeId));
        });
    }

    public Resolution keepSeparate(Optional<UserSession> session, long recordId) {
        return tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            SourceRecordDetail record = pendingRecord(recordId);
            if (record.source().importPolicy() == ImportPolicy.ENRICH_EXISTING_ONLY) {
                catalog.setSourceRecordLink(recordId, null, MatchStatus.REJECTED_MERGE);
                return new Resolution(Outcome.REJECTED, Optional.empty(), 0);
            }
            Instant now = clock.instant();
            long storeId = catalog.createStore(decoder.decode(record.source(), record.payload()), now);
            catalog.setSourceRecordLink(recordId, storeId, MatchStatus.LINKED);
            catalog.refreshCertifications(storeId);
            return new Resolution(Outcome.SEPARATED, Optional.of(storeId), 1);
        });
    }

    /** 연결을 되돌려 다시 검토 대기로 둔다. */
    public void unlink(Optional<UserSession> session, long recordId) {
        tx.writeTx(() -> {
            access.requireSystemAdmin(session);
            SourceRecordDetail record = catalog.findSourceRecordById(recordId)
                    .filter(r -> r.matchStatus() == MatchStatus.LINKED && r.storeId() != null)
                    .orElseThrow(() -> new IllegalStateException("연결된 출처 레코드가 아닙니다."));
            catalog.setSourceRecordLink(recordId, null, MatchStatus.PENDING_REVIEW);
            catalog.refreshCertifications(record.storeId());
            return null;
        });
    }

    private SourceRecordDetail pendingRecord(long recordId) {
        return catalog.findSourceRecordById(recordId)
                .filter(r -> r.matchStatus() == MatchStatus.PENDING_REVIEW)
                .orElseThrow(() -> new IllegalStateException("이미 처리된 병합 후보입니다."));
    }

    private int linkedCount(long storeId) {
        return catalog.findStoreSnapshot(storeId).map(s -> s.linkedSources().size()).orElse(0);
    }

    private Candidate candidate(SourceRecordDetail record, StoreMatcher matcher) {
        ImportedStoreRecord incoming = decoder.decode(record.source(), record.payload());
        StoreMatcher.Result match = matcher.match(incoming);
        Optional<StoreSnapshot> store = match.storeId().flatMap(catalog::findStoreSnapshot);
        String keyLabel = record.source() == PublicDataSource.BUSAN_FOOD ? "UC_SEQ: " + record.externalKey() : "키 " + shortKey(record.externalKey());
        String day = incoming.sourceUpdatedAt().map(t -> " · 기준일 " + LocalDate.ofInstant(t, SEOUL)).orElse("");
        var incomingSide = new Side(label(record.source()), incoming.name(), address(incoming.roadAddress(), incoming.jibunAddress()),
                join(incoming.phone(), keyLabel) + day);
        return new Candidate(record.id(), record.source(), incomingSide, store.map(StoreSnapshot::id),
                store.map(SourceMergeReviewService::storeSide),
                match.kind() == StoreMatcher.Kind.NONE ? record.confidence() : match.confidence(),
                match.kind() == StoreMatcher.Kind.NONE ? "지금은 같은 매장 후보가 없습니다" : match.basis());
    }

    private static Side storeSide(StoreSnapshot s) {
        List<String> sources = s.linkedSources().stream().map(SourceMergeReviewService::label).toList();
        String header = sources.isEmpty() ? "STORE #" + s.id() : String.join(" · ", sources);
        String detail = join(s.phone(), "STORE #" + s.id()) + (s.deleted() ? " · 숨김" : "");
        return new Side(header, s.name(), address(s.roadAddress(), s.jibunAddress()), detail);
    }

    private static String label(PublicDataSource source) {
        return source.displayName() + " (" + source.datasetId() + ")";
    }

    private static String address(String road, String jibun) {
        return road != null && !road.isBlank() ? road : jibun == null ? "주소 없음" : jibun;
    }

    private static String join(String first, String second) {
        return first == null || first.isBlank() ? second : first + " · " + second;
    }

    private static String shortKey(String key) {
        return key.length() <= 12 ? key : key.substring(0, 12) + "…";
    }
}
