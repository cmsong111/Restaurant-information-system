package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.account.UserSession;

import java.util.Optional;

public interface LoginAccountRepository {
    Optional<Credentials> findActiveByLoginId(String loginId);

    record Credentials(UserSession user, String passwordHash) {
        @Override
        public String toString() {
            return "Credentials[userId=" + user.userId() + "]";
        }
    }
}
