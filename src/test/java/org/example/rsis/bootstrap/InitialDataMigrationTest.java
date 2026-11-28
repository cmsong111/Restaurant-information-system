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

/** V3 초기 데이터 마이그레이션: 개수·계정 해시·재실행·실제 동기화와의 공존. */
class InitialDataMigrationTest {

    @TempDir
    Path tempDir;

    @Test
    void initialDataSeedsAllStoresMenusReviewsAndUsers() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("db"), tempDir.resolve("home"));
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).open().close();
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).open().close(); // 재실행: 추가 적용 없음

        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", "")) {
            assertEquals(3, count(c, "SELECT COUNT(*) FROM \"flyway_schema_history\" WHERE \"version\" IS NOT NULL"));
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
