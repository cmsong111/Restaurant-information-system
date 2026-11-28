package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.ThemePreferenceRepository;
import org.example.rsis.domain.settings.ThemeMode;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.SysPropEntity;

import java.time.Instant;
import java.util.Optional;

public final class JpaThemePreferenceRepository implements ThemePreferenceRepository {
    private static final String DEFAULT_THEME = "system.appearance.default_theme";
    private final JpaTransactionRunner tx;

    public JpaThemePreferenceRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override public Optional<ThemeMode> find(Optional<Long> owner) {
        return Optional.ofNullable(tx.currentEntityManager().find(SysPropEntity.class, key(owner)))
                .filter(property -> isPreference(property, owner))
                .map(SysPropEntity::getPropValue)
                .map(ThemeMode::parse);
    }

    @Override public void save(Optional<Long> owner, ThemeMode mode, Instant now) {
        var em = tx.currentEntityManager();
        String key = key(owner);
        var property = em.find(SysPropEntity.class, key);
        if (property == null) {
            em.persist(SysPropEntity.appearancePreference(key, owner.orElse(null), mode.name(), now));
        } else if (isPreference(property, owner)) {
            property.changeValue(mode.name(), owner.orElse(null), now);
        } else {
            throw new IllegalStateException("테마 설정의 저장 범위가 올바르지 않습니다.");
        }
    }

    private static boolean isPreference(SysPropEntity property, Optional<Long> owner) {
        return !property.isSecret() && "STRING".equals(property.getValueType())
                && (owner.isPresent()
                ? "USER".equals(property.getScopeType()) && owner.equals(Optional.ofNullable(property.getOwnerUserId()))
                : "SYSTEM".equals(property.getScopeType()) && property.getOwnerUserId() == null);
    }

    private static String key(Optional<Long> owner) {
        return owner.map(id -> "user." + id + ".sysprops.appearance.theme").orElse(DEFAULT_THEME);
    }
}
