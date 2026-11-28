package org.example.rsis.application.security;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.rsis.application.port.persistence.RegistrationRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;

import java.nio.CharBuffer;
import java.time.Clock;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** 가입 입력을 검증하고 해시 생성 후 짧은 쓰기 트랜잭션으로 저장한다. */
public final class RegistrationService {
    public enum Field { NAME, EMAIL, PASSWORD, CONFIRMATION }

    public record Result(Map<Field, String> errors, Optional<UserSession> user) {
        public Result {
            errors = Map.copyOf(errors);
        }
    }

    private record Input(
            @NotBlank(message = "이름을 입력해 주세요.")
            @Size(max = 80, message = "이름은 {max}자 이내로 입력해 주세요.") String name,
            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식으로 입력해 주세요.")
            @Size(max = 180, message = "이메일은 {max}자 이내로 입력해 주세요.") String email,
            @Size(min = 8, max = 128, message = "비밀번호는 {min}~{max}자로 입력해 주세요.")
            @Pattern(regexp = "(?s)(?=.*[A-Za-z])(?=.*[0-9]).*", message = "영문과 숫자를 모두 포함해 주세요.")
            CharSequence password) {
        @Override public String toString() { return "RegistrationInput[redacted]"; }
    }

    private final Validator validator;
    private final TransactionRunner transactions;
    private final RegistrationRepository accounts;
    private final PasswordHasher hasher;
    private final Clock clock;

    public RegistrationService(Validator validator, TransactionRunner transactions, RegistrationRepository accounts,
                               PasswordHasher hasher, Clock clock) {
        this.validator = validator;
        this.transactions = transactions;
        this.accounts = accounts;
        this.hasher = hasher;
        this.clock = clock;
    }

    /** 비밀번호 배열은 호출자가 소유하고 사용 뒤 지운다. */
    public Result register(String name, String email, char[] password, char[] confirmation) {
        var input = new Input(name.strip(), email.strip().toLowerCase(Locale.ROOT), CharBuffer.wrap(password));
        var errors = new EnumMap<Field, String>(Field.class);
        validator.validate(input).stream()
                .sorted(java.util.Comparator.comparing(violation ->
                        violation.getConstraintDescriptor().getAnnotation() instanceof Pattern ? 1 : 0))
                .forEach(violation -> errors.putIfAbsent(
                        Field.valueOf(violation.getPropertyPath().toString().toUpperCase(Locale.ROOT)),
                        violation.getMessage()));
        if (confirmation.length == 0 || !Arrays.equals(password, confirmation)) {
            errors.put(Field.CONFIRMATION, confirmation.length == 0
                    ? "비밀번호를 다시 입력해 주세요." : "비밀번호가 일치하지 않습니다.");
        }
        if (!errors.isEmpty()) {
            return new Result(errors, Optional.empty());
        }
        String hash = hasher.hash(password);
        var user = transactions.writeTx(() -> accounts.createIfEmailAvailable(
                input.email(), input.name(), hash, clock.instant()));
        if (user.isEmpty()) {
            errors.put(Field.EMAIL, "이미 등록된 이메일입니다.");
        }
        return new Result(errors, user);
    }
}
