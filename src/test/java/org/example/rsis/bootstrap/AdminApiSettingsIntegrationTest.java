package org.example.rsis.bootstrap;

import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.security.AdminApiSettingsService;
import org.example.rsis.application.security.AuthService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.settings.ApiCredential;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.entity.AppUserEntity;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;
import org.example.rsis.infrastructure.persistence.repository.JpaApiCredentialRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminApiSettingsIntegrationTest {
    @TempDir Path temp;

    @Test
    void verifiesStoredRolesAndOnlyExposesMaskedStatus() {
        var bootstrap = new DatabaseBootstrap(new AppPaths(temp.resolve("db"), temp.resolve("home")),
                PersistenceEntities.ALL);
        try (var emf = bootstrap.open()) {
            var tx = new JpaTransactionRunner(emf);
            var accounts = new JpaLoginAccountRepository(tx);
            var auth = new AuthService(tx, accounts);
            var service = new AdminApiSettingsService(tx, new AccessGuard(accounts::findActiveRole),
                    new JpaApiCredentialRepository(tx), name -> "KAKAO_JS_KEY".equals(name) ? "synthetic-env-key" : null,
                    Clock.systemUTC());
            var admin = auth.login("admin", "admin".toCharArray());
            var user = auth.login("user7", "user7".toCharArray()).orElseThrow();
            var forged = Optional.of(new UserSession(user.userId(), user.displayName(), UserSession.Role.SYSTEM_ADMIN));
            var storeManager = Optional.of(new UserSession(user.userId(), user.displayName(), UserSession.Role.STORE_ADMIN));
            var key = ApiCredential.KAKAO_MAP;
            assertThrows(SecurityException.class, () -> service.status(Optional.empty()));
            assertThrows(SecurityException.class, () -> service.status(Optional.of(user)));
            assertThrows(SecurityException.class, () -> service.save(storeManager, key, new char[0]));
            assertThrows(SecurityException.class, () -> service.save(forged, key, "rejected-test-value".toCharArray()));
            assertThrows(IllegalArgumentException.class, () -> service.save(admin, key, "not valid".toCharArray()));
            assertEquals(new AdminApiSettingsService.KeyStatus(true, false), service.status(admin).get(key));

            service.save(admin, key, "synthetic-local-key".toCharArray());
            var status = service.status(admin);
            assertEquals(new AdminApiSettingsService.KeyStatus(true, true), status.get(key));
            assertFalse(status.toString().contains("synthetic"));
            tx.readOnly(() -> {
                var property = tx.currentEntityManager().find(SysPropEntity.class, key.property());
                assertTrue(property.isSecret());
                assertEquals("SYSTEM_ADMIN", property.getRequiredRole());
                assertEquals("ADMIN", property.getScopeType());
                assertEquals(admin.orElseThrow().userId(), property.getUpdatedBy());
                assertEquals("synthetic-local-key", property.getPropValue());
                return null;
            });
            service.save(admin, key, new char[0]);
            assertEquals(new AdminApiSettingsService.KeyStatus(true, false), service.status(admin).get(key));

            tx.writeTx(() -> {
                tx.currentEntityManager().find(AppUserEntity.class, admin.orElseThrow().userId()).setStatus("SUSPENDED");
                return null;
            });
            assertThrows(SecurityException.class, () -> service.status(admin));
            assertThrows(SecurityException.class, () -> service.save(admin, key, new char[0]));
        }
    }
}
