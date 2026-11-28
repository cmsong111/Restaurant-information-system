package org.example.rsis.application.settings;

import org.example.rsis.application.port.persistence.ThemePreferenceRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.settings.ThemeMode;

import java.time.Clock;
import java.util.Optional;
import java.util.function.LongPredicate;

public final class ThemeService {
    private final TransactionRunner tx;
    private final ThemePreferenceRepository preferences;
    private final LongPredicate activeAccount;
    private final Clock clock;
    private final Optional<ThemeMode> override;

    public ThemeService(TransactionRunner tx, ThemePreferenceRepository preferences, LongPredicate activeAccount,
                        Clock clock, Optional<ThemeMode> override) {
        this.tx = tx;
        this.preferences = preferences;
        this.activeAccount = activeAccount;
        this.clock = clock;
        this.override = override;
    }

    public boolean overridden() {
        return override.isPresent();
    }

    public ThemeMode load(Optional<Long> owner) {
        return override.orElseGet(() -> tx.readOnly(() -> preferences.find(owner)
                .or(() -> owner.isPresent() ? preferences.find(Optional.empty()) : Optional.empty())
                .orElse(ThemeMode.SYSTEM)));
    }

    public void save(Optional<Long> owner, ThemeMode mode) {
        if (overridden()) {
            throw new IllegalStateException("실행 환경에서 테마 모드를 지정했습니다.");
        }
        tx.writeTxVoid(() -> {
            if (owner.isPresent() && !activeAccount.test(owner.orElseThrow())) {
                throw new SecurityException("활성 계정만 개인 테마를 저장할 수 있습니다.");
            }
            preferences.save(owner, mode, clock.instant());
        });
    }
}
