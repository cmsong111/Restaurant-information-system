package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.ReviewRepository;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.review.OwnReview;
import org.example.rsis.domain.review.Review;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.ReviewEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;

import java.time.Instant;
import java.util.Optional;

public final class JpaReviewRepository implements ReviewRepository {
    private static final String OWN = " where r.authorId = :author and r.deletedAt is null";
    private final JpaTransactionRunner transactions;

    public JpaReviewRepository(JpaTransactionRunner transactions) {
        this.transactions = transactions;
    }

    @Override public boolean isActiveAuthor(long authorId) {
        var author = transactions.currentEntityManager().find(AppUserEntity.class, authorId);
        return author != null && "ACTIVE".equals(author.getStatus());
    }

    @Override public boolean isVisibleStore(long storeId) {
        var store = transactions.currentEntityManager().find(StoreEntity.class, storeId);
        return store != null && store.getDeletedAt() == null;
    }

    @Override public void insert(long storeId, long authorId, String title, String body, int rating, Instant now) {
        transactions.currentEntityManager().persist(new ReviewEntity(storeId, authorId, title, body, rating, now));
    }

    @Override
    public PageResult<OwnReview> listOwn(long authorId, PageRequest page) {
        var em = transactions.currentEntityManager();
        long count = em.createQuery("select count(r) from ReviewEntity r" + OWN, Long.class)
                .setParameter("author", authorId).getSingleResult();
        var rows = em.createQuery("""
                select r, s.name, u.displayName from ReviewEntity r
                left join StoreEntity s on s.id = r.storeId
                join AppUserEntity u on u.id = r.authorId
                """ + OWN + " order by r.createdAt desc, r.id desc", Object[].class)
                .setParameter("author", authorId)
                .setFirstResult(page.offset()).setMaxResults(page.size()).getResultList();
        return new PageResult<>(rows.stream().map(row -> {
            var review = (ReviewEntity) row[0];
            var name = row[1] == null ? "음식점 정보 없음" : (String) row[1];
            return new OwnReview(review.getStoreId(), name, new Review(review.getId(), review.getAuthorId(),
                    Optional.ofNullable((String) row[2]), review.getTitle(), review.getBody(), review.getRating(),
                    review.getCreatedAt()));
        }).toList(), page, count);
    }

    @Override
    public boolean updateOwn(long reviewId, long authorId, String title, String body, int rating, Instant now) {
        return transactions.currentEntityManager().createQuery("""
                update ReviewEntity r set r.title = :title, r.body = :body, r.rating = :rating, r.updatedAt = :now
                """ + OWN + " and r.id = :id")
                .setParameter("title", title).setParameter("body", body).setParameter("rating", rating)
                .setParameter("now", now).setParameter("author", authorId).setParameter("id", reviewId)
                .executeUpdate() == 1;
    }

    @Override
    public boolean deleteOwn(long reviewId, long authorId, Instant now) {
        return transactions.currentEntityManager().createQuery("""
                update ReviewEntity r set r.deletedAt = :now, r.deletedBy = :author, r.updatedAt = :now
                """ + OWN + " and r.id = :id")
                .setParameter("now", now).setParameter("author", authorId).setParameter("id", reviewId)
                .executeUpdate() == 1;
    }
}
