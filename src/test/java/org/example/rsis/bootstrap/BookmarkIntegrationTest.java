package org.example.rsis.bootstrap;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.store.BookmarkService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaBookmarkRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookmarkIntegrationTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"), ZoneOffset.UTC);
    private static final PageRequest FIRST = new PageRequest(1, 1);

    @TempDir Path temp;

    @Test
    void keepsBookmarksPerAccountAndPaginatesAcrossRestart() {
        var db = new DatabaseBootstrap(new AppPaths(temp.resolve("db"), temp.resolve("home")), PersistenceEntities.ALL);
        UserSession first;
        UserSession second;
        long lowerId;
        long higherId;
        try (var emf = db.open()) {
            first = account(emf, "user7");
            second = account(emf, "user8");
            var ids = storeIds(emf);
            lowerId = ids.get(0);
            higherId = ids.get(1);
            var service = service(emf);
            assertTrue(service.setSaved(first, lowerId, true));
            assertTrue(service.setSaved(first, lowerId, true));
            assertTrue(service.setSaved(first, higherId, true));
            assertTrue(service.setSaved(second, lowerId, true));
            assertFalse(service.setSaved(first, Long.MAX_VALUE, true));
            assertFalse(service.contains(second, higherId));

            var page = service.list(first, FIRST);
            assertEquals(2, page.totalCount());
            assertEquals(List.of(higherId), page.items().stream().map(StoreSummary::id).toList());
            assertEquals(lowerId, service.list(first, new PageRequest(2, 1)).items().get(0).id());
        }
        try (var emf = db.open()) {
            var service = service(emf);
            assertTrue(service.contains(first, higherId));
            assertEquals(1, service.list(second, FIRST).totalCount());
            assertTrue(service.setSaved(second, lowerId, false));
            assertTrue(service.setSaved(second, lowerId, false));
            assertTrue(service.list(second, FIRST).isEmpty());
            assertTrue(service.contains(first, lowerId));

            var tx = new JpaTransactionRunner(emf);
            tx.writeTx(() -> {
                var store = tx.currentEntityManager().find(StoreEntity.class, higherId);
                store.setDeletedAt(CLOCK.instant());
                return null;
            });
            assertTrue(service.contains(first, higherId), "숨긴 매장의 저장 기록은 보존한다");
            var clamped = service.list(first, new PageRequest(2, 1));
            assertEquals(FIRST, clamped.request());
            assertEquals(List.of(lowerId), clamped.items().stream().map(StoreSummary::id).toList());
        }
    }

    private static BookmarkService service(EntityManagerFactory emf) {
        var tx = new JpaTransactionRunner(emf);
        return new BookmarkService(tx, new JpaBookmarkRepository(tx), CLOCK);
    }

    private static UserSession account(EntityManagerFactory emf, String email) {
        try (var em = emf.createEntityManager()) {
            var user = em.createQuery("from AppUserEntity where email = :email", AppUserEntity.class)
                    .setParameter("email", email)
                    .getSingleResult();
            return new UserSession(user.getId(), user.getDisplayName(), UserSession.Role.USER);
        }
    }

    private static List<Long> storeIds(EntityManagerFactory emf) {
        try (var em = emf.createEntityManager()) {
            return em.createQuery("select id from StoreEntity order by id", Long.class).setMaxResults(2).getResultList();
        }
    }
}
