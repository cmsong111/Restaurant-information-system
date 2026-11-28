package org.example.rsis.infrastructure.persistence.repository;

import jakarta.persistence.EntityManager;
import org.example.rsis.application.port.persistence.AccountRepository;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;

import java.time.Instant;
import java.util.Optional;

/** {@link AccountRepository}의 JPA 구현. */
public final class JpaAccountRepository implements AccountRepository {

    /** 탈퇴 계정의 로그인 아이디. {@code email}은 유일·필수라 계정 ID로 채워 다시 가입할 수 있게 비운다. */
    static final String WITHDRAWN_LOGIN_PREFIX = "withdrawn-";
    static final String WITHDRAWN_NAME = "탈퇴한 사용자";
    /** 어떤 비밀번호로도 맞지 않는 해시 자리 값(PBKDF2 형식이 아님). */
    static final String UNUSABLE_HASH = "!";

    private final JpaTransactionRunner tx;

    public JpaAccountRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override
    public Optional<Account> findById(long userId) {
        return Optional.ofNullable(em().find(AppUserEntity.class, userId)).map(JpaAccountRepository::account);
    }

    @Override
    public Optional<Account> findByLoginId(String loginId) {
        return em().createQuery("select u from AppUserEntity u where u.email = :login", AppUserEntity.class)
                .setParameter("login", loginId)
                .getResultStream().findFirst()
                .map(JpaAccountRepository::account);
    }

    @Override
    public void updateProfile(long userId, String displayName, String passwordHash, Instant now) {
        AppUserEntity user = em().find(AppUserEntity.class, userId);
        if (user == null) {
            throw new IllegalStateException("계정이 없습니다.");
        }
        user.setDisplayName(displayName);
        if (passwordHash != null) {
            user.setPasswordHash(passwordHash);
        }
        user.setUpdatedAt(now);
    }

    @Override
    public long countActiveSystemAdmins() {
        return em().createQuery("select count(u) from AppUserEntity u where u.role = 'SYSTEM_ADMIN' and u.status = 'ACTIVE'",
                Long.class).getSingleResult();
    }

    @Override
    public Footprint footprint(long userId) {
        var em = em();
        return new Footprint(
                count(em, "SELECT COUNT(*) FROM USER_BOOKMARK WHERE user_id = :id", userId),
                count(em, "SELECT COUNT(*) FROM STORE_MANAGER WHERE user_id = :id", userId),
                count(em, "SELECT COUNT(*) FROM REVIEW WHERE author_id = :id AND deleted_at IS NULL", userId));
    }

    @Override
    public void withdraw(long userId, Instant now) {
        var em = em();
        AppUserEntity user = em.find(AppUserEntity.class, userId);
        if (user == null) {
            throw new IllegalStateException("계정이 없습니다.");
        }
        em.createNativeQuery("DELETE FROM USER_BOOKMARK WHERE user_id = :id").setParameter("id", userId).executeUpdate();
        em.createNativeQuery("DELETE FROM STORE_MANAGER WHERE user_id = :id").setParameter("id", userId).executeUpdate();
        em.createNativeQuery("DELETE FROM SYS_PROPS WHERE scope_type = 'USER' AND (owner_user_id = :id OR prop_key LIKE :prefix)")
                .setParameter("id", userId).setParameter("prefix", "user." + userId + ".%").executeUpdate();
        user.setEmail(WITHDRAWN_LOGIN_PREFIX + userId);
        user.setPasswordHash(UNUSABLE_HASH);
        user.setDisplayName(WITHDRAWN_NAME);
        user.setExternalUserId(null);
        user.setStatus("WITHDRAWN");
        user.setUpdatedAt(now);
    }

    private static long count(EntityManager em, String sql, long userId) {
        return ((Number) em.createNativeQuery(sql).setParameter("id", userId).getSingleResult()).longValue();
    }

    private static Account account(AppUserEntity u) {
        return new Account(u.getId(), u.getEmail(), u.getDisplayName(), UserSession.Role.valueOf(u.getRole()),
                u.getStatus(), u.getPasswordHash());
    }

    private EntityManager em() {
        return tx.currentEntityManager();
    }
}
