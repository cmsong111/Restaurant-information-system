package org.example.rsis.application.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.store.StoreImages;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncRecords;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreOverrideEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 실측 539건을 임시 H2 파일 DB에 반영한다: 중복 방지, 변경 감지, 관리자 수정 보호, 삭제 음식점 미갱신, 대체 이미지. */
class CatalogImportServiceIntegrationTest {

    @TempDir
    Path tempDir;

    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private CatalogImportService service;
    private final BusanFoodResponseParser parser = new BusanFoodResponseParser();

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).migrateOnlyUpTo("2").open(); // V3 초기 데이터 없이 빈 카탈로그로 시작
        tx = new JpaTransactionRunner(emf);
        service = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx),
                Clock.fixed(Instant.parse("2026-11-27T12:00:00Z"), ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void reimportingSameDataCreatesNoDuplicates() throws IOException {
        List<ImportedStoreRecord> all = fullDataset();

        var first = service.apply(PublicDataSource.BUSAN_FOOD, all);
        var second = service.apply(PublicDataSource.BUSAN_FOOD, all);

        assertEquals(new CatalogImportService.ImportResult(539, 0, 0, 0, 0, 0), first);
        assertEquals(new CatalogImportService.ImportResult(0, 0, 0, 0, 0, 539), second);
        assertEquals(539L, count("select count(s) from StoreEntity s"));
        assertEquals(539L, count("select count(r) from StoreSourceRecordEntity r"));
        assertEquals(539L, count("select count(s) from StoreEntity s where s.busanFood = true and s.districtCode is not null"));
    }

    @Test
    void changedSourceUpdatesStoreButKeepsAdminOverride() throws IOException {
        String page = resource("page-3-items.json");
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(page).records());
        long storeId = storeIdOf("만드리곤드레밥");
        overridePhone(storeId, "051-000-0000");

        // 출처에서 전화번호와 영업시간이 바뀌었다.
        String changed = page.replaceFirst("051-941-3669", "051-941-9999").replaceFirst("10:00-20:00", "11:00-21:00");
        var result = service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(changed).records());

        assertEquals(new CatalogImportService.ImportResult(0, 0, 0, 0, 1, 2), result);
        StoreEntity store = find(storeId);
        assertEquals("051-000-0000", store.getPhone(), "관리자 수정 필드는 재동기화가 덮어쓰지 않는다");
        assertEquals("11:00-21:00\n(19:50 라스트오더)", store.getBusinessHours(), "보호되지 않은 필드는 출처 값으로 갱신한다");
    }

    @Test
    void deletedStoreIsNeitherRecreatedNorUpdated() throws IOException {
        String page = resource("page-3-items.json");
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(page).records());
        long storeId = storeIdOf("만드리곤드레밥");
        Instant deletedAt = Instant.parse("2026-11-01T00:00:00Z");
        tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, storeId).setDeletedAt(deletedAt));

        String changed = page.replaceFirst("10:00-20:00", "11:00-21:00");
        var result = service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(changed).records());

        assertEquals(new CatalogImportService.ImportResult(0, 0, 0, 0, 1, 2), result, "출처 레코드 변경은 이력으로 남는다");
        StoreEntity store = find(storeId);
        assertEquals(deletedAt, store.getDeletedAt(), "삭제한 음식점을 되살리지 않는다");
        assertEquals("10:00-20:00\n(19:50 라스트오더)", store.getBusinessHours(), "삭제한 음식점은 갱신하지 않는다");
        assertEquals(3L, count("select count(s) from StoreEntity s"), "같은 출처 레코드로 음식점을 새로 만들지 않는다");
    }

    @Test
    void secondSourceLinksToExistingStoresKeepsPriorityAndCreatesOnlyUnmatchedStores() throws IOException {
        List<ImportedStoreRecord> food = parser.parse(resource("page-3-items.json")).records();
        service.apply(PublicDataSource.BUSAN_FOOD, food);
        long storeId = storeIdOf("만드리곤드레밥");
        ImportedStoreRecord gondre = food.stream().filter(r -> r.name().equals("만드리곤드레밥")).findFirst().orElseThrow();
        String foodHours = find(storeId).getBusinessHours();

        // 모범음식점이 같은 가게 2곳(한 곳은 영업시간이 다름)과 새 가게 1곳을 준다.
        var sameGondre = SyncRecords.withValues(SyncRecords.asSource(gondre, PublicDataSource.BUSAN_EXEMPLARY, "E1"),
                gondre.phone(), "09:00-18:00", null);
        var sameOther = SyncRecords.asSource(food.get(food.indexOf(gondre) == 0 ? 1 : 0), PublicDataSource.BUSAN_EXEMPLARY, "E2");
        var brandNew = SyncRecords.with(SyncRecords.record(PublicDataSource.BUSAN_EXEMPLARY, "E3", "광안리 새 횟집"),
                "051-555-0000", "부산광역시 수영구 광안해변로 5", java.util.Optional.empty());
        List<ImportedStoreRecord> exemplary = List.of(sameGondre, sameOther, brandNew);

        var first = service.apply(PublicDataSource.BUSAN_EXEMPLARY, exemplary);
        var again = service.apply(PublicDataSource.BUSAN_EXEMPLARY, exemplary);

        assertEquals(new CatalogImportService.ImportResult(1, 2, 0, 0, 0, 0), first);
        assertEquals(new CatalogImportService.ImportResult(0, 0, 0, 0, 0, 3), again, "연결은 다시 매칭하지 않고 유지된다");
        assertEquals(4L, count("select count(s) from StoreEntity s"), "같은 가게는 새로 만들지 않는다");
        assertEquals(2L, count("select count(r) from StoreSourceRecordEntity r where r.storeId = " + storeId),
                "음식점 1개에 출처 레코드 2개가 연결된다");
        StoreEntity store = find(storeId);
        assertTrue(store.isBusanFood() && store.isExemplary(), "연결된 출처의 인증 배지가 모두 켜진다");
        assertEquals(foodHours, store.getBusinessHours(), "우선순위가 높은 부산맛집 영업시간을 유지한다");
        assertEquals(2L, count("select count(s) from StoreEntity s where s.exemplary = true and s.busanFood = true"));
        assertEquals(1L, count("select count(s) from StoreEntity s where s.exemplary = true and s.busanFood = false"));
    }

    @Test
    void secondSourceDoesNotRecreateDeletedStore() throws IOException {
        List<ImportedStoreRecord> food = parser.parse(resource("page-3-items.json")).records();
        service.apply(PublicDataSource.BUSAN_FOOD, food);
        long storeId = storeIdOf("만드리곤드레밥");
        tx.writeTxVoid(() -> tx.currentEntityManager().find(StoreEntity.class, storeId)
                .setDeletedAt(Instant.parse("2026-11-01T00:00:00Z")));
        ImportedStoreRecord gondre = food.stream().filter(r -> r.name().equals("만드리곤드레밥")).findFirst().orElseThrow();

        var result = service.apply(PublicDataSource.BUSAN_EXEMPLARY,
                List.of(SyncRecords.asSource(gondre, PublicDataSource.BUSAN_EXEMPLARY, "E1")));

        assertEquals(1, result.linked(), "숨긴 음식점에 연결만 하고 새로 만들지 않는다");
        assertEquals(3L, count("select count(s) from StoreEntity s"));
        assertEquals(2L, count("select count(r) from StoreSourceRecordEntity r where r.storeId = " + storeId));
        assertEquals(Instant.parse("2026-11-01T00:00:00Z"), find(storeId).getDeletedAt(), "숨김 상태를 유지한다");
    }

    @Test
    void storesWithoutSourceImageGetStablePlaceholderThatSourceImageCanReplace() throws IOException {
        String page = resource("page-3-items.json");
        String noImage = page.replaceFirst("\"MAIN_IMG_THUMB\":\"[^\"]*\"", "\"MAIN_IMG_THUMB\":\"\"");
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(noImage).records());
        long storeId = storeIdOf("만드리곤드레밥");
        assertEquals(StoreImages.placeholderFor(storeId), find(storeId).getImageUrl(), "이미지가 없으면 고정 seed 대체 이미지");

        // 출처에 이미지가 생기면 바꾸고, 다시 빠지면 기존 값을 지우지 않는다.
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(page).records());
        String sourceImage = find(storeId).getImageUrl();
        assertFalse(StoreImages.isPlaceholder(sourceImage));
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(noImage).records());
        assertEquals(sourceImage, find(storeId).getImageUrl());
    }

    @Test
    void fullDatasetGivesEveryStoreAnImage() throws IOException {
        service.apply(PublicDataSource.BUSAN_FOOD, fullDataset());

        assertEquals(0L, count("select count(s) from StoreEntity s where s.imageUrl is null"));
        assertEquals(47L, count("select count(s) from StoreEntity s where s.imageUrl like 'https://picsum.photos/seed/rsis-store-%'"),
                "실측에서 썸네일이 없던 47건에 대체 이미지가 들어간다");
    }

    private void overridePhone(long storeId, String phone) {
        tx.writeTxVoid(() -> {
            var em = tx.currentEntityManager();
            em.find(StoreEntity.class, storeId).setPhone(phone);
            StoreOverrideEntity override = new StoreOverrideEntity(storeId, "phone");
            override.setFieldValue(phone);
            override.setUpdatedBy(1L);
            override.setUpdatedAt(Instant.parse("2026-11-01T00:00:00Z"));
            em.persist(override);
        });
    }

    private StoreEntity find(long storeId) {
        return tx.readOnly(() -> tx.currentEntityManager().find(StoreEntity.class, storeId));
    }

    private long storeIdOf(String name) {
        return tx.readOnly(() -> tx.currentEntityManager()
                .createQuery("select s.id from StoreEntity s where s.name = :n", Long.class)
                .setParameter("n", name).getSingleResult());
    }

    private long count(String jpql) {
        return tx.readOnly(() -> tx.currentEntityManager().createQuery(jpql, Long.class).getSingleResult());
    }

    private List<ImportedStoreRecord> fullDataset() throws IOException {
        List<ImportedStoreRecord> all = new ArrayList<>();
        for (int p = 1; p <= 6; p++) {
            all.addAll(parser.parse(resource("full/page-" + p + ".json")).records());
        }
        return all;
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = CatalogImportServiceIntegrationTest.class.getResourceAsStream("/datago/busan-food/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
