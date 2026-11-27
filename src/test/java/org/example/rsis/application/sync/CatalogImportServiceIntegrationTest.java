package org.example.rsis.application.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** 실측 539건을 임시 H2 파일 DB에 반영한다: 중복 방지, 변경 감지, 관리자 수정 보호, 숨김 유지. */
class CatalogImportServiceIntegrationTest {

    @TempDir
    Path tempDir;

    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private CatalogImportService service;
    private final BusanFoodResponseParser parser = new BusanFoodResponseParser();

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).open();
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

        assertEquals(new CatalogImportService.ImportResult(539, 0, 0), first);
        assertEquals(new CatalogImportService.ImportResult(0, 0, 539), second);
        assertEquals(539L, count("select count(s) from StoreEntity s"));
        assertEquals(539L, count("select count(r) from StoreSourceRecordEntity r"));
        assertEquals(539L, count("select count(s) from StoreEntity s where s.busanFood = true and s.districtCode is not null"));
    }

    @Test
    void changedSourceUpdatesStoreButKeepsAdminOverrideAndHiddenState() throws IOException {
        String page = resource("page-3-items.json");
        service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(page).records());
        long storeId = storeIdOf("만드리곤드레밥");

        // 관리자가 전화번호를 수정하고 매장을 숨겼다.
        tx.writeTxVoid(() -> {
            var em = tx.currentEntityManager();
            StoreEntity store = em.find(StoreEntity.class, storeId);
            store.setPhone("051-000-0000");
            store.setHiddenAt(Instant.parse("2026-11-01T00:00:00Z"));
            StoreOverrideEntity override = new StoreOverrideEntity(storeId, "phone");
            override.setFieldValue("051-000-0000");
            override.setUpdatedBy(1L);
            override.setUpdatedAt(Instant.parse("2026-11-01T00:00:00Z"));
            em.persist(override);
        });

        // 출처에서 전화번호와 영업시간이 바뀌었다.
        String changed = page.replaceFirst("051-941-3669", "051-941-9999").replaceFirst("10:00-20:00", "11:00-21:00");
        var result = service.apply(PublicDataSource.BUSAN_FOOD, parser.parse(changed).records());

        assertEquals(new CatalogImportService.ImportResult(0, 1, 2), result);
        StoreEntity store = tx.readOnly(() -> tx.currentEntityManager().find(StoreEntity.class, storeId));
        assertEquals("051-000-0000", store.getPhone(), "관리자 수정 필드는 재동기화가 덮어쓰지 않는다");
        assertEquals("11:00-21:00\n(19:50 라스트오더)", store.getBusinessHours(), "보호되지 않은 필드는 출처 값으로 갱신한다");
        assertNotNull(store.getHiddenAt(), "숨긴 매장을 재동기화가 되살리지 않는다");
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
