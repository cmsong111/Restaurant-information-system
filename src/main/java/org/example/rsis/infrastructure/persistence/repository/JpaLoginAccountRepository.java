package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.LoginAccountRepository;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;

import java.util.Optional;

public final class JpaLoginAccountRepository implements LoginAccountRepository {
    private final JpaTransactionRunner transactions;

    public JpaLoginAccountRepository(JpaTransactionRunner transactions) {
        this.transactions = transactions;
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
}
