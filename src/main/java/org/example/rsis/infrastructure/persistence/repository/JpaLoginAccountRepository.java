package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.LoginAccountRepository;
import org.example.rsis.application.port.persistence.RegistrationRepository;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;

import java.time.Instant;
import java.util.Optional;

public final class JpaLoginAccountRepository implements LoginAccountRepository, RegistrationRepository {
    private final JpaTransactionRunner transactions;

    public JpaLoginAccountRepository(JpaTransactionRunner transactions) {
        this.transactions = transactions;
    }

    public Optional<UserSession.Role> findActiveRole(long userId) {
        var account = transactions.currentEntityManager().find(AppUserEntity.class, userId);
        return account != null && "ACTIVE".equals(account.getStatus())
                ? Optional.of(UserSession.Role.valueOf(account.getRole())) : Optional.empty();
    }

    @Override
    public Optional<Credentials> findActiveByLoginId(String loginId) {
        return transactions.currentEntityManager().createQuery(
                        "select u from AppUserEntity u where u.email = :loginId and u.status = 'ACTIVE'",
                        AppUserEntity.class)
                .setParameter("loginId", loginId)
                .getResultList().stream().findFirst()
                .map(account -> new Credentials(new UserSession(account.getId(), account.getDisplayName(),
                        UserSession.Role.valueOf(account.getRole())), account.getPasswordHash()));
    }

    @Override
    public Optional<UserSession> createIfEmailAvailable(String email, String displayName, String passwordHash, Instant now) {
        var em = transactions.currentEntityManager();
        boolean exists = !em.createQuery("select u.id from AppUserEntity u where lower(u.email) = :email", Long.class)
                .setParameter("email", email)
                .setMaxResults(1)
                .getResultList().isEmpty();
        if (exists) {
            return Optional.empty();
        }
        var account = new AppUserEntity(email, displayName, passwordHash, now);
        em.persist(account);
        return Optional.of(new UserSession(account.getId(), account.getDisplayName(), UserSession.Role.USER));
    }
}
