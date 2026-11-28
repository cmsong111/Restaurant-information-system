package org.example.rsis.application.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 부산맛집 원본(병합 전)에 모범음식점 실측을 반영해 생긴 검토 대기로 연결·별도 유지·연결 해제·권한을 검증한다. */
class SourceMergeReviewServiceIntegrationTest {

    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));
    private static final Optional<UserSession> USER = Optional.of(new UserSession(2, "회원", UserSession.Role.USER));
    private static final PageRequest PAGE = new PageRequest(1, 50);

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private SourceMergeReviewService review;
    private int pendingBefore;

    @BeforeEach
    void setUp() throws IOException {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).migrateOnlyUpTo("2").open();
        tx = new JpaTransactionRunner(emf);
        var clock = Clock.fixed(Instant.parse("2026-11-28T12:00:00Z"), ZoneOffset.UTC);
        var catalog = new JpaStoreCatalogRepository(tx);
        var importer = new CatalogImportService(tx, catalog, clock);
        importer.apply(PublicDataSource.BUSAN_FOOD, org.example.rsis.dev.BusanFoodFixtures.loadAll());
        pendingBefore = importer.apply(PublicDataSource.BUSAN_EXEMPLARY, exemplary()).pending();
        var accounts = new JpaLoginAccountRepository(tx);
        review = new SourceMergeReviewService(tx, new AccessGuard(accounts::findActiveRole), catalog,
                (source, payload) -> (source == PublicDataSource.BUSAN_FOOD ? new BusanFoodResponseParser() : new BusanExemplaryResponseParser()).parseItem(payload),
                new DefaultSourcePriority(), clock);
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void listsPendingRecordsWithRecomputedCandidates() {
        var page = review.pending(ADMIN, PAGE);

        assertEquals(pendingBefore, page.totalCount());
        assertTrue(pendingBefore >= 5, "실측에서 검토 대기가 여러 건 생긴다");
        assertTrue(page.items().stream().allMatch(c -> c.storeId().isPresent() && c.store().isPresent()),
                "실측 검토 대기는 모두 후보 매장이 있다");
        var first = page.items().get(0);
        assertTrue(first.incoming().sourceLabel().startsWith("구·군 모범음식점"));
        assertTrue(first.store().orElseThrow().sourceLabel().contains("부산맛집정보"));
        assertFalse(first.basis().isBlank());
        assertThrows(SecurityException.class, () -> review.pending(USER, PAGE));
    }

    @Test
    void linkingTurnsOnTheBadgeAndUnlinkingReturnsTheRecordToReview() {
        var candidate = review.pending(ADMIN, PAGE).items().get(0);
        long storeId = candidate.storeId().orElseThrow();
        assertFalse(store(storeId).isExemplary());

        var linked = review.link(ADMIN, candidate.recordId(), storeId);

        assertEquals(SourceMergeReviewService.Outcome.LINKED, linked.outcome());
        assertEquals(2, linked.linkedSources());
        assertTrue(store(storeId).isExemplary() && store(storeId).isBusanFood());
        assertEquals(pendingBefore - 1, review.pending(ADMIN, PAGE).totalCount());
        assertThrows(IllegalStateException.class, () -> review.link(ADMIN, candidate.recordId(), storeId), "이미 처리된 후보");

        review.unlink(ADMIN, candidate.recordId());

        assertFalse(store(storeId).isExemplary(), "연결 해제하면 배지도 내려간다");
        assertEquals(pendingBefore, review.pending(ADMIN, PAGE).totalCount());
    }

    @Test
    void cannotLinkToStoreThatAlreadyHasTheSameSource() {
        var items = review.pending(ADMIN, PAGE).items();
        var first = items.get(0);
        review.link(ADMIN, first.recordId(), first.storeId().orElseThrow());

        long alreadyExemplary = first.storeId().orElseThrow();
        var other = items.get(1);
        assertThrows(IllegalStateException.class, () -> review.link(ADMIN, other.recordId(), alreadyExemplary));
    }

    @Test
    void keepingSeparateCreatesANewStoreForCreatingSources() {
        long before = count();
        var candidate = review.pending(ADMIN, PAGE).items().get(0);

        var result = review.keepSeparate(ADMIN, candidate.recordId());

        assertEquals(SourceMergeReviewService.Outcome.SEPARATED, result.outcome());
        assertEquals(before + 1, count());
        StoreEntity created = store(result.storeId().orElseThrow());
        assertEquals(candidate.incoming().name(), created.getName());
        assertTrue(created.isExemplary());
        assertFalse(created.isBusanFood());
        assertThrows(SecurityException.class, () -> review.keepSeparate(USER, review.pending(ADMIN, PAGE).items().get(0).recordId()));
    }

    private StoreEntity store(long id) {
        return tx.readOnly(() -> tx.currentEntityManager().find(StoreEntity.class, id));
    }

    private long count() {
        return tx.readOnly(() -> tx.currentEntityManager().createQuery("select count(s) from StoreEntity s", Long.class).getSingleResult());
    }

    private static List<ImportedStoreRecord> exemplary() throws IOException {
        var parser = new BusanExemplaryResponseParser();
        var byKey = new LinkedHashMap<String, ImportedStoreRecord>();
        for (int p = 1; p <= 3; p++) {
            try (InputStream in = SourceMergeReviewServiceIntegrationTest.class
                    .getResourceAsStream("/datago/busan-exemplary/full/page-" + p + ".json")) {
                parser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).records()
                        .forEach(r -> byKey.putIfAbsent(r.externalKey(), r));
            }
        }
        return List.copyOf(byKey.values());
    }
}
