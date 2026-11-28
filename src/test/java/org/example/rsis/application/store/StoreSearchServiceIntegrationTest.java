package org.example.rsis.application.store;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreQueryRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 실측 539건을 적재한 임시 H2에서 탐색 검색을 검증한다. */
class StoreSearchServiceIntegrationTest {

    @TempDir
    static Path tempDir;

    private static EntityManagerFactory emf;
    private static JpaTransactionRunner tx;
    private static StoreSearchService service;

    @BeforeAll
    static void seed() throws IOException {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).migrateOnlyUpTo("2").open(); // V3 초기 데이터 없이 빈 카탈로그로 시작
        tx = new JpaTransactionRunner(emf);
        var parser = new BusanFoodResponseParser();
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int p = 1; p <= 6; p++) {
            all.addAll(parser.parse(resource("full/page-" + p + ".json")).records());
        }
        new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemUTC()).apply(PublicDataSource.BUSAN_FOOD, all);
        service = new StoreSearchService(tx, new JpaStoreQueryRepository(tx));
    }

    @AfterAll
    static void close() {
        emf.close();
    }

    @Test
    void unfilteredSearchCountsEverythingSortedByName() {
        PageResult<StoreSummary> page = search(StoreSearchCriteria.ALL, 1, 6);

        assertEquals(539, page.totalCount());
        assertEquals(6, page.items().size());
        assertEquals(90, page.totalPages());
        List<String> names = page.items().stream().map(StoreSummary::name).toList();
        assertEquals(names.stream().sorted().toList(), names, "가나다순이어야 한다");
    }

    @Test
    void filtersByDistrictAndCategory() {
        var haeundae = StoreSearchCriteria.ALL.withDistrict(Optional.of(BusanDistrict.HAEUNDAE));
        assertEquals(116, search(haeundae, 1, 6).totalCount(), "실측 해운대구 116건");

        var korean = haeundae.withCategory(Optional.of(FoodType.KOREAN));
        PageResult<StoreSummary> page = search(korean, 1, 50);
        assertTrue(page.totalCount() > 0 && page.totalCount() < 116);
        assertTrue(page.items().stream().allMatch(s -> s.category() == FoodType.KOREAN
                && s.district().orElseThrow() == BusanDistrict.HAEUNDAE));
    }

    @Test
    void queryIgnoresSpacingInNamesAndAlsoMatchesAddress() {
        var spaced = search(StoreSearchCriteria.ALL.withQuery("마파람 해물찜"), 1, 10);
        var joined = search(StoreSearchCriteria.ALL.withQuery("마파람해물찜"), 1, 10);
        assertEquals(1, spaced.totalCount());
        assertEquals(spaced.items(), joined.items());

        var byAddress = search(StoreSearchCriteria.ALL.withQuery("공항앞길"), 1, 10);
        assertTrue(byAddress.items().stream().anyMatch(s -> s.name().equals("만드리곤드레밥")));
        assertEquals("강서구 · 공항앞길 85번길 13", byAddress.items().stream()
                .filter(s -> s.name().equals("만드리곤드레밥")).findFirst().orElseThrow().addressLine());
    }

    @Test
    void wildcardCharactersAreSearchedLiterally() {
        assertEquals(0, search(StoreSearchCriteria.ALL.withQuery("%"), 1, 6).totalCount());
        assertEquals(0, search(StoreSearchCriteria.ALL.withQuery("_"), 1, 6).totalCount());
    }

    @Test
    void pagesDoNotOverlapAndCoverAllRows() {
        var criteria = StoreSearchCriteria.ALL.withDistrict(Optional.of(BusanDistrict.SUYEONG));
        Set<Long> seen = new HashSet<>();
        PageResult<StoreSummary> first = search(criteria, 1, 10);
        for (int p = 1; p <= first.totalPages(); p++) {
            for (StoreSummary s : search(criteria, p, 10).items()) {
                assertTrue(seen.add(s.id()), "페이지 사이에 중복 행이 없어야 한다: " + s.name());
            }
        }
        assertEquals(first.totalCount(), seen.size());
    }

    @Test
    void certificationFilterAndDeletedStores() {
        assertEquals(539, search(StoreSearchCriteria.ALL.withCertifications(Set.of(Certification.BUSAN_FOOD)), 1, 6).totalCount());
        assertEquals(0, search(StoreSearchCriteria.ALL.withCertifications(Set.of(Certification.EXEMPLARY)), 1, 6).totalCount());

        var target = search(StoreSearchCriteria.ALL.withQuery("만드리곤드레밥"), 1, 1).items().get(0);
        tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, target.id()).setDeletedAt(Instant.now()));
        try {
            assertFalse(search(StoreSearchCriteria.ALL.withQuery("만드리곤드레밥"), 1, 1).items().stream()
                    .anyMatch(s -> s.id() == target.id()), "삭제한 음식점은 검색에 나오지 않는다");
        } finally {
            tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, target.id()).setDeletedAt(null));
        }
    }

    @Test
    void openOnlyFilterKeepsOpenStoresAndSummariesCarryCoordinates() {
        var all = search(StoreSearchCriteria.ALL, 1, 6);
        var open = search(StoreSearchCriteria.ALL.withOpenOnly(true), 1, 6);
        assertEquals(all.totalCount(), open.totalCount(), "부산맛집 실측 데이터는 영업상태가 없어 UNKNOWN이고, 폐업 제외 필터에 남는다");
        assertTrue(open.items().stream().allMatch(s -> s.coordinates().isPresent()));
        assertTrue(StoreSearchCriteria.ALL.toggle(Certification.EXEMPLARY).toggle(Certification.EXEMPLARY).isUnfiltered());
    }

    @Test
    void dailyRecommendationAppliesFiltersAndSkipsDeletedOrPreviousStores() {
        var recommend = new StoreRecommendService(tx, new JpaStoreQueryRepository(tx));
        var date = LocalDate.of(2026, 11, 28);
        var criteria = new RecommendationCriteria(RecommendationCriteria.Category.KOREAN, Set.of(Certification.BUSAN_FOOD));
        var query = StoreRecommendService.Query.first(date, criteria);
        var first = recommend.recommend(query).orElseThrow();
        assertEquals(FoodType.KOREAN, first.store().category());
        assertTrue(first.store().certifications().contains(Certification.BUSAN_FOOD));
        assertEquals(first, recommend.recommend(query).orElseThrow());
        assertFalse(first.store().id() == recommend.recommend(query.next(first.store().id())).orElseThrow().store().id());

        long deletedId = first.store().id();
        tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, deletedId).setDeletedAt(Instant.now()));
        try {
            assertFalse(deletedId == recommend.recommend(query).orElseThrow().store().id());
        } finally {
            tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, deletedId).setDeletedAt(null));
        }
        var unavailable = new RecommendationCriteria(RecommendationCriteria.Category.ALL,
                Set.of(Certification.BUSAN_FOOD, Certification.EXEMPLARY));
        assertTrue(recommend.recommend(StoreRecommendService.Query.first(date, unavailable)).isEmpty());
    }

    private static PageResult<StoreSummary> search(StoreSearchCriteria criteria, int page, int size) {
        return service.search(criteria, new PageRequest(page, size));
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = StoreSearchServiceIntegrationTest.class.getResourceAsStream("/datago/busan-food/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
