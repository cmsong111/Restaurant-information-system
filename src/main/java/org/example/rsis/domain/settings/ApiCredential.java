package org.example.rsis.domain.settings;

import org.example.rsis.domain.sync.PublicDataSource;

public enum ApiCredential {
    BUSAN_FOOD(PublicDataSource.BUSAN_FOOD),
    BUSAN_EXEMPLARY(PublicDataSource.BUSAN_EXEMPLARY),
    KAKAO_MAP("카카오 지도 JavaScript 키", "KAKAO_JS_KEY", "admin.data.api.kakao-map.js_key", "MAP");

    private final String label;
    private final String environment;
    private final String property;
    private final String category;

    ApiCredential(PublicDataSource source) {
        this(source.displayName() + " 인증키", source.envVarName(), source.tokenPropKey(), "DATA");
    }

    ApiCredential(String label, String environment, String property, String category) {
        this.label = label;
        this.environment = environment;
        this.property = property;
        this.category = category;
    }

    public String label() { return label; }
    public String environment() { return environment; }
    public String property() { return property; }
    public String category() { return category; }
}
