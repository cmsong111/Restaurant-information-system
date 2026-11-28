package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.account.UserSession;

import java.time.Instant;
import java.util.Optional;

public interface RegistrationRepository {
    Optional<UserSession> createIfEmailAvailable(String email, String displayName, String passwordHash, Instant now);
}
