package org.example.rsis.domain.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

/** WGS84 위·경도 쌍. DB에는 둘 다 있을 때만 저장한다(소수점 7자리). */
public record GeoPoint(BigDecimal latitude, BigDecimal longitude) {

    public GeoPoint {
        latitude = latitude.setScale(7, RoundingMode.HALF_UP);
        longitude = longitude.setScale(7, RoundingMode.HALF_UP);
        if (latitude.abs().compareTo(BigDecimal.valueOf(90)) > 0 || longitude.abs().compareTo(BigDecimal.valueOf(180)) > 0) {
            throw new IllegalArgumentException("좌표 범위를 벗어났습니다: " + latitude + ", " + longitude);
        }
    }

    private static final BigDecimal BUSAN_MIN_LAT = new BigDecimal("34.8");
    private static final BigDecimal BUSAN_MAX_LAT = new BigDecimal("35.5");
    private static final BigDecimal BUSAN_MIN_LNG = new BigDecimal("128.7");
    private static final BigDecimal BUSAN_MAX_LNG = new BigDecimal("129.4");

    /** 부산광역시를 넉넉히 감싼 범위(위도 34.8~35.5, 경도 128.7~129.4) 안인가. */
    public boolean inBusan() {
        return latitude.compareTo(BUSAN_MIN_LAT) >= 0 && latitude.compareTo(BUSAN_MAX_LAT) <= 0
                && longitude.compareTo(BUSAN_MIN_LNG) >= 0 && longitude.compareTo(BUSAN_MAX_LNG) <= 0;
    }

    /** 부산 범위 안의 좌표만. 위·경도가 뒤바뀌거나 같은 값이 두 번 들어온 출처 오류를 걸러 낸다. */
    public static Optional<GeoPoint> inBusan(BigDecimal latitude, BigDecimal longitude) {
        try {
            return ofNullable(latitude, longitude).filter(GeoPoint::inBusan);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** 둘 중 하나라도 없거나 0이면(출처의 결측 표기) 빈 값. */
    public static Optional<GeoPoint> ofNullable(BigDecimal latitude, BigDecimal longitude) {
        if (latitude == null || longitude == null
                || latitude.signum() == 0 || longitude.signum() == 0) {
            return Optional.empty();
        }
        return Optional.of(new GeoPoint(latitude, longitude));
    }
}
