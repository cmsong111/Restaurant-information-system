package org.example.rsis.bootstrap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.example.rsis.application.settings.ThemeService;
import org.example.rsis.domain.settings.ThemeMode;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaThemePreferenceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseBootstrapTest {

    private static final Set<String> APP_TABLES = Set.of(
            "APP_USER", "STORE_MANAGER", "USER_BOOKMARK", "STORE", "STORE_OVERRIDE",
            "MENU_ITEM", "REVIEW", "STORE_SOURCE_RECORD", "SYNC_RUN", "SYS_PROPS");

    private static final String VERSIONED_SUCCESS =
            "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" IS NOT NULL AND \"success\"";

    @TempDir
    Path tempDir;

    private AppPaths paths;

    @BeforeEach
    void setUp() {
        paths = new AppPaths(tempDir.resolve("h2").resolve("rsis-test"), tempDir.resolve("home"));
    }

    @Test
    void newDatabaseGetsAllTablesAndSystemDefaults() throws SQLException {
        openAndClose(PersistenceEntities.ALL);

        assertTrue(Files.exists(paths.databaseFile()), "H2 파일이 생성되어야 한다");
        try (Connection c = jdbc()) {
            assertEquals(APP_TABLES, columnsByTable(c).keySet());
            // Flyway는 버전 없는 "<< Empty Schema >>" 표시 행도 남기므로 버전이 있는 행만 센다.
            assertEquals(6, count(c, VERSIONED_SUCCESS));
            assertEquals(3, count(c, "SELECT COUNT(*) FROM SYS_PROPS WHERE scope_type = 'SYSTEM'"));
            assertEquals(3, count(c, "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                    + "WHERE CONSTRAINT_SCHEMA = 'PUBLIC' AND CONSTRAINT_TYPE = 'FOREIGN KEY'"));
        }
    }

    @Test
    void reopeningAppliesNothingAndKeepsChangedValues() throws SQLException {
        EntityManagerFactory emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
        try (var em = emf.createEntityManager()) {
            em.getTransaction().begin();
            em.find(SysPropEntity.class, "system.cache.image.max_mb").changeValue("512", null, Instant.now());
            em.getTransaction().commit();
        } finally {
            emf.close();
        }

        openAndClose(PersistenceEntities.ALL);

        try (Connection c = jdbc()) {
            assertEquals(6, count(c, VERSIONED_SUCCESS));
            assertEquals(3, count(c, "SELECT COUNT(*) FROM SYS_PROPS"));
            assertEquals("512", string(c, "SELECT prop_value FROM SYS_PROPS WHERE prop_key = 'system.cache.image.max_mb'"));
        }
    }

    @Test
    void changedMigrationChecksumIsReportedAsMismatch() throws SQLException {
        openAndClose(PersistenceEntities.ALL);
        execute("UPDATE \"flyway_schema_history\" SET \"checksum\" = \"checksum\" + 1 WHERE \"version\" = '1'");

        var failure = assertThrows(DatabaseInitFailure.class, () -> openAndClose(PersistenceEntities.ALL));
        assertEquals(DatabaseInitFailure.Kind.MIGRATION_MISMATCH, failure.kind());
        assertEquals(paths.databaseFile(), failure.databaseFile());
        var diagnostic = StartupDiagnostics.database(paths, failure);
        assertEquals("MIGRATION_MISMATCH", diagnostic.code());
        assertEquals(paths.logDir(), diagnostic.actionFolder());
        assertEquals(1, diagnostic.exitCode());
    }

    @Test
    void legacyHistorySurvivesV6UpgradeWithZeroNewOutcomeCounts() throws SQLException {
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).migrateOnlyUpTo("5").open().close();
        execute("""
                INSERT INTO SYNC_RUN(source_code, operation_code, status, started_at, updated_count, unchanged_count)
                VALUES ('BUSAN_FOOD', 'getFoodKr', 'SUCCESS', CURRENT_TIMESTAMP, 7, 8)
                """);
        openAndClose(PersistenceEntities.ALL);
        try (var connection = jdbc()) {
            assertEquals(6, count(connection, VERSIONED_SUCCESS));
            assertEquals(1, count(connection, """
                    SELECT COUNT(*) FROM SYNC_RUN WHERE updated_count = 7 AND unchanged_count = 8
                    AND linked_count = 0 AND pending_count = 0 AND skipped_count = 0
                    """));
        }
    }

    @Test
    void databaseNewerThanAppIsReportedAsMismatch() throws SQLException {
        openAndClose(PersistenceEntities.ALL);
        execute("INSERT INTO \"flyway_schema_history\" (\"installed_rank\", \"version\", \"description\", \"type\", "
                + "\"script\", \"checksum\", \"installed_by\", \"execution_time\", \"success\") "
                + "VALUES (99, '999', 'future', 'SQL', 'V999__future.sql', 0, 'sa', 0, TRUE)");

        var failure = assertThrows(DatabaseInitFailure.class, () -> openAndClose(PersistenceEntities.ALL));
        assertEquals(DatabaseInitFailure.Kind.MIGRATION_MISMATCH, failure.kind());
    }

    @Test
    void entityThatDoesNotMatchMigrationsIsReportedAsSchemaMismatch() {
        var failure = assertThrows(DatabaseInitFailure.class, () -> openAndClose(List.of(BrokenStoreEntity.class)));
        assertEquals(DatabaseInitFailure.Kind.SCHEMA_MISMATCH, failure.kind());
        var diagnostic = StartupDiagnostics.database(paths, failure);
        assertEquals("SCHEMA_MISMATCH", diagnostic.code());
        assertTrue(diagnostic.copyText().toLowerCase(java.util.Locale.ROOT).contains("column_not_in_migration"));
        assertEquals("진단 정보 복사", diagnostic.actionLabel());
    }

    /** ERD(설계 문서)와 Flyway 결과 스키마의 테이블·컬럼이 같아야 한다. 스키마를 바꿀 때 둘을 함께 갱신한다. */
    @Test
    void migratedSchemaMatchesErdDocument() throws Exception {
        openAndClose(PersistenceEntities.ALL);

        JsonNode collections = new ObjectMapper()
                .readTree(Path.of("docs", "rsis-tobe.erd.json").toFile())
                .get("collections");
        Map<String, Set<String>> erd = new TreeMap<>();
        Map<String, String> tableNameById = new TreeMap<>();
        collections.get("tableEntities").forEach(t -> {
            tableNameById.put(t.get("id").asText(), t.get("name").asText().toUpperCase());
            erd.put(t.get("name").asText().toUpperCase(), new TreeSet<>());
        });
        collections.get("tableColumnEntities").forEach(col -> erd
                .get(tableNameById.get(col.get("tableId").asText()))
                .add(col.get("name").asText().toUpperCase()));

        try (Connection c = jdbc()) {
            assertEquals(erd, columnsByTable(c));
        }
    }

    @Test
    void classifiesH2LockErrorCode() {
        var locked = new RuntimeException("wrap", new SQLException("locked", "HY000", 90020));
        var other = new RuntimeException("wrap", new SQLException("syntax", "42000", 42001));

        assertTrue(DatabaseBootstrap.isLockedOrReadOnly(locked));
        assertFalse(DatabaseBootstrap.isLockedOrReadOnly(other));
    }

    @Test
    void startupDiagnosticsUseSafeDetailsAndCorrectExitActions() {
        var lock = StartupDiagnostics.appLock(paths);
        assertEquals("APP_LOCK", lock.code());
        assertEquals(0, lock.exitCode());
        assertTrue(lock.copyText().contains(paths.instanceLockFile().toString()));
        var raw = new SQLException("jdbc:h2:mem:db;PASSWORD=secret", "HY000", 90020);
        var failure = new DatabaseInitFailure(DatabaseInitFailure.Kind.LOCKED_OR_READONLY, paths.databaseFile(), raw);
        var db = StartupDiagnostics.database(paths, failure);
        assertEquals(paths.databaseFile().getParent(), db.actionFolder());
        assertTrue(db.copyText().contains("H2 90020"));
        assertFalse(db.copyText().contains("PASSWORD"));

        var migration = StartupDiagnostics.database(paths,
                new DatabaseInitFailure(DatabaseInitFailure.Kind.MIGRATION_FAILED, paths.databaseFile(), raw));
        assertEquals("MIGRATION_FAILED", migration.code());
        assertEquals(paths.logDir(), migration.actionFolder());
        assertFalse(migration.copyText().contains("PASSWORD"));
    }

    @Test
    void themeModesPersistByOwnerAndGuestsKeepTheirOwnDefault() throws SQLException {
        Optional<Long> guest = Optional.empty();
        var user = Optional.of(2L);
        var other = Optional.of(3L);
        try (var emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open()) {
            var service = themeService(emf, Optional.empty());
            assertEquals(ThemeMode.SYSTEM, service.load(guest));
            service.save(guest, ThemeMode.DARK);
            assertEquals(ThemeMode.DARK, service.load(user), "개인값이 없는 사용자는 기본값을 따른다");
            service.save(user, ThemeMode.LIGHT);
            service.save(other, ThemeMode.SYSTEM);
        }
        try (var emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open()) {
            var service = themeService(emf, Optional.empty());
            assertEquals(ThemeMode.DARK, service.load(guest));
            assertEquals(ThemeMode.LIGHT, service.load(user));
            assertEquals(ThemeMode.SYSTEM, service.load(other));
            var forced = themeService(emf, Optional.of(ThemeMode.DARK));
            assertEquals(ThemeMode.DARK, forced.load(user));
            assertThrows(IllegalStateException.class, () -> forced.save(user, ThemeMode.DARK));
            assertThrows(SecurityException.class, () -> service.save(Optional.of(Long.MAX_VALUE), ThemeMode.DARK));
        }
        try (var c = jdbc()) {
            assertEquals(1, count(c, """
                    SELECT COUNT(*) FROM SYS_PROPS WHERE prop_key = 'user.2.sysprops.appearance.theme'
                    AND scope_type = 'USER' AND owner_user_id = 2 AND NOT is_secret
                    """));
        }
    }

    private static ThemeService themeService(EntityManagerFactory emf, Optional<ThemeMode> forced) {
        var tx = new JpaTransactionRunner(emf);
        var accounts = new JpaLoginAccountRepository(tx);
        return new ThemeService(tx, new JpaThemePreferenceRepository(tx), id -> accounts.findActiveRole(id).isPresent(),
                Clock.systemUTC(), forced);
    }

    private void openAndClose(List<Class<?>> entities) {
        new DatabaseBootstrap(paths, entities).open().close();
    }

    private Connection jdbc() throws SQLException {
        return DriverManager.getConnection(paths.jdbcUrl(), "sa", "");
    }

    private void execute(String sql) throws SQLException {
        try (Connection c = jdbc(); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static Map<String, Set<String>> columnsByTable(Connection c) throws SQLException {
        Map<String, Set<String>> result = new TreeMap<>();
        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT TABLE_NAME, COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS "
                     + "WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME <> 'flyway_schema_history'")) {
            while (rs.next()) {
                result.computeIfAbsent(rs.getString(1), k -> new TreeSet<>()).add(rs.getString(2));
            }
        }
        return result;
    }

    private static long count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String string(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    @Entity
    @Table(name = "STORE")
    static class BrokenStoreEntity {
        @Id
        @Column(name = "id")
        Long id;

        @Column(name = "column_not_in_migration")
        String missing;
    }
}
