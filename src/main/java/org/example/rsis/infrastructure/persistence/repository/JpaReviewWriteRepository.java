package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.ReviewWriteRepository;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.ReviewEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreEntity;

import java.time.Instant;

public final class JpaReviewWriteRepository implements ReviewWriteRepository {
    private final JpaTransactionRunner transactions;

    public JpaReviewWriteRepository(JpaTransactionRunner transactions) {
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
}
