package org.example.rsis.bootstrap;

import jakarta.validation.Validation;
import org.example.rsis.application.review.ReviewService;
import org.example.rsis.application.review.ReviewService.Draft;
import org.example.rsis.application.review.ReviewService.Field;
import org.example.rsis.application.review.ReviewService.Status;
import org.example.rsis.application.store.StoreDetailService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaReviewWriteRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReviewCreationIntegrationTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);
    @TempDir Path temp;

    @Test
    void validatesReviewsAndUpdatesTheStoredListAndRatingSummary() {
        var bootstrap = new DatabaseBootstrap(new AppPaths(temp.resolve("db"), temp.resolve("home")), PersistenceEntities.ALL);
        long storeId;
        long authorId;
        long originalCount;
        long originalOneStarCount;
        try (var emf = bootstrap.open(); var factory = Validation.buildDefaultValidatorFactory()) {
            var tx = new JpaTransactionRunner(emf);
            var reviews = new ReviewService(factory.getValidator(), tx, new JpaReviewWriteRepository(tx), CLOCK);
            var detail = new StoreDetailService(tx, new JpaStoreDetailRepository(tx));
            try (var em = emf.createEntityManager()) {
                storeId = em.createQuery("select id from StoreEntity order by id", Long.class)
                        .setMaxResults(1).getSingleResult();
                authorId = em.createQuery("select id from AppUserEntity where email = 'user7'", Long.class)
                        .getSingleResult();
            }
            var author = new UserSession(authorId, "테스트 작성자", UserSession.Role.USER);
            var before = detail.load(storeId).orElseThrow();
            originalCount = before.reviewStats().count();
            originalOneStarCount = before.reviewStats().countOf(1);

            var invalid = reviews.create(storeId, author, new Draft(0, "  ", " "));
            assertEquals(Status.INVALID, invalid.status());
            assertEquals(Set.of(Field.RATING, Field.TITLE, Field.BODY), invalid.errors().keySet());
            assertEquals(Set.of(Field.RATING, Field.TITLE, Field.BODY), reviews.create(storeId, author,
                    new Draft(6, "가".repeat(151), "나".repeat(3001))).errors().keySet());
            var valid = new Draft(1, " 방문 후기 ", " 음식과 서비스에 대한 경험입니다. ");
            assertEquals(Status.INACTIVE_AUTHOR, reviews.create(storeId, null, valid).status());
            assertEquals(Status.STORE_UNAVAILABLE, reviews.create(Long.MAX_VALUE, author, valid).status());
            assertEquals(originalCount, detail.load(storeId).orElseThrow().reviewStats().count());
            assertEquals(Status.SAVED, reviews.create(storeId, author, valid).status());

            tx.writeTx(() -> {
                tx.currentEntityManager().find(AppUserEntity.class, authorId).setStatus("SUSPENDED");
                return null;
            });
            assertEquals(Status.INACTIVE_AUTHOR, reviews.create(storeId, author, valid).status());
            tx.writeTx(() -> {
                tx.currentEntityManager().find(AppUserEntity.class, authorId).setStatus("ACTIVE");
                tx.currentEntityManager().find(StoreEntity.class, storeId).setDeletedAt(CLOCK.instant());
                return null;
            });
            assertEquals(Status.STORE_UNAVAILABLE, reviews.create(storeId, author, valid).status());
            tx.writeTx(() -> {
                tx.currentEntityManager().find(StoreEntity.class, storeId).setDeletedAt(null);
                return null;
            });
        }
        try (var emf = bootstrap.open()) {
            var tx = new JpaTransactionRunner(emf);
            var saved = new StoreDetailService(tx, new JpaStoreDetailRepository(tx)).load(storeId).orElseThrow();
            var newest = saved.latestReviews().items().get(0);
            assertEquals(authorId, newest.authorId());
            assertEquals("방문 후기", newest.title());
            assertEquals("음식과 서비스에 대한 경험입니다.", newest.body());
            assertEquals(1, newest.rating());
            assertEquals(originalCount + 1, saved.reviewStats().count());
            assertEquals(originalOneStarCount + 1, saved.reviewStats().countOf(1));
            assertEquals(originalCount + 1, saved.latestReviews().totalCount());
        }
    }
}
