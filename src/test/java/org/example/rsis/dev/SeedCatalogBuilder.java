package org.example.rsis.dev;

import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.application.port.persistence.StoreCatalogRepository;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.application.sync.SourceMergeReviewService;
import org.example.rsis.application.sync.StoreMergeService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.MatchStatus;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanKidsCardResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 개발용: 실측 공공데이터 세 출처로 초기 카탈로그를 만든다. 운영과 같은 반영·병합 서비스만 쓴다.
 *
 * <ol>
 *   <li>부산맛집정보 반영 — 큐레이션에서 남길 레코드를 먼저 넣어 그 출처의 대표가 되게 한다</li>
 *   <li>큐레이션 {@code MERGE}: 같은 가게 중복을 {@link StoreMergeService}로 합친다</li>
 *   <li>모범음식점 반영 → 큐레이션 {@code LINK}/{@code SEPARATE}로 검토 대기 확정</li>
 *   <li>아동급식카드 반영(보강 전용: 기존 매장과 맞는 곳만 배지) → 큐레이션 확정</li>
 *   <li>병합으로 숨긴 매장을 시드에서 지운다(초기 데이터에 숨김 행을 남기지 않음)</li>
 * </ol>
 */
final class SeedCatalogBuilder {

    static final String CURATION = "/seed/store-curation.txt";
    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));

    /**
     * @param categories {@code CATEGORY <출처> <키> <FoodType>} — 출처 소개 문구로 확인한 업종(출처가 업종을 주지 않아 ETC인 매장)
     * @param menus      {@code MENU <출처> <키> <대표 메뉴>} — 출처 소개 문구에 적힌 대표 요리(출처 대표메뉴 칸이 빈 매장)
     */
    record Curation(List<List<String>> merges, List<String[]> links, List<String[]> separates,
                    List<String[]> categories, List<String[]> menus) { }

    private final JpaTransactionRunner tx;
    private final StoreCatalogRepository catalog;
    private final CatalogImportService importer;
    private final StoreMergeService merger;
    private final SourceMergeReviewService review;
    private final List<String> report = new ArrayList<>();

    SeedCatalogBuilder(JpaTransactionRunner tx, Clock clock) {
        this.tx = tx;
        this.catalog = new JpaStoreCatalogRepository(tx);
        this.importer = new CatalogImportService(tx, catalog, clock);
        var access = new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole);
        SourcePayloadDecoder decoder = (source, payload) -> switch (source) {
            case BUSAN_FOOD -> new BusanFoodResponseParser().parseItem(payload);
            case BUSAN_EXEMPLARY -> new BusanExemplaryResponseParser().parseItem(payload);
            case BUSAN_KIDS_CARD -> new BusanKidsCardResponseParser().parseItem(payload);
        };
        this.merger = new StoreMergeService(tx, access, catalog, decoder, new DefaultSourcePriority(), clock);
        this.review = new SourceMergeReviewService(tx, access, catalog, decoder, new DefaultSourcePriority(), clock);
    }

    List<String> build() throws IOException {
        Curation curation = readCuration();

        List<ImportedStoreRecord> food = keepersFirst(PublicDataFixtures.busanFood(), curation.merges());
        report.add("부산맛집 " + importer.apply(PublicDataSource.BUSAN_FOOD, food));
        int merged = 0;
        for (List<String> group : curation.merges()) {
            PublicDataSource source = PublicDataSource.valueOf(group.get(0));
            long keep = storeOf(source, group.get(1));
            for (String key : group.subList(2, group.size())) {
                long remove = storeOf(source, key);
                if (remove != keep) {
                    merger.merge(ADMIN, keep, remove);
                    merged++;
                }
            }
        }
        report.add("중복 병합 " + merged + "건");
        // 병합으로 숨긴 매장은 참조가 모두 옮겨졌다. 다음 출처의 매칭 후보가 되지 않도록 바로 지운다.
        int removed = tx.writeTx(() -> tx.currentEntityManager()
                .createNativeQuery("DELETE FROM STORE WHERE deleted_at IS NOT NULL").executeUpdate());
        report.add("병합으로 숨긴 매장 정리 " + removed + "곳");

        report.add("모범음식점 " + importer.apply(PublicDataSource.BUSAN_EXEMPLARY, PublicDataFixtures.exemplary()));
        report.add("아동급식카드 " + importer.apply(PublicDataSource.BUSAN_KIDS_CARD, PublicDataFixtures.kidsCard()));
        resolve(curation);
        fill(curation);
        report.addAll(pendingReport());
        report.addAll(blankReport());
        return report;
    }

    /** 남은 검토 대기와 후보(큐레이션 작성용). */
    List<String> pendingReport() {
        var lines = new ArrayList<String>();
        var items = new ArrayList<SourceMergeReviewService.Candidate>();
        long total = 0;
        for (int number = 1; ; number++) {
            var page = review.pending(ADMIN, new org.example.rsis.domain.common.PageRequest(number, 200));
            total = page.totalCount();
            items.addAll(page.items());
            if (number >= page.totalPages()) {
                break;
            }
        }
        lines.add("검토 대기 " + total + "건");
        for (var c : items) {
            String key = tx.readOnly(() -> catalog.findSourceRecordById(c.recordId()).orElseThrow().externalKey());
            String target = c.storeId().map(id -> tx.readOnly(() -> catalog.findLinkedRecords(id).stream()
                    .map(r -> r.source() + " " + r.externalKey()).findFirst().orElse("STORE " + id))).orElse("-");
            lines.add("  PENDING " + c.source() + " " + key + " | " + c.incoming().name() + " | " + c.incoming().address()
                    + " | " + c.incoming().detail() + "  =>  " + c.store().map(s -> s.name() + " | " + s.address() + " | " + s.detail()).orElse("-")
                    + " [" + target + "] " + c.basis() + " " + c.confidence().map(Object::toString).orElse(""));
        }
        return lines;
    }

    /** 매장별로 비어 있는 대표값 통계. */
    List<String> blankReport() {
        return tx.readOnly(() -> {
            var em = tx.currentEntityManager();
            var lines = new ArrayList<String>();
            String[][] checks = {
                    {"매장", "1=1"},
                    {"전화 없음", "s.phone is null or s.phone = ''"},
                    {"좌표 없음", "s.latitude is null"},
                    {"영업시간 없음", "s.businessHours is null or s.businessHours = ''"},
                    {"소개 없음", "s.description is null"},
                    {"대표메뉴 없음", "s.representativeMenu is null or s.representativeMenu = ''"},
                    {"대체 이미지", "s.imageUrl like 'https://picsum.photos/seed/rsis-store-%'"},
                    {"업종 ETC", "s.categoryCode = 'ETC'"},
                    {"구·군 없음", "s.districtCode is null"},
                    {"부산맛집", "s.busanFood = true"},
                    {"모범음식점", "s.exemplary = true"},
                    {"아동급식카드", "s.kidsCard = true"},
            };
            for (String[] check : checks) {
                long n = em.createQuery("select count(s) from StoreEntity s where " + check[1], Long.class).getSingleResult();
                lines.add(check[0] + " " + n);
            }
            em.createQuery("""
                            select s.id, s.name, s.categoryCode, s.representativeMenu, s.description from StoreEntity s
                            where s.categoryCode = 'ETC' or s.representativeMenu is null or s.representativeMenu = ''
                            order by s.id""", Object[].class)
                    .getResultList()
                    .forEach(row -> {
                        String key = catalog.findLinkedRecords((Long) row[0]).stream()
                                .map(r -> r.source() + " " + r.externalKey()).findFirst().orElse("-");
                        String desc = row[4] == null ? "" : row[4].toString().replaceAll("\\s+", " ");
                        lines.add("  BLANK " + key + " | " + row[1] + " | " + row[2] + " | 메뉴=" + row[3]
                                + " | " + desc.substring(0, Math.min(90, desc.length())));
                    });
            return lines;
        });
    }

    /**
     * 출처 값으로 채울 수 없던 업종·대표 메뉴를 큐레이션 값으로 채운다. 그 출처 레코드가 업종(ETC)·메뉴를 주지 않으므로
     * 재동기화가 덮어쓰지 않는다(빈 출처 값은 기존 값을 지우지 않는 규칙).
     */
    private void fill(Curation curation) {
        tx.writeTxVoid(() -> {
            var em = tx.currentEntityManager();
            for (String[] c : curation.categories()) {
                org.example.rsis.domain.store.FoodType.valueOf(c[2]); // 오타 방지
                long store = catalog.findSourceRecord(PublicDataSource.valueOf(c[0]), c[1]).orElseThrow().storeId();
                em.createNativeQuery("UPDATE STORE SET category_code = :c WHERE id = :id AND category_code = 'ETC'")
                        .setParameter("c", c[2]).setParameter("id", store).executeUpdate();
            }
            for (String[] m : curation.menus()) {
                long store = catalog.findSourceRecord(PublicDataSource.valueOf(m[0]), m[1]).orElseThrow().storeId();
                em.createNativeQuery("UPDATE STORE SET representative_menu = :m WHERE id = :id "
                                + "AND (representative_menu IS NULL OR representative_menu = '')")
                        .setParameter("m", m[2]).setParameter("id", store).executeUpdate();
            }
        });
        report.add("큐레이션 업종 " + curation.categories().size() + "곳 · 대표메뉴 " + curation.menus().size() + "곳");
    }

    private void resolve(Curation curation) {
        for (String[] link : curation.links()) {
            var record = tx.readOnly(() -> catalog.findSourceRecord(PublicDataSource.valueOf(link[0]), link[1]));
            var target = storeOf(PublicDataSource.valueOf(link[2]), link[3]);
            record.filter(r -> r.matchStatus() == MatchStatus.PENDING_REVIEW).ifPresentOrElse(
                    r -> {
                        try {
                            review.link(ADMIN, r.id(), target);
                        } catch (IllegalStateException e) {
                            report.add("LINK 불가(" + e.getMessage() + "): " + String.join(" ", link));
                        }
                    },
                    () -> report.add("LINK 대상이 검토 대기가 아님: " + String.join(" ", link)));
        }
        for (String[] separate : curation.separates()) {
            var record = tx.readOnly(() -> catalog.findSourceRecord(PublicDataSource.valueOf(separate[0]), separate[1]));
            record.filter(r -> r.matchStatus() == MatchStatus.PENDING_REVIEW).ifPresentOrElse(
                    r -> review.keepSeparate(ADMIN, r.id()),
                    () -> report.add("SEPARATE 대상이 검토 대기가 아님: " + String.join(" ", separate)));
        }
    }

    private long storeOf(PublicDataSource source, String key) {
        return tx.readOnly(() -> catalog.findSourceRecord(source, key)
                .map(StoreCatalogRepository.SourceRecordState::storeId)
                .orElseThrow(() -> new IllegalStateException("큐레이션 키가 없습니다: " + source + " " + key)));
    }

    /** 큐레이션에서 남길 레코드를 앞에 둬 출처 레코드 ID가 가장 작게(= 그 출처의 대표가) 되게 한다. */
    private static List<ImportedStoreRecord> keepersFirst(List<ImportedStoreRecord> records, List<List<String>> merges) {
        Set<String> keepers = new LinkedHashSet<>();
        merges.forEach(group -> keepers.add(group.get(1)));
        List<ImportedStoreRecord> ordered = new ArrayList<>(records.stream().filter(r -> keepers.contains(r.externalKey())).toList());
        records.stream().filter(r -> !keepers.contains(r.externalKey())).forEach(ordered::add);
        return ordered;
    }

    static Curation readCuration() throws IOException {
        List<List<String>> merges = new ArrayList<>();
        List<String[]> links = new ArrayList<>();
        List<String[]> separates = new ArrayList<>();
        List<String[]> categories = new ArrayList<>();
        List<String[]> menus = new ArrayList<>();
        try (InputStream in = SeedCatalogBuilder.class.getResourceAsStream(CURATION);
             var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split("\\s+");
                switch (parts[0]) {
                    case "MERGE" -> merges.add(Arrays.asList(parts).subList(1, parts.length));
                    case "LINK" -> links.add(Arrays.copyOfRange(parts, 1, 5));
                    case "SEPARATE" -> separates.add(Arrays.copyOfRange(parts, 1, 3));
                    case "CATEGORY" -> categories.add(Arrays.copyOfRange(parts, 1, 4));
                    case "MENU" -> menus.add(new String[]{parts[1], parts[2], line.split("\\s+", 4)[3]});
                    default -> throw new IllegalStateException("알 수 없는 큐레이션 줄: " + line);
                }
            }
        }
        return new Curation(merges, links, separates, categories, menus);
    }
}
