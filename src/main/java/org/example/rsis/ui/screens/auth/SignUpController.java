package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.security.RegistrationService;
import org.example.rsis.application.security.RegistrationService.Field;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public final class SignUpController {
    public record State(boolean saving, Map<Field, String> errors, String message) {
        public static final State IDLE = new State(false, Map.of(), "");
    }

    private static final State SAVING = new State(true, Map.of(), "가입 정보를 확인하고 있습니다.");
    private static final State UNAVAILABLE = new State(false, Map.of(), "가입을 완료할 수 없습니다. 잠시 후 다시 시도해 주세요.");

    private final StateStore<State> state;
    private final RegistrationService registration;
    private final ExecutorService dbWrite;
    private final Consumer<UserSession> onSuccess;
    private final RequestGate gate = RequestGate.forDatabase();
    private AtomicReference<Passwords> pending;

    public SignUpController(StateStore<State> state, RegistrationService registration, ExecutorService dbWrite,
                            Consumer<UserSession> onSuccess) {
        this.state = state;
        this.registration = registration;
        this.dbWrite = dbWrite;
        this.onSuccess = onSuccess;
    }

    public void submit(String name, String email, char[] password, char[] confirmation) {
        var passwords = new Passwords(password, confirmation);
        if (state.current().saving()) {
            passwords.clear();
            return;
        }
        var attempt = new AtomicReference<>(passwords);
        pending = attempt;
        long token = gate.nextToken();
        state.update(ignored -> SAVING);
        try {
            gate.track(dbWrite.submit(() -> register(token, attempt, name, email)));
        } catch (RejectedExecutionException e) {
            clearPending();
            state.update(ignored -> UNAVAILABLE);
        }
    }

    public void leave() {
        gate.cancelCurrent();
        clearPending();
        state.update(ignored -> State.IDLE);
    }

    private void register(long token, AtomicReference<Passwords> attempt, String name, String email) {
        Passwords passwords = attempt.getAndSet(null);
        if (passwords == null) {
            return;
        }
        try {
            var result = registration.register(name, email, passwords.value(), passwords.confirmation());
            SwingUtilities.invokeLater(() -> {
                if (gate.isLatest(token)) {
                    pending = null;
                    result.user().ifPresentOrElse(onSuccess, () ->
                            state.update(ignored -> new State(false, result.errors(), "")));
                }
            });
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(SignUpController.class).warn("로컬 회원가입 처리 중 오류가 발생했습니다");
            SwingUtilities.invokeLater(() -> {
                if (gate.isLatest(token)) {
                    pending = null;
                    state.update(ignored -> UNAVAILABLE);
                }
            });
        } finally {
            passwords.clear();
        }
    }

    private void clearPending() {
        if (pending != null) {
            Passwords passwords = pending.getAndSet(null);
            if (passwords != null) {
                passwords.clear();
            }
            pending = null;
        }
    }

    private record Passwords(char[] value, char[] confirmation) {
        @Override public String toString() { return "Passwords[redacted]"; }

        private void clear() {
            Arrays.fill(value, '\0');
            Arrays.fill(confirmation, '\0');
        }
    }
}
