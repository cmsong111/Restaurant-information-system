package org.example.rsis.bootstrap;

import jakarta.persistence.EntityManagerFactory;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.h2.api.ErrorCode;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.hibernate.tool.schema.spi.SchemaManagementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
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

    public DatabaseBootstrap(AppPaths paths, List<Class<?>> managedClasses) {
        this.paths = paths;
        this.managedClasses = List.copyOf(managedClasses);
    }

    public EntityManagerFactory open() {
        prepareDirectory();
        migrate();
        return createEntityManagerFactory();
    }

    private void prepareDirectory() {
        try {
            Files.createDirectories(paths.databaseBasePath().getParent());
        } catch (IOException e) {
            throw failure(DatabaseInitFailure.Kind.LOCKED_OR_READONLY, e);
        }
    }

    private void migrate() {
        try {
            var result = Flyway.configure()
                    .dataSource(paths.jdbcUrl(), USER, PASSWORD)
                    .locations(MIGRATION_LOCATION)
                    .load()
                    .migrate();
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
        managedClasses.forEach(config::managedClass);
        try {
            return config.createEntityManagerFactory();
        } catch (SchemaManagementException e) {
            throw failure(DatabaseInitFailure.Kind.SCHEMA_MISMATCH, e);
        } catch (RuntimeException e) {
            throw failure(isLockedOrReadOnly(e)
                    ? DatabaseInitFailure.Kind.LOCKED_OR_READONLY
                    : DatabaseInitFailure.Kind.UNKNOWN, e);
        }
    }

    private DatabaseInitFailure failure(DatabaseInitFailure.Kind kind, Throwable cause) {
        return new DatabaseInitFailure(kind, paths.databaseFile(), cause);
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
