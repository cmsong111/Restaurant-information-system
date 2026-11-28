package org.example.rsis.application.security;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccountService.Field;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 시드 DB(admin, user1~50)로 기본 관리자 자동 로그인, 프로필·비밀번호 변경, 탈퇴를 검증한다. */
class AccountServiceIntegrationTest {

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private JpaTransactionRunner tx;
    private AccountService accounts;
    private AuthService auth;

    @BeforeEach
    void setUp() {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).open();
        tx = new JpaTransactionRunner(emf);
        accounts = new AccountService(tx, new JpaAccountRepository(tx), new PasswordHasher(1_000, new SecureRandom()),
                Clock.systemUTC());
        auth = new AuthService(tx, new JpaLoginAccountRepository(tx));
    }

    @AfterEach
    void tearDown() {
        emf.close();
    }

    @Test
    void defaultAdminLogsInAutomaticallyUntilThePasswordChanges() {
        var admin = accounts.defaultAdminSession();
        assertTrue(admin.isPresent());
        assertEquals(UserSession.Role.SYSTEM_ADMIN, admin.get().role());

        var result = accounts.updateProfile(admin, "관리자", "admin1234".toCharArray(), "admin1234".toCharArray());

        assertTrue(result.ok());
        assertTrue(result.passwordChanged());
        assertTrue(accounts.defaultAdminSession().isEmpty(), "비밀번호를 바꾸면 더 이상 자동 로그인하지 않는다");
        assertTrue(auth.login("admin", "admin1234".toCharArray()).isPresent());
        assertTrue(auth.login("admin", "admin".toCharArray()).isEmpty());
    }

    @Test
    void profileUpdateValidatesAndKeepsPasswordWhenLeftBlank() {
        var user = auth.login("user7", "user7".toCharArray());

        var invalid = accounts.updateProfile(user, " ", "short".toCharArray(), "other".toCharArray());
        assertEquals(java.util.Set.of(Field.NAME, Field.PASSWORD, Field.CONFIRMATION), invalid.errors().keySet());
        assertEquals("영문과 숫자를 모두 포함해 주세요.",
                accounts.updateProfile(user, "이름", "onlyletters".toCharArray(), "onlyletters".toCharArray()).errors().get(Field.PASSWORD));

        var renamed = accounts.updateProfile(user, "  새 이름  ", new char[0], new char[0]);
        assertTrue(renamed.ok());
        assertFalse(renamed.passwordChanged());
        assertEquals("새 이름", renamed.session().orElseThrow().displayName());
        assertEquals("새 이름", accounts.profile(user).orElseThrow().displayName());
        assertTrue(auth.login("user7", "user7".toCharArray()).isPresent(), "비밀번호를 비우면 그대로 둔다");
    }

    @Test
    void withdrawalRemovesPersonalDataButKeepsReviews() {
        var user = auth.login("user7", "user7".toCharArray());
        long userId = user.orElseThrow().userId();
        sql("INSERT INTO USER_BOOKMARK (user_id, store_id, created_at) VALUES (" + userId + ", 2, CURRENT_TIMESTAMP)");
        var footprint = accounts.footprint(user);
        assertEquals(1, footprint.bookmarks());
        long reviews = number("SELECT COUNT(*) FROM REVIEW WHERE author_id = " + userId);

        assertEquals(java.util.Set.of(Field.CURRENT_PASSWORD, Field.CONSENT),
                accounts.withdraw(user, "wrong".toCharArray(), false).errors().keySet());
        var done = accounts.withdraw(user, "user7".toCharArray(), true);

        assertTrue(done.ok());
        assertTrue(done.session().isEmpty());
        assertTrue(auth.login("user7", "user7".toCharArray()).isEmpty());
        assertEquals("WITHDRAWN", text("SELECT status FROM APP_USER WHERE id = " + userId));
        assertEquals(0, number("SELECT COUNT(*) FROM USER_BOOKMARK WHERE user_id = " + userId));
        assertEquals(reviews, number("SELECT COUNT(*) FROM REVIEW WHERE author_id = " + userId), "리뷰는 지우지 않는다");
        assertEquals(0, number("SELECT COUNT(*) FROM APP_USER WHERE email = 'user7'"), "로그인 아이디를 비워 다시 가입할 수 있다");
    }

    @Test
    void lastSystemAdminCannotWithdraw() {
        var admin = accounts.defaultAdminSession();

        var result = accounts.withdraw(admin, "admin".toCharArray(), true);

        assertTrue(result.errors().containsKey(Field.ACCOUNT));
        assertTrue(auth.login("admin", "admin".toCharArray()).isPresent());
    }

    private void sql(String sql) {
        tx.writeTxVoid(() -> tx.currentEntityManager().createNativeQuery(sql).executeUpdate());
    }

    private long number(String sql) {
        return tx.readOnly(() -> ((Number) tx.currentEntityManager().createNativeQuery(sql).getSingleResult()).longValue());
    }

    private String text(String sql) {
        return tx.readOnly(() -> String.valueOf(tx.currentEntityManager().createNativeQuery(sql).getSingleResult()));
    }
}
