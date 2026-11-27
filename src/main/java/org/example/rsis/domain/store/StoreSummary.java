package org.example.rsis.domain.store;

import org.example.rsis.domain.common.GeoPoint;

import java.util.Optional;
import java.util.Set;

/** 목록 한 행에 필요한 값만 담은 음식점 요약. 렌더러는 이 값으로만 그린다. */
public record StoreSummary(
        long id,
        String name,
        Optional<BusanDistrict> district,
        FoodType category,
        String roadAddress,
        Set<Certification> certifications,
        Optional<GeoPoint> coordinates,
        Optional<String> imageUrl) {

    public StoreSummary {
        certifications = Set.copyOf(certifications);
    }

    /** Figma 행의 보조 줄: "해운대구 · 달맞이길 18". 주소 앞의 구·군 이름은 한 번만 쓴다. */
    public String addressLine() {
        String address = roadAddress == null ? "" : roadAddress.strip();
        if (district.isEmpty()) {
            return address;
        }
        String label = district.get().label();
        String rest = address.startsWith(label) ? address.substring(label.length()).strip() : address;
        return rest.isEmpty() ? label : label + " · " + rest;
    }
}
