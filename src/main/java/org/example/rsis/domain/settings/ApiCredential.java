package org.example.rsis.domain.settings;

import org.example.rsis.domain.sync.PublicDataSource;

import java.util.Optional;

/**
 * 관리자가 관리하는 API 키({@code SYS_PROPS}, {@code scope_type=ADMIN}, {@code is_secret=true}).
 * 공공데이터는 공통 키 하나로 모든 출처가 동작하고, 출처별 키는 필요할 때만 따로 넣는다.
 */
public enum ApiCredential {
    DATAGO_COMMON("공공데이터포털 공통 인증키", "ODCLOUD_API_KEY", "admin.data.api.datago.token", "DATA", null),
    BUSAN_FOOD(PublicDataSource.BUSAN_FOOD),
    BUSAN_EXEMPLARY(PublicDataSource.BUSAN_EXEMPLARY),
    BUSAN_KIDS_CARD(PublicDataSource.BUSAN_KIDS_CARD),
    KAKAO_MAP("카카오 지도 JavaScript 키", "KAKAO_JS_KEY", "admin.data.api.kakao-map.js_key", "MAP", null);

    private final String label;
    private final String environment;
    private final String property;
    private final String category;
    private final PublicDataSource source;

    ApiCredential(PublicDataSource source) {
        this(source.displayName() + " 개별 인증키 (선택)", source.envVarName(), source.tokenPropKey(), "DATA", source);
    }

    ApiCredential(String label, String environment, String property, String category, PublicDataSource source) {
        this.label = label;
        this.environment = environment;
        this.property = property;
        this.category = category;
        this.source = source;
    }

    public String label() { return label; }
    public String environment() { return environment; }
    public String property() { return property; }
    public String category() { return category; }

    /** 출처별 키면 그 출처. */
    public Optional<PublicDataSource> source() { return Optional.ofNullable(source); }

    public static ApiCredential forSource(PublicDataSource source) {
        for (ApiCredential credential : values()) {
            if (credential.source == source) {
                return credential;
            }
        }
        throw new IllegalArgumentException("출처 인증키가 등록되지 않았습니다: " + source);
    }
}
