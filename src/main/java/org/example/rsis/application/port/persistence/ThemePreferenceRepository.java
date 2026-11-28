package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.settings.ThemeMode;

import java.time.Instant;
import java.util.Optional;

public interface ThemePreferenceRepository {
    Optional<ThemeMode> find(Optional<Long> owner);
    void save(Optional<Long> owner, ThemeMode mode, Instant now);
}
