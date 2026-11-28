package org.example.rsis.ui.screens.settings;

import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.security.AdminApiSettingsService;
import org.example.rsis.application.security.AdminApiSettingsService.KeyStatus;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.settings.ApiCredential;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

public final class AdminApiSettingsController {
    public record State(boolean visible, boolean busy, Map<ApiCredential, KeyStatus> keys, String message) {
        public static final State HIDDEN = new State(false, false, Map.of(), "");
    }

    private final StateStore<State> state;
    private final AdminApiSettingsService service;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final RequestGate requests = RequestGate.forDatabase();
    private final Set<Long> pending = new HashSet<>();
    private Optional<UserSession> session = Optional.empty();

    public AdminApiSettingsController(StateStore<State> state, AdminApiSettingsService service,
                                      ExecutorService reads, ExecutorService writes) {
        this.state = state;
        this.service = service;
        this.reads = reads;
        this.writes = writes;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void show(Optional<UserSession> current) {
        requests.cancelCurrent();
        session = current;
        state.update(ignored -> State.HIDDEN);
        if (AccessGuard.canManageSystem(current)) {
            refresh("");
        }
    }

    private void refresh(String success) {
        var actor = session;
        state.update(old -> new State(true, true, old.keys(), ""));
        if (pending.contains(actor.orElseThrow().userId())) {
            return;
        }
        long token = requests.nextToken();
        try {
            requests.track(reads.submit(() -> {
                try {
                    var rows = service.status(actor);
                    SwingUtilities.invokeLater(() -> {
                        if (requests.isLatest(token)) {
                            state.update(ignored -> new State(true, false, rows, success));
                        }
                    });
                } catch (SecurityException e) {
                    SwingUtilities.invokeLater(() -> {
                        if (requests.isLatest(token)) {
                            state.update(ignored -> State.HIDDEN);
                        }
                    });
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(() -> readFailed(token));
                }
            }));
        } catch (RejectedExecutionException e) {
            readFailed(token);
        }
    }

    private void readFailed(long token) {
        if (requests.isLatest(token)) {
            state.update(old -> new State(true, false, old.keys(), "API 키 설정을 불러오지 못했습니다."));
        }
    }

    /** 전달받은 비밀 입력 배열의 수명은 여기에서 관리한다. */
    public void save(ApiCredential key, char[] value, boolean clear) {
        var actor = session;
        if (!AccessGuard.canManageSystem(actor) || state.current().busy()) {
            Arrays.fill(value, '\0');
            return;
        }
        if (!clear && !hasText(value)) {
            Arrays.fill(value, '\0');
            state.update(old -> new State(true, false, old.keys(), "저장할 API 키를 입력해 주세요."));
            return;
        }
        long userId = actor.orElseThrow().userId();
        pending.add(userId);
        state.update(old -> new State(true, true, old.keys(), ""));
        try {
            writes.execute(() -> {
                String error = null;
                try {
                    service.save(actor, key, value);
                } catch (IllegalArgumentException e) {
                    error = "공백 없는 API 키를 입력해 주세요.";
                } catch (SecurityException e) {
                    SwingUtilities.invokeLater(() -> {
                        pending.remove(userId);
                        if (actor.equals(session)) {
                            state.update(ignored -> State.HIDDEN);
                        }
                    });
                    return;
                } catch (RuntimeException e) {
                    error = "API 키 설정을 저장하지 못했습니다.";
                } finally {
                    Arrays.fill(value, '\0');
                }
                String outcome = error;
                SwingUtilities.invokeLater(() -> finish(actor, clear, outcome));
            });
        } catch (RejectedExecutionException e) {
            Arrays.fill(value, '\0');
            finish(actor, clear, "API 키 설정을 저장하지 못했습니다.");
        }
    }

    private static boolean hasText(char[] value) {
        for (char unit : value) {
            if (!Character.isWhitespace(unit)) {
                return true;
            }
        }
        return false;
    }

    private void finish(Optional<UserSession> actor, boolean clear, String error) {
        pending.remove(actor.orElseThrow().userId());
        if (actor.equals(session)) {
            if (error == null) {
                refresh(clear ? "로컬 API 키를 지웠습니다." : "로컬 API 키를 저장했습니다.");
            } else {
                state.update(old -> new State(true, false, old.keys(), error));
            }
        }
    }
}
