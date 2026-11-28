package org.example.rsis.application.security;

import org.example.rsis.domain.settings.ApiCredential;
import org.example.rsis.domain.sync.PublicDataSource;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * 공공데이터 출처의 인증키를 찾는다. 출처별 키가 공통 키보다 먼저이고, 각각 환경변수가 로컬 저장값({@code SYS_PROPS})보다 먼저다.
 *
 * <ol>
 *   <li>출처별 환경변수 (예: {@code RSIS_DATAGO_BUSAN_FOOD_KEY})</li>
 *   <li>출처별 로컬 저장값 (예: {@code admin.data.api.busan-food.token})</li>
 *   <li>공통 환경변수 {@code ODCLOUD_API_KEY}</li>
 *   <li>공통 로컬 저장값 {@code admin.data.api.datago.token}</li>
 * </ol>
 *
 * <p>로컬 값은 DB를 읽으므로 EDT가 아닌 실행기에서 호출한다. 키 값은 로그·예외에 남기지 않는다.
 */
public final class ApiCredentialResolver {

    /** 어느 단계의 키가 쓰이는지. 화면에는 값 대신 이것만 보여 준다. */
    public enum Origin {
        SOURCE_ENVIRONMENT("출처별 환경변수"),
        SOURCE_LOCAL("출처별 저장값"),
        COMMON_ENVIRONMENT("공통 환경변수"),
        COMMON_LOCAL("공통 저장값"),
        NONE("키 없음");

        private final String label;

        Origin(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** 찾은 키. {@link #toString()}은 값을 포함하지 않는다. */
    public record Resolved(Origin origin, Optional<String> value) {
        public static final Resolved NONE = new Resolved(Origin.NONE, Optional.empty());

        @Override
        public String toString() {
            return "Resolved[origin=" + origin + "]";
        }
    }

    private final Function<String, String> environment;
    private final Function<String, String> local;

    /**
     * @param environment 환경변수 이름 → 값 ({@code System::getenv})
     * @param local       {@code SYS_PROPS} 키 → 값
     */
    public ApiCredentialResolver(Function<String, String> environment, Function<String, String> local) {
        this.environment = Objects.requireNonNull(environment, "environment");
        this.local = Objects.requireNonNull(local, "local");
    }

    public Resolved resolve(PublicDataSource source) {
        ApiCredential own = ApiCredential.forSource(source);
        ApiCredential common = ApiCredential.DATAGO_COMMON;
        return first(environment.apply(own.environment()), Origin.SOURCE_ENVIRONMENT)
                .or(() -> first(local.apply(own.property()), Origin.SOURCE_LOCAL))
                .or(() -> first(environment.apply(common.environment()), Origin.COMMON_ENVIRONMENT))
                .or(() -> first(local.apply(common.property()), Origin.COMMON_LOCAL))
                .orElse(Resolved.NONE);
    }

    /** 값을 읽지 않고 설정 여부만으로 적용 단계를 계산한다(관리 화면용). */
    public static Origin originOf(boolean sourceEnvironment, boolean sourceLocal,
                                  boolean commonEnvironment, boolean commonLocal) {
        if (sourceEnvironment) return Origin.SOURCE_ENVIRONMENT;
        if (sourceLocal) return Origin.SOURCE_LOCAL;
        if (commonEnvironment) return Origin.COMMON_ENVIRONMENT;
        if (commonLocal) return Origin.COMMON_LOCAL;
        return Origin.NONE;
    }

    private static Optional<Resolved> first(String value, Origin origin) {
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(new Resolved(origin, Optional.of(value.strip())));
    }
}
