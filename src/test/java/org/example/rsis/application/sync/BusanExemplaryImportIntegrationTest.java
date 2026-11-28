package org.example.rsis.application.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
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
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 모범음식점 실측 268건을 부산맛집 실측 539곳(병합 전 원본) 위에 반영한다: 기존 매장 연결, 검토 대기, 신규 생성, 재동기화.
 * 시드(V3)에는 이미 모범음식점이 들어가 있으므로 V2까지만 적용한 빈 카탈로그에서 시작한다.
 */
class BusanExemplaryImportIntegrationTest {

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private CatalogImportService service;

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL)
                .migrateOnlyUpTo("2").open();
        tx = new JpaTransactionRunner(emf);
        service = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx),
                Clock.fixed(Instant.parse("2026-11-28T12:00:00Z"), ZoneOffset.UTC));
        try {
            service.apply(PublicDataSource.BUSAN_FOOD, org.example.rsis.dev.BusanFoodFixtures.loadAll());
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void measuredExemplaryDataLinksToSeedStoresWithoutDuplicates() throws IOException {
        List<ImportedStoreRecord> records = deduplicated();

        var first = service.apply(PublicDataSource.BUSAN_EXEMPLARY, records);
        var again = service.apply(PublicDataSource.BUSAN_EXEMPLARY, records);

        System.out.println("모범음식점 반영: " + first + " (키 " + records.size() + "개)");
        assertEquals(records.size(), first.inserted() + first.linked() + first.pending());
        assertEquals(0, first.skipped());
        assertEquals(records.size(), again.unchanged(), "재동기화는 연결을 다시 계산하지 않는다");
        assertEquals(539L + first.inserted(), count("select count(s) from StoreEntity s"));
        assertEquals(first.inserted() + first.linked(), count("select count(s) from StoreEntity s where s.exemplary = true"));
        assertEquals(first.linked(), count("select count(s) from StoreEntity s where s.exemplary = true and s.busanFood = true"),
                "기존 부산맛집 매장에 연결된 만큼 두 배지가 함께 켜진다");
        assertEquals(first.pending(), count("select count(r) from StoreSourceRecordEntity r "
                + "where r.sourceCode = 'BUSAN_EXEMPLARY' and r.matchStatus = 'PENDING_REVIEW' and r.storeId is null"));
        assertTrue(first.inserted() > 0);
    }

    /** 동기화 서비스가 하는 것처럼 같은 키는 처음 것만 남긴다. */
    private static List<ImportedStoreRecord> deduplicated() throws IOException {
        var parser = new BusanExemplaryResponseParser();
        var byKey = new LinkedHashMap<String, ImportedStoreRecord>();
        for (int p = 1; p <= 3; p++) {
            parser.parse(resource("full/page-" + p + ".json")).records().forEach(r -> byKey.putIfAbsent(r.externalKey(), r));
        }
        return new ArrayList<>(byKey.values());
    }

    private long count(String jpql) {
        return tx.readOnly(() -> tx.currentEntityManager().createQuery(jpql, Long.class).getSingleResult());
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = BusanExemplaryImportIntegrationTest.class.getResourceAsStream("/datago/busan-exemplary/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
