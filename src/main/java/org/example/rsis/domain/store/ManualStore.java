package org.example.rsis.domain.store;

import org.example.rsis.domain.common.GeoPoint;

import java.util.Optional;

public record ManualStore(String name, BusanDistrict district, FoodType category, String address,
                          String phone, String hours, String representativeMenu, Optional<GeoPoint> coordinates) {
    public ManualStore {
        name = required(name, 150, "음식점 이름");
        address = required(address, 255, "도로명 주소");
        if (district == null || category == null) {
            throw new IllegalArgumentException("구·군과 업종을 선택해 주세요.");
        }
        phone = limited(phone, 40, "전화번호");
        hours = limited(hours, 150, "영업시간");
        representativeMenu = limited(representativeMenu, 200, "대표 메뉴");
        if (coordinates.filter(point -> !point.inBusan()).isPresent()) {
            throw new IllegalArgumentException("부산 지역의 위도와 경도를 입력해 주세요.");
        }
    }

    private static String required(String value, int max, String label) {
        String cleaned = limited(value, max, label);
        if (cleaned == null) {
            throw new IllegalArgumentException(label + " 항목을 입력해 주세요.");
        }
        return cleaned;
    }

    private static String limited(String value, int max, String label) {
        String cleaned = StoreText.blankToNull(value);
        if (cleaned != null && cleaned.length() > max) {
            throw new IllegalArgumentException(label + " 항목은 " + max + "자 이내로 입력해 주세요.");
        }
        return cleaned;
    }
}
