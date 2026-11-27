package org.example.rsis.domain.store;

import java.util.Optional;

/**
 * 부산광역시 16개 구·군. {@code STORE.district_code}에는 행정표준코드 시군구 코드(5자리)를 저장한다.
 * 출처마다 "해운대구", "부산광역시 해운대구" 등 표기가 달라 이름으로 찾는다.
 */
public enum BusanDistrict {
    JUNG("26110", "중구"),
    SEO("26140", "서구"),
    DONG("26170", "동구"),
    YEONGDO("26200", "영도구"),
    BUSANJIN("26230", "부산진구"),
    DONGNAE("26260", "동래구"),
    NAM("26290", "남구"),
    BUK("26320", "북구"),
    HAEUNDAE("26350", "해운대구"),
    SAHA("26380", "사하구"),
    GEUMJEONG("26410", "금정구"),
    GANGSEO("26440", "강서구"),
    YEONJE("26470", "연제구"),
    SUYEONG("26500", "수영구"),
    SASANG("26530", "사상구"),
    GIJANG("26710", "기장군");

    private final String code;
    private final String label;

    BusanDistrict(String code, String label) {
        this.code = code;
        this.label = label;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public static Optional<BusanDistrict> fromCode(String code) {
        for (BusanDistrict d : values()) {
            if (d.code.equals(code)) {
                return Optional.of(d);
            }
        }
        return Optional.empty();
    }

    /**
     * 구·군 이름이나 그 이름으로 시작하는 주소에서 찾는다. "부산진구"가 "진구"·"부산" 등과 헷갈리지 않도록
     * 공백으로 나눈 낱말 단위로 정확히 맞춰 본다.
     */
    public static Optional<BusanDistrict> fromText(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        for (String token : text.trim().split("\\s+")) {
            for (BusanDistrict d : values()) {
                if (d.label.equals(token)) {
                    return Optional.of(d);
                }
            }
        }
        return Optional.empty();
    }
}
