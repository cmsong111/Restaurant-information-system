package org.example.rsis.application.security;

import org.example.rsis.application.port.persistence.AccountRepository;
import org.example.rsis.application.port.persistence.AccountRepository.Footprint;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;

import java.time.Clock;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * 본인 계정 관리: 프로필(이름·비밀번호) 변경, 회원 탈퇴, 첫 실행 기본 관리자 자동 로그인.
 * PBKDF2 계산은 트랜잭션 밖에서 하고, 쓰기는 짧은 트랜잭션으로 한다. 비밀번호 배열은 호출자가 소유하고 사용 뒤 지운다.
 */
public final class AccountService {

    /** 시드(V2)의 기본 시스템 관리자. 기본 비밀번호를 쓰는 동안 앱을 열면 자동 로그인하고 변경을 권한다(강제하지 않음). */
    public static final String DEFAULT_ADMIN_LOGIN = "admin";
    static final char[] DEFAULT_ADMIN_PASSWORD = "admin".toCharArray();

    public enum Field { NAME, PASSWORD, CONFIRMATION, CURRENT_PASSWORD, CONSENT, ACCOUNT }

    /** 화면에 보여 줄 본인 계정. 비밀번호 해시는 담지 않는다. */
    public record Profile(long userId, String loginId, String displayName, UserSession.Role role) { }

    /**
     * @param session 변경 뒤 세션(이름이 바뀌면 새 이름). 실패하면 빈 값
     * @param passwordChanged 비밀번호를 바꿨는지(기본 관리자 안내 배너를 내릴 때 쓴다)
     */
    public record Result(Map<Field, String> errors, Optional<UserSession> session, boolean passwordChanged) {
        public Result {
            errors = Map.copyOf(errors);
        }

        public boolean ok() {
            return errors.isEmpty();
        }
    }

    private final TransactionRunner tx;
    private final AccountRepository accounts;
    private final PasswordHasher hasher;
    private final Clock clock;

    public AccountService(TransactionRunner tx, AccountRepository accounts, PasswordHasher hasher, Clock clock) {
        this.tx = tx;
        this.accounts = accounts;
        this.hasher = hasher;
        this.clock = clock;
    }

    /**
     * 기본 관리자({@code admin})가 활성이고 아직 기본 비밀번호({@code admin})를 쓰면 그 세션. 앱 시작 때 EDT 밖에서 한 번 부른다.
     * 비밀번호를 바꾼 뒤에는 자동 로그인하지 않는다.
     */
    public Optional<UserSession> defaultAdminSession() {
        var account = tx.readOnly(() -> accounts.findByLoginId(DEFAULT_ADMIN_LOGIN))
                .filter(AccountRepository.Account::active)
                .filter(a -> a.role() == UserSession.Role.SYSTEM_ADMIN);
        return account.filter(a -> PasswordHasher.verify(DEFAULT_ADMIN_PASSWORD.clone(), a.passwordHash()))
                .map(a -> new UserSession(a.id(), a.displayName(), a.role()));
    }

    public Optional<Profile> profile(Optional<UserSession> session) {
        return session.flatMap(user -> tx.readOnly(() -> accounts.findById(user.userId())))
                .filter(AccountRepository.Account::active)
                .map(a -> new Profile(a.id(), a.email(), a.displayName(), a.role()));
    }

    /** 탈퇴하면 지워지거나 익명으로 남는 본인 데이터 건수(확인 다이얼로그용). */
    public Footprint footprint(Optional<UserSession> session) {
        long userId = session.orElseThrow(() -> new SecurityException("로그인이 필요합니다.")).userId();
        return tx.readOnly(() -> accounts.footprint(userId));
    }

