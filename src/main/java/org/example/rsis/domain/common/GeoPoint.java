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

    /** 둘 중 하나라도 없거나 0이면(출처의 결측 표기) 빈 값. */
    public static Optional<GeoPoint> ofNullable(BigDecimal latitude, BigDecimal longitude) {
        if (latitude == null || longitude == null
                || latitude.signum() == 0 || longitude.signum() == 0) {
            return Optional.empty();
        }
        return Optional.of(new GeoPoint(latitude, longitude));
    }
}
