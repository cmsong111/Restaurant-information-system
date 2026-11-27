package org.example.rsis.application.sync;

import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * 검증을 마친 출처 레코드 전체를 한 트랜잭션으로 카탈로그에 반영한다. 같은 입력을 다시 넣어도 중복 없이 변경분만 반영한다.
 *
 * <ul>
 *   <li>처음 보는 {@code (source, externalKey)}: 새 {@code STORE} + 연결된 출처 레코드</li>
 *   <li>해시가 같음: {@code last_seen_at}만 갱신</li>
 *   <li>해시가 다름: 출처 레코드 갱신, 연결된 음식점이 있으면 관리자 수정 필드를 제외하고 대표값 갱신</li>
 * </ul>
 *
 * <p>삭제한 음식점({@code deleted_at})은 다시 만들지도 갱신하지도 않는다. 출처 레코드에는 해시·확인 시각을 남겨 이력을 보존한다.
 * 출처에 이미지가 없는 음식점은 고정 seed 대체 이미지를 넣고, 출처 이미지가 빠져도 기존 이미지를 지우지 않는다.
 *
 * <p>첫 출처(부산맛집)는 모든 신규 레코드를 새 음식점으로 만든다. 두 번째 출처부터는 기존 음식점과의 매칭
 * ({@code StoreMatcher}, 병합 검토 대기)을 이 지점에 추가한다. 이번 수집에 빠진 레코드는 폐업으로 처리하지 않는다.
 */
public final class CatalogImportService {

    public record ImportResult(int inserted, int updated, int unchanged) {
        public int total() {
            return inserted + updated + unchanged;
        }
    }

    private final TransactionRunner tx;
    private final StoreCatalogRepository catalog;
    private final Clock clock;

    public CatalogImportService(TransactionRunner tx, StoreCatalogRepository catalog, Clock clock) {
        this.tx = tx;
        this.catalog = catalog;
        this.clock = clock;
    }

    public ImportResult apply(PublicDataSource source, List<ImportedStoreRecord> records) {
        for (ImportedStoreRecord r : records) {
            if (r.source() != source) {
                throw new IllegalArgumentException("다른 출처의 레코드가 섞였습니다: " + r.source() + " / " + r.externalKey());
            }
        }
        Instant now = clock.instant();
        return tx.writeTx(() -> {
            int inserted = 0;
            int updated = 0;
            int unchanged = 0;
            for (ImportedStoreRecord record : records) {
                var existing = catalog.findSourceRecord(source, record.externalKey());
                if (existing.isEmpty()) {
                    long storeId = catalog.createStore(record, now);
                    catalog.insertSourceRecord(record, storeId, now);
                    inserted++;
                } else if (Objects.equals(existing.get().contentHash(), record.contentHash())) {
                    catalog.touchSourceRecord(existing.get().id(), now);
                    unchanged++;
                } else {
                    Long storeId = existing.get().storeId();
                    if (storeId != null) {
                        catalog.updateStoreFromSource(storeId, record, catalog.findOverriddenFields(storeId), now);
                    }
                    catalog.updateSourceRecord(existing.get().id(), record, now);
                    updated++;
                }
            }
            return new ImportResult(inserted, updated, unchanged);
        });
    }
}
