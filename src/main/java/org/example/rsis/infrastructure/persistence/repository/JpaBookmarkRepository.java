package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.BookmarkRepository;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.UserBookmarkEntity;

import java.time.Instant;

public final class JpaBookmarkRepository implements BookmarkRepository {
    private static final String VISIBLE_BOOKMARKS = """
             from UserBookmarkEntity b join StoreEntity s on s.id = b.storeId
             where b.userId = :userId and s.deletedAt is null
            """;

    private final JpaTransactionRunner transactions;

    public JpaBookmarkRepository(JpaTransactionRunner transactions) {
        this.transactions = transactions;
    }

    @Override
    public PageResult<StoreSummary> list(long userId, PageRequest page) {
        var em = transactions.currentEntityManager();
        long total = em.createQuery("select count(b)" + VISIBLE_BOOKMARKS, Long.class)
                .setParameter("userId", userId)
                .getSingleResult();
        var results = em.createQuery("select s" + VISIBLE_BOOKMARKS + " order by b.createdAt desc, b.storeId desc",
                        StoreEntity.class)
                .setParameter("userId", userId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
        return new PageResult<>(results.stream().map(JpaStoreQueryRepository::toSummary).toList(), page, total);
    }

    @Override
    public boolean contains(long userId, long storeId) {
        return transactions.currentEntityManager().find(UserBookmarkEntity.class,
                new UserBookmarkEntity.Key(userId, storeId)) != null;
    }

    @Override
    public boolean save(long userId, long storeId, Instant createdAt) {
        var em = transactions.currentEntityManager();
        var store = em.find(StoreEntity.class, storeId);
        if (store == null || store.getDeletedAt() != null) {
            return false;
        }
        if (!contains(userId, storeId)) {
            em.persist(new UserBookmarkEntity(userId, storeId, createdAt));
        }
        return true;
    }

    @Override
    public void remove(long userId, long storeId) {
        transactions.currentEntityManager().createQuery(
                        "delete from UserBookmarkEntity b where b.userId = :userId and b.storeId = :storeId")
                .setParameter("userId", userId)
                .setParameter("storeId", storeId)
                .executeUpdate();
    }
}
