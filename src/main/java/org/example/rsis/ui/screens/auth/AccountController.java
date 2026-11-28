package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.port.persistence.AccountRepository.Footprint;
import org.example.rsis.application.security.AccountService;
import org.example.rsis.application.security.AccountService.Field;
import org.example.rsis.application.security.AccountService.Profile;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.state.StateStore;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * 내 계정 화면의 프로필 수정·회원 탈퇴. 조회는 DB 조회 실행기, 저장·탈퇴(PBKDF2 포함)는 DB 쓰기 실행기에서 하고 결과만 EDT로 넘긴다.
 * 세션 상태는 EDT에서 미리 읽어 넘긴다. 비밀번호 배열은 작업이 끝나면 지운다.
 */
public final class AccountController {

    public record State(Optional<Profile> profile, boolean loading, boolean saving, Map<Field, String> errors,
                        String message) {
        public static final State INITIAL = new State(Optional.empty(), false, false, Map.of(), "");

        public State {
            errors = Map.copyOf(errors);
        }

        State with(boolean loading, boolean saving, Map<Field, String> errors, String message) {
            return new State(profile, loading, saving, errors, message);
        }
    }

    private final StateStore<State> state;
    private final AccountService accounts;
    private final StateStore<Optional<UserSession>> session;
    private final StateStore<Boolean> defaultAdminNotice;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final Consumer<Runnable> toEdt;

    public AccountController(StateStore<State> state, AccountService accounts, StateStore<Optional<UserSession>> session,
                             StateStore<Boolean> defaultAdminNotice, ExecutorService reads, ExecutorService writes,
                             Consumer<Runnable> toEdt) {
        this.state = state;
        this.accounts = accounts;
        this.session = session;
        this.defaultAdminNotice = defaultAdminNotice;
        this.reads = reads;
        this.writes = writes;
        this.toEdt = toEdt;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    /** 현재 세션의 프로필을 읽는다. 로그아웃 상태면 비운다. */
    public void load() {
        var user = session.current();
        if (user.isEmpty()) {
            state.update(ignored -> State.INITIAL);
            return;
        }
        state.update(old -> old.with(true, false, Map.of(), ""));
        submit(reads, () -> {
            var profile = accounts.profile(user);
            toEdt.accept(() -> state.update(old -> new State(profile, false, false, Map.of(), "")));
        }, () -> state.update(old -> old.with(false, false, Map.of(), "계정 정보를 불러오지 못했습니다.")));
    }

    /** 이름을 저장하고, 새 비밀번호를 넣었으면 바꾼다. 전달한 배열은 여기서 지운다. */
    public void save(String name, char[] newPassword, char[] confirmation) {
        var user = session.current();
        if (state.current().saving()) {
            Arrays.fill(newPassword, '\0');
            Arrays.fill(confirmation, '\0');
            return;
        }
        state.update(old -> old.with(false, true, Map.of(), ""));
        submit(writes, () -> {
            try {
                var result = accounts.updateProfile(user, name, newPassword, confirmation);
                toEdt.accept(() -> {
                    if (!result.ok()) {
                        state.update(old -> old.with(false, false, result.errors(), ""));
                        return;
                    }
                    result.session().ifPresent(updated -> session.update(old -> Optional.of(updated)));
                    if (result.passwordChanged()) {
                        defaultAdminNotice.update(old -> false);
                    }
                    state.update(old -> new State(old.profile().map(p -> new Profile(p.userId(), p.loginId(),
                            result.session().orElseThrow().displayName(), p.role())), false, false, Map.of(),
                            result.passwordChanged() ? "이름과 비밀번호를 저장했습니다." : "변경사항을 저장했습니다."));
                });
            } finally {
                Arrays.fill(newPassword, '\0');
                Arrays.fill(confirmation, '\0');
            }
        }, () -> {
            Arrays.fill(newPassword, '\0');
            Arrays.fill(confirmation, '\0');
            state.update(old -> old.with(false, false, Map.of(), "저장하지 못했습니다. 잠시 후 다시 시도해 주세요."));
        });
    }

    /** 탈퇴 확인 다이얼로그에 보여 줄 본인 데이터 건수. */
    public void footprint(Consumer<Footprint> onReady, Runnable onFailure) {
        var user = session.current();
        submit(reads, () -> {
            var footprint = accounts.footprint(user);
            toEdt.accept(() -> onReady.accept(footprint));
        }, onFailure);
    }

    /** 탈퇴한다. 성공하면 로그아웃 상태가 된다. 전달한 배열은 여기서 지운다. */
    public void withdraw(char[] currentPassword, boolean consent, Consumer<AccountService.Result> onDone) {
        var user = session.current();
        submit(writes, () -> {
            try {
                var result = accounts.withdraw(user, currentPassword, consent);
                toEdt.accept(() -> {
                    if (result.ok()) {
                        defaultAdminNotice.update(old -> false);
                        session.update(old -> Optional.empty());
                        state.update(ignored -> State.INITIAL);
                    }
                    onDone.accept(result);
                });
            } finally {
                Arrays.fill(currentPassword, '\0');
            }
        }, () -> {
            Arrays.fill(currentPassword, '\0');
            onDone.accept(new AccountService.Result(Map.of(Field.ACCOUNT, "탈퇴를 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),
                    Optional.empty(), false));
        });
    }

    private void submit(ExecutorService executor, Runnable work, Runnable onFailureOnEdt) {
        Runnable guarded = () -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                toEdt.accept(onFailureOnEdt);
            }
        };
        try {
            executor.execute(guarded);
        } catch (RejectedExecutionException e) {
            onFailureOnEdt.run();
        }
    }
}
