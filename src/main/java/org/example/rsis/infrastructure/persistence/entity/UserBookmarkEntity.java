package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.Instant;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "USER_BOOKMARK")
@IdClass(UserBookmarkEntity.Key.class)
public class UserBookmarkEntity {
    public record Key(long userId, long storeId) implements Serializable { }

    @Id
    @Column(name = "user_id", nullable = false)
    private long userId;

    @Id
    @Column(name = "store_id", nullable = false)
    private long storeId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public UserBookmarkEntity(long userId, long storeId, Instant createdAt) {
        this.userId = userId;
        this.storeId = storeId;
        this.createdAt = createdAt;
    }
}
