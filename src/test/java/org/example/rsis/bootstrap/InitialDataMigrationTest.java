package org.example.rsis.bootstrap;

import org.example.rsis.application.security.AuthService;
import org.example.rsis.application.security.PasswordHasher;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.dev.BusanFoodFixtures;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** V2~V5 시드 마이그레이션: 개수·계정 해시·재실행·버전별 ID 시작값·실제 동기화와의 공존. */
class InitialDataMigrationTest {

    private static final String NOW = "TIMESTAMP WITH TIME ZONE '2026-11-28 00:00:00Z'";

    @TempDir
    Path tempDir;

    @Test
    void initialDataSeedsAllStoresMenusReviewsAndUsers() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("db"), tempDir.resolve("home"));
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).open().close();
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).open().close(); // 재실행: 추가 적용 없음

        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", "")) {
            assertEquals(5, count(c, "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" IS NOT NULL"));
            assertEquals(539, count(c, "SELECT COUNT(*) FROM STORE"));
            assertEquals(539, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD WHERE store_id IS NOT NULL"));
            assertEquals(51, count(c, "SELECT COUNT(*) FROM APP_USER"));
            assertEquals(1, count(c, "SELECT COUNT(*) FROM APP_USER WHERE role = 'SYSTEM_ADMIN'"));
            assertTrue(count(c, "SELECT COUNT(*) FROM MENU_ITEM") >= 539 * 3);
            assertEquals(0, count(c, "SELECT COUNT(*) FROM MENU_ITEM WHERE price_krw < 1000 OR name ~ '^[0-9]+$'"),
                    "가격 쉼표에서 잘린 메뉴가 없어야 한다");
            assertTrue(count(c, "SELECT COUNT(*) FROM REVIEW") >= 1000);
            assertEquals(47, count(c, "SELECT COUNT(*) FROM STORE WHERE image_url LIKE 'https://picsum.photos/seed/rsis-store-%'"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE image_url IS NULL"));

            assertTrue(PasswordHasher.verify("admin".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'admin'")));
            assertTrue(PasswordHasher.verify("user7".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'user7'")));
            assertFalse(PasswordHasher.verify("wrong".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'user7'")));
        }
    }

    /** 각 버전까지만 적용해도 시드 개수가 맞고, 앱이 새로 넣는 행의 ID가 시드 ID와 겹치지 않는다. */
    @Test
    void eachSeedVersionStandsAloneAndMovesIdentityPastSeedIds() throws Exception {
        assertSeedVersion("2", 1, 0, 0, 0);
        assertSeedVersion("3", 1, 539, 0, 0);
        assertSeedVersion("4", 1, 539, 2209, 0);
        assertSeedVersion("5", 51, 539, 2209, 1550);
    }

    private void assertSeedVersion(String version, long users, long stores, long menus, long reviews) throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("v" + version), tempDir.resolve("home-v" + version));
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).migrateOnlyUpTo(version).open().close();
        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", "")) {
            assertEquals(users, count(c, "SELECT COUNT(*) FROM APP_USER"), "V" + version + " 계정");
            assertEquals(1, count(c, "SELECT COUNT(*) FROM APP_USER WHERE email = 'admin' AND role = 'SYSTEM_ADMIN'"));
            assertEquals(stores, count(c, "SELECT COUNT(*) FROM STORE"), "V" + version + " 매장");
            assertEquals(stores, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD"), "V" + version + " 출처 레코드");
            assertEquals(menus, count(c, "SELECT COUNT(*) FROM MENU_ITEM"), "V" + version + " 메뉴");
            assertEquals(reviews, count(c, "SELECT COUNT(*) FROM REVIEW"), "V" + version + " 리뷰");

            assertEquals(users + 1, insertedId(c, "INSERT INTO APP_USER (email, password_hash, display_name, created_at, updated_at) "
                    + "VALUES ('new-user', 'x', '새 사용자', " + NOW + ", " + NOW + ")"));
            long storeId = insertedId(c, "INSERT INTO STORE (name, normalized_name, created_at, updated_at) "
                    + "VALUES ('새 가게', '새가게', " + NOW + ", " + NOW + ")");
            assertEquals(stores + 1, storeId);
            assertEquals(stores + 1, insertedId(c, "INSERT INTO STORE_SOURCE_RECORD (source_code, external_key, last_seen_at, content_hash, normalized_payload) "
                    + "VALUES ('BUSAN_FOOD', 'new-key', " + NOW + ", 'hash', '{}')"));
            assertEquals(menus + 1, insertedId(c, "INSERT INTO MENU_ITEM (store_id, name, price_krw, created_at, updated_at) "
                    + "VALUES (" + storeId + ", '새 메뉴', 9000, " + NOW + ", " + NOW + ")"));
            assertEquals(reviews + 1, insertedId(c, "INSERT INTO REVIEW (store_id, author_id, title, body, rating, created_at, updated_at) "
                    + "VALUES (" + storeId + ", 1, '제목', '본문', 5, " + NOW + ", " + NOW + ")"));
        }
    }

    private static long insertedId(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement()) {
            s.executeUpdate(sql, new String[]{"ID"});
            try (ResultSet keys = s.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    @Test
    void realSyncOnTopOfInitialDataChangesNothing() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("db2"), tempDir.resolve("home2"));
        var emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
        try {
            var tx = new JpaTransactionRunner(emf);
            var result = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemUTC())
                    .apply(PublicDataSource.BUSAN_FOOD, BusanFoodFixtures.loadAll());

            assertEquals(0, result.inserted(), "초기 데이터 가게는 출처 레코드로 식별되어 중복 생성되지 않는다");
            assertEquals(539, result.unchanged(), "같은 실측 응답이면 변경 없음");
        } finally {
            emf.close();
        }
    }

    @Test
    void loginUsesMigratedAccountsAndRejectsInactiveAccounts() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("login-db"), tempDir.resolve("login-home"));
        try (var emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open()) {
            var tx = new JpaTransactionRunner(emf);
            var auth = new AuthService(tx, new JpaLoginAccountRepository(tx));

            var user = auth.login(" user7 ", "user7".toCharArray()).orElseThrow();
            assertTrue(user.userId() > 0);
            assertFalse(user.displayName().isBlank());
            assertEquals(UserSession.Role.USER, user.role());
            assertEquals(UserSession.Role.SYSTEM_ADMIN,
                    auth.login("admin", "admin".toCharArray()).orElseThrow().role());
            assertTrue(auth.login("user7", "wrong".toCharArray()).isEmpty());
            assertTrue(auth.login("missing", "user7".toCharArray()).isEmpty());

            try (Connection connection = DriverManager.getConnection(paths.jdbcUrl(), "sa", "");
                    var update = connection.prepareStatement("UPDATE APP_USER SET status = ? WHERE email = 'user7'")) {
                for (String status : new String[]{"SUSPENDED", "WITHDRAWN"}) {
                    update.setString(1, status);
                    assertEquals(1, update.executeUpdate());
                    assertTrue(auth.login("user7", "user7".toCharArray()).isEmpty());
                }
            }
        }
    }

    private static long count(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String string(Connection c, String sql) throws Exception {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
