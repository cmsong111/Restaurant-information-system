package org.example.rsis.bootstrap;

import jakarta.validation.Validation;
import org.example.rsis.application.review.ReviewService;
import org.example.rsis.application.review.ReviewService.Draft;
import org.example.rsis.application.review.ReviewService.Status;
import org.example.rsis.application.store.StoreDetailService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.ReviewEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaReviewRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnReviewIntegrationTest {
    private static final PageRequest FIRST = new PageRequest(1, 1);
    private static final Instant CREATED = Instant.parse("2030-01-01T00:00:00Z");
    private static final Instant UPDATED = CREATED.plusSeconds(10);

    @TempDir Path temp;

    @Test
    void onlyTheAuthorCanSeeManageAndSoftDeleteTheirReviews() {
        var database = new DatabaseBootstrap(new AppPaths(temp.resolve("db"), temp.resolve("home")),
                PersistenceEntities.ALL);
        try (var emf = database.open(); var validator = Validation.buildDefaultValidatorFactory()) {
            var tx = new JpaTransactionRunner(emf);
            var repository = new JpaReviewRepository(tx);
            var create = new ReviewService(validator.getValidator(), tx, repository, Clock.fixed(CREATED, ZoneOffset.UTC));
            var manage = new ReviewService(validator.getValidator(), tx, repository, Clock.fixed(UPDATED, ZoneOffset.UTC));
            var detail = new StoreDetailService(tx, new JpaStoreDetailRepository(tx));
            var owner = newUser(tx, "owner@example.org");
            var other = newUser(tx, "other@example.org");
            long store = tx.readOnly(() -> tx.currentEntityManager()
                    .createQuery("select id from StoreEntity order by id", Long.class).setMaxResults(1).getSingleResult());
            long publicCount = detail.load(store).orElseThrow().reviewStats().count();

            assertEquals(Status.SAVED, create.create(store, owner, new Draft(3, "첫 리뷰", "이전에 방문했습니다.")).status());
            assertEquals(Status.SAVED, create.create(store, owner, new Draft(2, "두 번째 리뷰", "이번 방문의 후기입니다.")).status());
            var page = manage.listOwn(owner, FIRST);
            assertEquals(2, page.totalCount());
            var newest = page.items().get(0);
            assertEquals("두 번째 리뷰", newest.review().title());
            assertEquals(store, newest.storeId());
            assertEquals(detail.load(store).orElseThrow().store().name(), newest.storeName());
            long oldest = manage.listOwn(owner, new PageRequest(2, 1)).items().get(0).review().id();
            assertTrue(manage.listOwn(other, FIRST).isEmpty());
            assertTrue(manage.listOwn(null, FIRST).isEmpty());

            long id = newest.review().id();
            var changed = new Draft(5, "수정한 리뷰", "후기를 다시 정리했습니다.");
            assertEquals(Status.REVIEW_UNAVAILABLE, manage.updateOwn(id, other, changed).status());
            assertEquals(Status.REVIEW_UNAVAILABLE, manage.deleteOwn(id, other));
            assertEquals(Status.INVALID, manage.updateOwn(id, owner, new Draft(0, "", "")).status());
            assertEquals(Status.SAVED, manage.updateOwn(id, owner, changed).status());
            var updated = detail.load(store).orElseThrow().latestReviews().items().get(0);
            assertEquals(id, updated.id());
            assertEquals(CREATED, updated.createdAt());
            assertEquals("수정한 리뷰", updated.title());
            assertEquals(5, updated.rating());

            assertEquals(Status.SAVED, manage.deleteOwn(oldest, owner));
            assertEquals(Status.REVIEW_UNAVAILABLE, manage.deleteOwn(oldest, owner));
            assertEquals(Status.REVIEW_UNAVAILABLE, manage.updateOwn(oldest, owner, changed).status());
            var clamped = manage.listOwn(owner, new PageRequest(2, 1));
            assertEquals(FIRST, clamped.request());
            assertEquals(id, clamped.items().get(0).review().id());
            assertEquals(publicCount + 1, detail.load(store).orElseThrow().reviewStats().count());
            tx.readOnly(() -> {
                var deleted = tx.currentEntityManager().find(ReviewEntity.class, oldest);
                assertNotNull(deleted);
                assertEquals(UPDATED, deleted.getDeletedAt());
                assertEquals(owner.userId(), deleted.getDeletedBy());
                assertEquals(UPDATED, tx.currentEntityManager().find(ReviewEntity.class, id).getUpdatedAt());
                return null;
            });
        }
    }

    private static UserSession newUser(JpaTransactionRunner tx, String email) {
        return tx.writeTx(() -> {
            var entity = new AppUserEntity(email, "테스트 회원", "unused-in-this-test", CREATED);
            tx.currentEntityManager().persist(entity);
            return new UserSession(entity.getId(), entity.getDisplayName(), UserSession.Role.USER);
        });
    }
}
