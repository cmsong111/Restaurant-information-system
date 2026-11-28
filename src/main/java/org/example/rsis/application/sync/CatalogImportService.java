package org.example.rsis.application.sync;

import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.ImportPolicy;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.MatchStatus;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SourcePriority;
import org.example.rsis.domain.sync.StoreMatcher;
import org.example.rsis.domain.sync.StoreValueResolver;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 검증을 마친 출처 레코드 전체를 한 트랜잭션으로 카탈로그에 반영한다. 음식점 1개에 출처 레코드 N개가 연결되고,
 * 같은 입력을 다시 넣어도 중복 없이 변경분만 반영한다.
 *
 * <ul>
 *   <li>이미 아는 {@code (source, externalKey)}: 연결은 그대로 둔다(다시 매칭하지 않는다). 해시가 같으면 확인 시각만,
 *       다르면 출처 레코드와 — {@code LINKED}일 때 — 음식점 대표값을 갱신</li>
 *   <li>처음 보는 키: {@link StoreMatcher}로 기존 음식점과 비교
 *     <ul>
 *       <li>자동 연결 → 기존 음식점에 {@code LINKED}, 대표값 반영, 인증 배지 재계산</li>
 *       <li>애매함 → 음식점 없이 {@code PENDING_REVIEW}로 저장(관리자 병합 검토)</li>
 *       <li>후보 없음 → {@link ImportPolicy#CREATE_OR_ENRICH}면 새 음식점, {@link ImportPolicy#ENRICH_EXISTING_ONLY}면 건너뜀</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * <p>대표값은 {@link StoreValueResolver}가 필드별 출처 우선순위({@link SourcePriority})와 관리자 수정({@code STORE_OVERRIDE})을
 * 보고 고른다. 출처 값이 비어 있으면 기존 값을 지우지 않는다. 삭제한 음식점({@code deleted_at})은 다시 만들지도 갱신하지도 않고,
 * 출처 레코드에는 해시·확인 시각을 남겨 이력을 보존한다. 이번 수집에 빠진 레코드는 폐업으로 처리하지 않는다.
 */
public final class CatalogImportService {

    /**
     * @param inserted  새로 만든 음식점
     * @param linked    기존 음식점에 새로 연결한 출처 레코드
     * @param pending   관리자 검토 대기로 저장한 출처 레코드
     * @param skipped   매칭되지 않았고 출처 정책상 음식점을 만들지 않은 레코드(저장하지 않음)
     * @param updated   내용이 바뀐 기존 출처 레코드
     * @param unchanged 내용이 같은 기존 출처 레코드
     */
    public record ImportResult(int inserted, int linked, int pending, int skipped, int updated, int unchanged) {
        public int total() {
            return inserted + linked + pending + skipped + updated + unchanged;
        }
    }

    private final TransactionRunner tx;
    private final StoreCatalogRepository catalog;
    private final StoreValueResolver values;
    private final Clock clock;

    public CatalogImportService(TransactionRunner tx, StoreCatalogRepository catalog, Clock clock) {
        this(tx, catalog, new DefaultSourcePriority(), clock);
    }

    public CatalogImportService(TransactionRunner tx, StoreCatalogRepository catalog, SourcePriority priority, Clock clock) {
        this.tx = tx;
        this.catalog = catalog;
        this.values = new StoreValueResolver(priority);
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
            var counter = new Counter();
            StoreMatcher matcher = null; // 처음 보는 레코드가 있을 때만 후보를 읽는다.
            for (ImportedStoreRecord record : records) {
                var existing = catalog.findSourceRecord(source, record.externalKey());
                if (existing.isPresent()) {
                    var known = existing.get();
                    if (Objects.equals(known.contentHash(), record.contentHash())) {
                        catalog.touchSourceRecord(known.id(), now);
                        counter.unchanged++;
                    } else {
                        catalog.updateSourceRecord(known.id(), record, now);
                        if (known.matchStatus() == MatchStatus.LINKED && known.storeId() != null) {
                            // 같은 출처가 한 매장에 여럿 붙어 있으면(병합한 중복) 대표 레코드만 덮어쓰고 나머지는 빈 칸만 채운다.
                            boolean primary = catalog.primarySourceRecordId(known.storeId(), source) == known.id();
                            applyValues(known.storeId(), record, now, !primary);
                        }
                        counter.updated++;
                    }
                    continue;
                }
                if (matcher == null) {
                    matcher = new StoreMatcher(catalog.loadMatchCandidates());
                }
                importNew(source, record, matcher, counter, now);
            }
            return counter.result();
        });
    }

    /** 유효한 전체 수집 결과에만 누락 판정을 적용한다. */
    ImportResult applySnapshot(PublicDataSource source, List<ImportedStoreRecord> records) {
        return tx.writeTx(() -> {
            var result = apply(source, records);
            catalog.markMissing(source, records.stream().map(ImportedStoreRecord::externalKey).collect(Collectors.toSet()));
            return result;
        });
    }

    private void importNew(PublicDataSource source, ImportedStoreRecord record, StoreMatcher matcher, Counter counter,
                           Instant now) {
        StoreMatcher.Result match = matcher.match(record);
        switch (match.kind()) {
            case LINK -> {
                long storeId = match.storeId().orElseThrow();
                catalog.insertSourceRecord(record, storeId, MatchStatus.LINKED, match.confidence().orElse(null), now);
                applyValues(storeId, record, now, false);
                catalog.refreshCertifications(storeId);
                matcher.link(storeId, source);
                counter.linked++;
            }
            case REVIEW -> {
                catalog.insertSourceRecord(record, null, MatchStatus.PENDING_REVIEW, match.confidence().orElse(null), now);
                counter.pending++;
            }
            case NONE -> {
                if (source.importPolicy() == ImportPolicy.ENRICH_EXISTING_ONLY) {
                    counter.skipped++;
                    return;
                }
                long storeId = catalog.createStore(record, now);
                catalog.insertSourceRecord(record, storeId, MatchStatus.LINKED, null, now);
                catalog.refreshCertifications(storeId);
                matcher.add(new StoreMatcher.Candidate(storeId, record.name(), record.phone(), record.roadAddress(),
                        record.district(), record.coordinates(), Set.of(source)));
                counter.inserted++;
            }
        }
    }

    private void applyValues(long storeId, ImportedStoreRecord record, Instant now, boolean blankOnly) {
        catalog.findStoreState(storeId)
                .filter(state -> !state.deleted())
                .ifPresent(state -> {
                    var fields = values.fieldsToWrite(record, state.blank(), state.overridden(), state.linkedSources());
                    if (blankOnly) {
                        fields.retainAll(state.blank());
                    }
                    catalog.writeStoreFields(storeId, record, fields, now);
                });
    }

    private static final class Counter {
        int inserted;
        int linked;
        int pending;
        int skipped;
        int updated;
        int unchanged;

        ImportResult result() {
            return new ImportResult(inserted, linked, pending, skipped, updated, unchanged);
        }
    }
}
