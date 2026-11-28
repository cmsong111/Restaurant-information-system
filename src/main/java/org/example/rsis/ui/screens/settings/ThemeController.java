package org.example.rsis.ui.screens.settings;

import org.example.rsis.application.port.system.OsThemeDetector;
import org.example.rsis.application.settings.ThemeService;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.settings.ThemeMode;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/** 앱 수명 동안 계정 설정과 OS 테마의 변화를 반영한다. 메서드는 EDT에서 호출한다. */
public final class ThemeController implements AutoCloseable {
    private static final int SYSTEM_REFRESH_MS = 5_000;
    private static final String SAVE_ERROR = "테마를 저장하지 못했습니다. 다시 선택해 주세요.";
    private static final String LOAD_ERROR = "저장된 테마를 불러오지 못했습니다.";

    public record State(ThemeMode mode, ResolvedTheme osTheme, boolean loading, boolean saving, String error) {
        public ResolvedTheme resolved() {
            return mode.resolve(osTheme);
        }

        State withMode(ThemeMode mode, boolean loading, boolean saving, String error) {
            return new State(mode, osTheme, loading, saving, error);
        }
    }

    private final ThemeService service;
    private final OsThemeDetector detector;
    private final StateStore<State> state;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final ExecutorService system;
    private final RequestGate loads = RequestGate.forDatabase();
    private final Timer timer;
    private Optional<Long> owner;
    private boolean checkingOs;
    private boolean closed;

    public ThemeController(ThemeService service, OsThemeDetector detector, StateStore<State> state,
                           Optional<Long> initialOwner, ExecutorService reads, ExecutorService writes, ExecutorService system) {
        this.service = service;
        this.detector = detector;
        this.state = state;
        this.owner = initialOwner;
        this.reads = reads;
        this.writes = writes;
        this.system = system;
        timer = new Timer(SYSTEM_REFRESH_MS, event -> pollSystem());
        timer.start();
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public Subscription onResolvedTheme(Consumer<ResolvedTheme> listener) {
        return state.subscribe(State::resolved, listener);
    }

    boolean overridden() {
        return service.overridden();
    }

    public void showOwner(Optional<Long> next) {
        if (closed || owner.equals(next)) {
            return;
        }
        owner = next;
        if (!overridden()) {
            reload();
        }
    }

    void reload() {
        if (closed || overridden()) {
            return;
        }
        var target = owner;
        long token = loads.nextToken();
        state.update(s -> s.withMode(s.mode(), true, s.saving(), ""));
        Runnable failed = () -> loadFinished(token, ThemeMode.SYSTEM, LOAD_ERROR);
        try {
            loads.track(reads.submit(() -> {
                try {
                    var mode = service.load(target);
                    SwingUtilities.invokeLater(() -> loadFinished(token, mode, ""));
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(failed);
                }
            }));
        } catch (RejectedExecutionException e) {
            failed.run();
        }
    }

    private void loadFinished(long token, ThemeMode mode, String error) {
        if (loads.isLatest(token)) {
            state.update(s -> s.withMode(mode, false, s.saving(), error));
            pollSystem();
        }
    }

    void select(ThemeMode mode) {
        var current = state.current();
        if (closed || overridden() || current.loading() || current.saving()
                || (current.mode() == mode && current.error().isEmpty())) {
            return;
        }
        var target = owner;
        state.update(s -> s.withMode(s.mode(), false, true, ""));
        try {
            writes.submit(() -> {
                try {
                    service.save(target, mode);
                    SwingUtilities.invokeLater(() -> saveFinished(target, mode, ""));
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(() -> saveFinished(target, mode, SAVE_ERROR));
                }
            });
        } catch (RejectedExecutionException e) {
            saveFinished(target, mode, SAVE_ERROR);
        }
    }

    private void saveFinished(Optional<Long> target, ThemeMode mode, String error) {
        if (closed) {
            return;
        }
        if (!owner.equals(target)) {
            state.update(s -> s.withMode(s.mode(), s.loading(), false, s.error()));
            return;
        }
        if (error.isEmpty()) {
            loads.cancelCurrent();
            state.update(s -> s.withMode(mode, false, false, ""));
            pollSystem();
        } else {
            state.update(s -> s.withMode(s.mode(), s.loading(), false, error));
        }
    }

    private void pollSystem() {
        if (closed || checkingOs || state.current().mode() != ThemeMode.SYSTEM) {
            return;
        }
        checkingOs = true;
        try {
            system.execute(() -> {
                ResolvedTheme resolved;
                try {
                    resolved = detector.detect();
                } catch (RuntimeException e) {
                    resolved = ResolvedTheme.LIGHT;
                }
                ResolvedTheme result = resolved;
                SwingUtilities.invokeLater(() -> {
                    checkingOs = false;
                    if (!closed) {
                        state.update(s -> new State(s.mode(), result, s.loading(), s.saving(), s.error()));
                    }
                });
            });
        } catch (RejectedExecutionException e) {
            checkingOs = false;
        }
    }

    @Override public void close() {
        closed = true;
        timer.stop();
        loads.cancelCurrent();
    }
}
