package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.security.AuthService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/** 로그인 요청의 수명과 EDT 상태를 관리한다. */
public final class LoginController {
    public enum Status { IDLE, REQUIRED, CHECKING, INVALID, UNAVAILABLE }

    private static final Logger log = LoggerFactory.getLogger(LoginController.class);
    private final StateStore<Status> state;
    private final StateStore<Optional<UserSession>> session;
    private final AuthService auth;
    private final ExecutorService dbRead;
    private final RequestGate gate = RequestGate.forDatabase();
    private final Runnable onSuccess;
    private Attempt pending;

    public LoginController(StateStore<Status> state, StateStore<Optional<UserSession>> session,
                           AuthService auth, ExecutorService dbRead, Runnable onSuccess) {
        this.state = state;
        this.session = session;
        this.auth = auth;
        this.dbRead = dbRead;
        this.onSuccess = onSuccess;
    }

    /** 입력 배열의 소유권을 받아 성공·실패·취소 시 지운다. */
    public void submit(String loginId, char[] password) {
        if (state.current() == Status.CHECKING) {
            clear(password);
            return;
        }
        if (loginId.isBlank() || password.length == 0) {
            clear(password);
            state.update(ignored -> Status.REQUIRED);
            return;
        }
        var attempt = new Attempt(password);
        pending = attempt;
        long token = gate.nextToken();
        state.update(ignored -> Status.CHECKING);
        try {
            gate.track(dbRead.submit(() -> check(loginId, attempt, token)));
        } catch (RejectedExecutionException e) {
            attempt.close();
            pending = null;
            state.update(ignored -> Status.UNAVAILABLE);
        }
    }

    public void leave() {
        gate.cancelCurrent();
        if (pending != null) {
            pending.close();
            pending = null;
        }
        state.update(ignored -> Status.IDLE);
    }

    private void check(String loginId, Attempt attempt, long token) {
        char[] password = attempt.take();
        if (password == null) {
            return;
        }
        try {
            var result = auth.login(loginId, password);
            SwingUtilities.invokeLater(() -> complete(token, result, Status.INVALID));
        } catch (RuntimeException e) {
            log.warn("로컬 로그인 확인 중 오류가 발생했습니다");
            SwingUtilities.invokeLater(() -> complete(token, Optional.empty(), Status.UNAVAILABLE));
        } finally {
            clear(password);
        }
    }

    private void complete(long token, Optional<UserSession> result, Status failure) {
        if (!gate.isLatest(token)) {
            return;
        }
        pending = null;
        if (result.isPresent()) {
            session.update(ignored -> result);
            onSuccess.run();
        } else {
            state.update(ignored -> failure);
        }
    }

    private static void clear(char[] password) {
        Arrays.fill(password, '\0');
    }

    private static final class Attempt {
        private char[] password;

        private Attempt(char[] password) {
            this.password = password;
        }

        synchronized char[] take() {
            char[] value = password;
            password = null;
            return value;
        }

        synchronized void close() {
            if (password != null) {
                clear(password);
                password = null;
            }
        }
    }
}