    /** 이름을 바꾸고, 새 비밀번호를 넣었으면 비밀번호도 바꾼다(비어 있으면 그대로). */
    public Result updateProfile(Optional<UserSession> session, String name, char[] newPassword, char[] confirmation) {
        var errors = new EnumMap<Field, String>(Field.class);
        if (session.isEmpty()) {
            errors.put(Field.ACCOUNT, "로그인이 필요합니다.");
            return new Result(errors, Optional.empty(), false);
        }
        String displayName = name == null ? "" : name.strip();
        if (displayName.isEmpty()) {
            errors.put(Field.NAME, "이름을 입력해 주세요.");
        } else if (displayName.length() > 80) {
            errors.put(Field.NAME, "이름은 80자 이내로 입력해 주세요.");
        }
        boolean changePassword = newPassword.length > 0 || confirmation.length > 0;
        if (changePassword) {
            passwordProblem(newPassword).ifPresent(problem -> errors.put(Field.PASSWORD, problem));
            if (!Arrays.equals(newPassword, confirmation)) {
                errors.put(Field.CONFIRMATION, confirmation.length == 0 ? "비밀번호를 다시 입력해 주세요." : "비밀번호가 일치하지 않습니다.");
            }
        }
        if (!errors.isEmpty()) {
            return new Result(errors, Optional.empty(), false);
        }
        String hash = changePassword ? hasher.hash(newPassword) : null;
        UserSession user = session.get();
        boolean updated = tx.writeTx(() -> {
            var account = accounts.findById(user.userId()).filter(AccountRepository.Account::active);
            if (account.isEmpty()) {
                return false;
            }
            accounts.updateProfile(user.userId(), displayName, hash, clock.instant());
            return true;
        });
        if (!updated) {
            errors.put(Field.ACCOUNT, "계정을 찾을 수 없습니다. 다시 로그인해 주세요.");
            return new Result(errors, Optional.empty(), false);
        }
        return new Result(errors, Optional.of(new UserSession(user.userId(), displayName, user.role())), changePassword);
    }

    /**
     * 현재 비밀번호와 동의를 확인하고 탈퇴한다. 마지막 활성 시스템 관리자는 탈퇴할 수 없다(관리 기능이 잠기지 않게).
     * 성공하면 세션은 빈 값이다.
     */
    public Result withdraw(Optional<UserSession> session, char[] currentPassword, boolean consent) {
        var errors = new EnumMap<Field, String>(Field.class);
        if (session.isEmpty()) {
            errors.put(Field.ACCOUNT, "로그인이 필요합니다.");
            return new Result(errors, Optional.empty(), false);
        }
        long userId = session.get().userId();
        var account = tx.readOnly(() -> accounts.findById(userId)).filter(AccountRepository.Account::active);
        if (account.isEmpty()) {
            errors.put(Field.ACCOUNT, "계정을 찾을 수 없습니다. 다시 로그인해 주세요.");
            return new Result(errors, Optional.empty(), false);
        }
        if (currentPassword.length == 0 || !PasswordHasher.verify(currentPassword, account.get().passwordHash())) {
            errors.put(Field.CURRENT_PASSWORD, currentPassword.length == 0 ? "현재 비밀번호를 입력해 주세요." : "비밀번호가 맞지 않습니다.");
        }
        if (!consent) {
            errors.put(Field.CONSENT, "안내 내용에 동의해 주세요.");
        }
        if (!errors.isEmpty()) {
            return new Result(errors, Optional.empty(), false);
        }
        boolean done = tx.writeTx(() -> {
            var current = accounts.findById(userId).filter(AccountRepository.Account::active).orElseThrow();
            if (current.role() == UserSession.Role.SYSTEM_ADMIN && accounts.countActiveSystemAdmins() <= 1) {
                return false;
            }
            accounts.withdraw(userId, clock.instant());
            return true;
        });
        if (!done) {
            errors.put(Field.ACCOUNT, "마지막 시스템 관리자는 탈퇴할 수 없습니다. 다른 관리자를 먼저 지정해 주세요.");
            return new Result(errors, Optional.empty(), false);
        }
        return new Result(errors, Optional.empty(), false);
    }

    /** 가입과 같은 규칙: 8~128자, 영문과 숫자를 모두 포함. */
    static Optional<String> passwordProblem(char[] password) {
        if (password.length < 8 || password.length > 128) {
            return Optional.of("비밀번호는 8~128자로 입력해 주세요.");
        }
        boolean letter = false;
        boolean digit = false;
        for (char c : password) {
            letter |= (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
            digit |= c >= '0' && c <= '9';
        }
        return letter && digit ? Optional.empty() : Optional.of("영문과 숫자를 모두 포함해 주세요.");
    }
}
