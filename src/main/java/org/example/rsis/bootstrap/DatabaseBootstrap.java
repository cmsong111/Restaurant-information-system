package org.example.rsis.bootstrap;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.MigrationVersion;
import org.example.rsis.infrastructure.persistence.entity.SyncRunEntity;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.h2.api.ErrorCode;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.hibernate.tool.schema.spi.SchemaManagementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

/**
 * H2 파일 DB를 연다: Flyway {@code migrate} → Hibernate {@code validate}.
 *
 * <p>스키마 생성·변경은 {@code classpath:db/migration}의 Flyway SQL만 담당하고, Hibernate는 DDL을 만들지 않는다.
 * 실패는 {@link DatabaseInitFailure}로 분류해 DB 경로와 함께 던진다. 앱은 Flyway {@code clean}/{@code repair}를 호출하지 않는다.
 */
public final class DatabaseBootstrap {

    static final String MIGRATION_LOCATION = "classpath:db/migration";
    private static final String USER = "sa";
    private static final String PASSWORD = "";
    /** DB 조회 실행기 3 + 쓰기 실행기 1 + 여유 1. */
    private static final int POOL_SIZE = 5;

    private static final Set<Integer> LOCK_OR_READONLY_CODES = Set.of(
            ErrorCode.DATABASE_ALREADY_OPEN_1,
            ErrorCode.DATABASE_IS_READ_ONLY,
            ErrorCode.FILE_CREATION_FAILED_1);

    private static final Logger log = LoggerFactory.getLogger(DatabaseBootstrap.class);

    private final AppPaths paths;
    private final List<Class<?>> managedClasses;
    private String targetVersion;

    public DatabaseBootstrap(AppPaths paths, List<Class<?>> managedClasses) {
        this.paths = paths;
        this.managedClasses = List.copyOf(managedClasses);
    }

    /**
     * 지정한 버전까지만 마이그레이션한다(예: {@code "2"} = 스키마·기본 설정만, V3 초기 데이터 제외).
     * 초기 데이터 생성기와 테스트에서만 쓴다. V6 이전 대상은 새 건수 컬럼을 사용하는 동기화 이력 엔티티를 등록하지 않는다.
     */
    public DatabaseBootstrap migrateOnlyUpTo(String version) {
        this.targetVersion = version;
        return this;
    }

    public EntityManagerFactory open() {
        prepareDirectory();
        EntityManagerFactory factory = null;
        // Flyway가 세션을 닫은 뒤에도 같은 H2 인스턴스에서 Hibernate가 컬럼 메타데이터를 검증하게 한다.
        try (var startupConnection = DriverManager.getConnection(paths.jdbcUrl(), USER, PASSWORD)) {
            migrate();
            factory = createEntityManagerFactory();
            return factory;
        } catch (SQLException e) {
            if (factory != null) {
                try {
                    factory.close();
                } catch (RuntimeException closeFailure) {
                    e.addSuppressed(closeFailure);
                }
            }
            throw failure(isLockedOrReadOnly(e)
                    ? DatabaseInitFailure.Kind.LOCKED_OR_READONLY
                    : DatabaseInitFailure.Kind.UNKNOWN, e);
        }
    }

    private void prepareDirectory() {
        try {
            Files.createDirectories(paths.databaseBasePath().getParent());
        } catch (IOException | SecurityException e) {
            throw failure(DatabaseInitFailure.Kind.LOCKED_OR_READONLY, e);
        }
    }

    private void migrate() {
        try {
            var configuration = Flyway.configure()
                    .dataSource(paths.jdbcUrl(), USER, PASSWORD)
                    .locations(MIGRATION_LOCATION)
                    // 기본값("*:future")은 DB에만 있는 미래 버전을 무시한다. 구버전 앱이 새 DB를 열지 못하게 검증 오류로 만든다.
                    .ignoreMigrationPatterns(new String[0]);
            if (targetVersion != null) {
                // 아직 적용하지 않은 이후 버전은 검증에서 "대기 중"으로만 본다.
                configuration.target(targetVersion).ignoreMigrationPatterns("*:pending");
            }
            var result = configuration.load().migrate();
            log.info("Flyway migrate 완료: 적용 {}건, 현재 버전 {}", result.migrationsExecuted, result.targetSchemaVersion);
        } catch (FlywayValidateException e) {
            throw failure(DatabaseInitFailure.Kind.MIGRATION_MISMATCH, e);
        } catch (FlywayException e) {
            throw failure(isLockedOrReadOnly(e)
                    ? DatabaseInitFailure.Kind.LOCKED_OR_READONLY
                    : DatabaseInitFailure.Kind.MIGRATION_FAILED, e);
        }
    }

    private EntityManagerFactory createEntityManagerFactory() {
        var config = new HibernatePersistenceConfiguration("rsis")
                .jdbcUrl(paths.jdbcUrl())
                .jdbcCredentials(USER, PASSWORD)
                .jdbcPoolSize(POOL_SIZE)
                .property(AvailableSettings.HBM2DDL_AUTO, "validate");
        boolean legacyHistory = targetVersion != null
                && MigrationVersion.fromVersion(targetVersion).compareTo(MigrationVersion.fromVersion("6")) < 0;
        managedClasses.stream().filter(type -> !legacyHistory || type != SyncRunEntity.class).forEach(config::managedClass);
        try {
            return config.createEntityManagerFactory();
        } catch (RuntimeException e) {
            // Hibernate는 검증 실패를 PersistenceException 등으로 감싸서 던지므로 원인 체인에서 찾는다.
            DatabaseInitFailure.Kind kind;
            if (hasCause(e, SchemaManagementException.class)) {
                kind = DatabaseInitFailure.Kind.SCHEMA_MISMATCH;
            } else if (isLockedOrReadOnly(e)) {
                kind = DatabaseInitFailure.Kind.LOCKED_OR_READONLY;
            } else {
                kind = DatabaseInitFailure.Kind.UNKNOWN;
            }
            throw failure(kind, e);
        }
    }

    private DatabaseInitFailure failure(DatabaseInitFailure.Kind kind, Throwable cause) {
        return new DatabaseInitFailure(kind, paths.databaseFile(), cause);
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    static boolean isLockedOrReadOnly(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && LOCK_OR_READONLY_CODES.contains(sql.getErrorCode())) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
