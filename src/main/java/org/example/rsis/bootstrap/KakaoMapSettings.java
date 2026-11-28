package org.example.rsis.bootstrap;

import org.example.rsis.domain.settings.ApiCredential;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

public record KakaoMapSettings(String jsKey, int port) {
    private static final int DEFAULT_PORT = 18765;
    private static final Logger log = LoggerFactory.getLogger(KakaoMapSettings.class);

    public static KakaoMapSettings load(Function<String, String> env, Function<String, String> local) {
        var credential = ApiCredential.KAKAO_MAP;
        String key = resolve(env, local, credential.environment(), credential.property());
        String port = resolve(env, local, "KAKAO_LOOPBACK_PORT", "system.kakao.loopback_port");
        try {
            int number = Integer.parseInt(port);
            if (number >= 1 && number <= 65_535) {
                return new KakaoMapSettings(key, number);
            }
        } catch (NumberFormatException e) {
            // 미설정 또는 잘못된 값은 기본 포트를 쓴다.
        }
        return new KakaoMapSettings(key, DEFAULT_PORT);
    }

    private static String resolve(Function<String, String> env, Function<String, String> local,
                                  String envName, String localName) {
        String value = env.apply(envName);
        if (value != null && !value.isBlank()) {
            return value.strip();
        }
        try {
            value = local.apply(localName);
            return value == null ? "" : value.strip();
        } catch (RuntimeException e) {
            log.warn("로컬 지도 설정을 읽지 못했습니다: {}", localName);
            return "";
        }
    }

    @Override
    public String toString() {
        return "KakaoMapSettings[port=" + port + "]";
    }
}
