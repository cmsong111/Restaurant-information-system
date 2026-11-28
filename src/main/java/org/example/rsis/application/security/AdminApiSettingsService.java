package org.example.rsis.application.security;

import org.example.rsis.application.port.persistence.ApiCredentialRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.settings.ApiCredential;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** 관리자 키는 새 값으로 교체하며, 화면에는 유효한 설정 출처와 로컬 저장 여부만 전달한다. */
public final class AdminApiSettingsService {
    /** @param applied 출처별 키일 때 실제로 쓰이는 키 단계(출처별·공통, 환경변수·저장값) */
    public record KeyStatus(boolean fromEnvironment, boolean savedLocally, Optional<ApiCredentialResolver.Origin> applied) {
        public KeyStatus(boolean fromEnvironment, boolean savedLocally) {
            this(fromEnvironment, savedLocally, Optional.empty());
        }
    }

    private final TransactionRunner transactions;
    private final AccessGuard access;
    private final ApiCredentialRepository repository;
    private final Function<String, String> environment;
    private final Clock clock;

    public AdminApiSettingsService(TransactionRunner transactions, AccessGuard access, ApiCredentialRepository repository,
                                   Function<String, String> environment, Clock clock) {
        this.transactions = transactions;
        this.access = access;
        this.repository = repository;
        this.environment = environment;
        this.clock = clock;
    }

    public Map<ApiCredential, KeyStatus> status(Optional<UserSession> session) {
        return transactions.readOnly(() -> {
            access.requireSystemAdmin(session);
            var raw = new EnumMap<ApiCredential, KeyStatus>(ApiCredential.class);
            for (ApiCredential key : ApiCredential.values()) {
                String external = environment.apply(key.environment());
                raw.put(key, new KeyStatus(external != null && !external.isBlank(), repository.hasValue(key)));
            }
            KeyStatus common = raw.get(ApiCredential.DATAGO_COMMON);
            var states = new EnumMap<ApiCredential, KeyStatus>(ApiCredential.class);
            raw.forEach((key, s) -> states.put(key, key.source().isEmpty() ? s : new KeyStatus(s.fromEnvironment(), s.savedLocally(),
                    Optional.of(ApiCredentialResolver.originOf(s.fromEnvironment(), s.savedLocally(),
                            common.fromEnvironment(), common.savedLocally())))));
            return Map.copyOf(states);
        });
    }

    /** 값이 비어 있으면 로컬 설정을 지운다. 전달받은 배열은 호출자가 지운다. */
    public void save(Optional<UserSession> session, ApiCredential key, char[] value) {
        transactions.writeTx(() -> {
            access.requireSystemAdmin(session);
            String clean = new String(value).strip();
            if (clean.length() > 2048 || clean.chars().anyMatch(Character::isWhitespace)) {
                throw new IllegalArgumentException("공백 없는 API 키를 입력해 주세요.");
            }
            repository.change(key, clean.isEmpty() ? null : clean, session.orElseThrow().userId(), clock.instant());
            return null;
        });
    }
}
