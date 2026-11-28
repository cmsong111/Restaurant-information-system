package org.example.rsis.bootstrap;

import jakarta.validation.Validation;
import org.example.rsis.application.security.AuthService;
import org.example.rsis.application.security.PasswordHasher;
import org.example.rsis.application.security.RegistrationService;
import org.example.rsis.application.security.RegistrationService.Field;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistrationIntegrationTest {
    @TempDir Path temp;

    @Test
    void validatesFormAndPersistsOnlyOneAccountForTheSameEmail() {
        var bootstrap = new DatabaseBootstrap(new AppPaths(temp.resolve("db"), temp.resolve("home")),
                PersistenceEntities.ALL).migrateOnlyUpTo("2");
        var password = "LocalTest8".toCharArray();
        UserSession registered;
        try (var emf = bootstrap.open(); var factory = Validation.buildDefaultValidatorFactory()) {
            var tx = new JpaTransactionRunner(emf);
            var repo = new JpaLoginAccountRepository(tx);
            var registration = new RegistrationService(factory.getValidator(), tx, repo,
                    new PasswordHasher(), Clock.systemUTC());

            var invalid = registration.register(" ", "wrong-email", "short".toCharArray(), new char[0]);
            assertEquals(Set.of(Field.NAME, Field.EMAIL, Field.PASSWORD, Field.CONFIRMATION), invalid.errors().keySet());
            assertTrue(invalid.user().isEmpty());
            assertTrue(registration.register("회원", "new@example.org", "lettersOnly".toCharArray(),
                    "lettersOnly".toCharArray()).errors().containsKey(Field.PASSWORD));
            assertTrue(registration.register("회원", "new@example.org", password,
                    "OtherPass9".toCharArray()).errors().containsKey(Field.CONFIRMATION));

            var result = registration.register(" 회원 ", " New@Example.org ", password, password);
            assertTrue(result.errors().isEmpty());
            registered = result.user().orElseThrow();
            assertEquals("회원", registered.displayName());
            assertEquals(UserSession.Role.USER, registered.role());

            var duplicate = registration.register("다른 회원", "NEW@example.org", password, password);
            assertEquals(Set.of(Field.EMAIL), duplicate.errors().keySet());
            assertTrue(duplicate.user().isEmpty());
            var hash = tx.readOnly(() -> repo.findActiveByLoginId("new@example.org").orElseThrow().passwordHash());
            assertTrue(hash.startsWith(PasswordHasher.SCHEME + "$"));
            assertFalse(hash.contains("LocalTest8"));
        }
        try (var emf = bootstrap.open()) {
            var tx = new JpaTransactionRunner(emf);
            var auth = new AuthService(tx, new JpaLoginAccountRepository(tx));
            assertEquals(registered, auth.login("NEW@Example.org", password).orElseThrow());
        }
    }
}
