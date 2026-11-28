package org.example.rsis.bootstrap;

import org.example.rsis.application.security.AuthService;
import org.example.rsis.application.security.PasswordHasher;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.dev.PublicDataFixtures;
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

/**
 * V2~V5 시드 마이그레이션: 개수·계정 해시·재실행·버전별 ID 시작값·실제 동기화와의 공존.
 * V3은 부산맛집(중복 95건 병합) + 모범음식점 + 아동급식카드(보강) 실측을 반영한 646곳이다.
 */
class InitialDataMigrationTest {

    static final long STORES = 646;
    static final long SOURCE_RECORDS = 1207;
    static final long MENUS = 2627;
    static final long REVIEWS = 1840;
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
            assertEquals(STORES, count(c, "SELECT COUNT(*) FROM STORE"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE deleted_at IS NOT NULL"), "시드에 숨김 매장을 남기지 않는다");
            assertEquals(SOURCE_RECORDS, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD WHERE match_status = 'PENDING_REVIEW'"),
                    "검토 대기는 큐레이션으로 모두 확정했다");
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD r WHERE r.store_id IS NOT NULL "
                    + "AND NOT EXISTS (SELECT 1 FROM STORE s WHERE s.id = r.store_id)"), "출처 레코드는 모두 있는 매장을 가리킨다");
            assertEquals(444, count(c, "SELECT COUNT(*) FROM STORE WHERE is_busan_food"));
            assertEquals(241, count(c, "SELECT COUNT(*) FROM STORE WHERE is_exemplary"));
            assertEquals(412, count(c, "SELECT COUNT(*) FROM STORE WHERE is_kids_card"));
            assertEquals(51, count(c, "SELECT COUNT(*) FROM APP_USER"));
            assertEquals(1, count(c, "SELECT COUNT(*) FROM APP_USER WHERE role = 'SYSTEM_ADMIN'"));
            assertEquals(MENUS, count(c, "SELECT COUNT(*) FROM MENU_ITEM"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM MENU_ITEM WHERE price_krw < 1000 OR name ~ '^[0-9]+$'"),
                    "가격 쉼표에서 잘린 메뉴가 없어야 한다");
            assertEquals(REVIEWS, count(c, "SELECT COUNT(*) FROM REVIEW"));
            assertEquals(221, count(c, "SELECT COUNT(*) FROM STORE WHERE image_url LIKE 'https://picsum.photos/seed/rsis-store-%'"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE image_url IS NULL"));

            // 채운 데이터 품질
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE phone IS NULL OR latitude IS NULL OR district_code IS NULL "
                    + "OR description IS NULL OR representative_menu IS NULL"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE phone LIKE '82%' OR road_address LIKE '%대한민국'"),
                    "국제 형식 전화번호·영문 지도식 주소 꼬리를 국내 형식으로 다듬는다");
            assertEquals(0, count(c, "SELECT COUNT(*) FROM STORE WHERE latitude < 34.8 OR latitude > 35.5 OR longitude < 128.7 OR longitude > 129.4"));
            assertEquals(0, count(c, "SELECT COUNT(*) FROM (SELECT normalized_name, phone FROM STORE GROUP BY normalized_name, phone "
                    + "HAVING COUNT(*) > 1)"), "같은 상호·전화의 매장이 둘 이상 남지 않는다");
            assertEquals(1, count(c, "SELECT COUNT(*) FROM STORE WHERE normalized_name LIKE '1969부원동칼국수%'"),
                    "1969 부원동 칼국수 / 남포본점 중복을 한 곳으로 합쳤다");

            assertTrue(PasswordHasher.verify("admin".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'admin'")));
            assertTrue(PasswordHasher.verify("user7".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'user7'")));
            assertFalse(PasswordHasher.verify("wrong".toCharArray(), string(c, "SELECT password_hash FROM APP_USER WHERE email = 'user7'")));
        }
    }

    /** 각 버전까지만 적용해도 시드 개수가 맞고, 앱이 새로 넣는 행의 ID가 시드 ID와 겹치지 않는다. */
    @Test
    void eachSeedVersionStandsAloneAndMovesIdentityPastSeedIds() throws Exception {
        assertSeedVersion("2", 1, 0, 0, 0, 0);
        assertSeedVersion("3", 1, STORES, SOURCE_RECORDS, 0, 0);
        assertSeedVersion("4", 1, STORES, SOURCE_RECORDS, MENUS, 0);
        assertSeedVersion("5", 51, STORES, SOURCE_RECORDS, MENUS, REVIEWS);
    }

    private void assertSeedVersion(String version, long users, long stores, long sources, long menus, long reviews) throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("v" + version), tempDir.resolve("home-v" + version));
        new DatabaseBootstrap(paths, PersistenceEntities.ALL).migrateOnlyUpTo(version).open().close();
        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", "")) {
            assertEquals(users, count(c, "SELECT COUNT(*) FROM APP_USER"), "V" + version + " 계정");
            assertEquals(1, count(c, "SELECT COUNT(*) FROM APP_USER WHERE email = 'admin' AND role = 'SYSTEM_ADMIN'"));
            assertEquals(stores, count(c, "SELECT COUNT(*) FROM STORE"), "V" + version + " 매장");
            assertEquals(sources, count(c, "SELECT COUNT(*) FROM STORE_SOURCE_RECORD"), "V" + version + " 출처 레코드");
            assertEquals(menus, count(c, "SELECT COUNT(*) FROM MENU_ITEM"), "V" + version + " 메뉴");
            assertEquals(reviews, count(c, "SELECT COUNT(*) FROM REVIEW"), "V" + version + " 리뷰");

            // 병합으로 매장 ID 중간이 비므로 "개수 + 1"이 아니라 "최대 ID + 1"이어야 한다.
            assertEquals(nextId(c, "APP_USER"), insertedId(c, "INSERT INTO APP_USER (email, password_hash, display_name, created_at, updated_at) "
                    + "VALUES ('new-user', 'x', '새 사용자', " + NOW + ", " + NOW + ")"));
            long expectedStore = nextId(c, "STORE");
            long storeId = insertedId(c, "INSERT INTO STORE (name, normalized_name, created_at, updated_at) "
                    + "VALUES ('새 가게', '새가게', " + NOW + ", " + NOW + ")");
            assertEquals(expectedStore, storeId);
            assertEquals(nextId(c, "STORE_SOURCE_RECORD"), insertedId(c, "INSERT INTO STORE_SOURCE_RECORD (source_code, external_key, last_seen_at, content_hash, normalized_payload) "
                    + "VALUES ('BUSAN_FOOD', 'new-key', " + NOW + ", 'hash', '{}')"));
            assertEquals(nextId(c, "MENU_ITEM"), insertedId(c, "INSERT INTO MENU_ITEM (store_id, name, price_krw, created_at, updated_at) "
                    + "VALUES (" + storeId + ", '새 메뉴', 9000, " + NOW + ", " + NOW + ")"));
            assertEquals(nextId(c, "REVIEW"), insertedId(c, "INSERT INTO REVIEW (store_id, author_id, title, body, rating, created_at, updated_at) "
                    + "VALUES (" + storeId + ", 1, '제목', '본문', 5, " + NOW + ", " + NOW + ")"));
        }
    }

    private static long nextId(Connection c, String table) throws Exception {
        return count(c, "SELECT COALESCE(MAX(id), 0) + 1 FROM " + table);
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

    /** 시드를 만든 실측 응답을 세 출처 모두 다시 동기화해도 새 매장·변경이 생기지 않는다. */
    @Test
    void realSyncOnTopOfInitialDataChangesNothing() throws Exception {
        AppPaths paths = new AppPaths(tempDir.resolve("db2"), tempDir.resolve("home2"));
        var emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open();
        try {
            var tx = new JpaTransactionRunner(emf);
            var importer = new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), Clock.systemUTC());

            var food = importer.apply(PublicDataSource.BUSAN_FOOD, PublicDataFixtures.busanFood());
            var exemplary = importer.apply(PublicDataSource.BUSAN_EXEMPLARY, PublicDataFixtures.exemplary());
            var kids = importer.apply(PublicDataSource.BUSAN_KIDS_CARD, PublicDataFixtures.kidsCard());

            assertEquals(539, food.unchanged(), "병합한 중복 레코드도 출처 레코드로 남아 있어 그대로 식별된다");
            assertEquals(241, exemplary.unchanged());
            assertEquals(0, food.inserted() + exemplary.inserted() + exemplary.linked() + exemplary.pending());
            assertEquals(427, kids.unchanged(), "연결·거절로 확정한 아동급식카드 레코드");
            assertEquals(0, kids.linked() + kids.pending(), "매칭되지 않던 가맹점은 다시 건너뛴다");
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
