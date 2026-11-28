package org.example.rsis.infrastructure.persistence;

import org.example.rsis.infrastructure.persistence.entity.StoreEntity;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.ReviewEntity;
import org.example.rsis.infrastructure.persistence.entity.MenuItemEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreOverrideEntity;
import org.example.rsis.infrastructure.persistence.entity.StoreSourceRecordEntity;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;
import org.example.rsis.infrastructure.persistence.entity.SyncRunEntity;
import org.example.rsis.infrastructure.persistence.entity.UserBookmarkEntity;

import java.util.List;

/**
 * Hibernate에 등록할 Entity 목록. Fat JAR에서 클래스패스 스캔에 의존하지 않도록 명시한다.
 * 테이블은 Flyway V1에 모두 있으므로 Entity는 기능 단계마다 추가해도 {@code validate}가 통과한다.
 */
public final class PersistenceEntities {

    public static final List<Class<?>> ALL = List.of(
            StoreEntity.class,
            StoreSourceRecordEntity.class,
            StoreOverrideEntity.class,
            SysPropEntity.class,
            SyncRunEntity.class,
            MenuItemEntity.class,
            ReviewEntity.class,
            AppUserEntity.class,
            UserBookmarkEntity.class);

    private PersistenceEntities() {
    }
}
