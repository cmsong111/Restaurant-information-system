package org.example.rsis.domain.store;

import org.example.rsis.domain.common.GeoPoint;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 상세 화면에 보여 줄 음식점 대표값. {@code STORE} 값에는 관리자 수정이 이미 반영되어 있고,
 * {@code overridden}은 그중 관리자가 고정해 재동기화가 덮어쓰지 않는 필드다.
 */
public record StoreDetail(
        long id,
        String name,
        Optional<BusanDistrict> district,
        FoodType category,
        Optional<String> roadAddress,
        Optional<String> jibunAddress,
        Optional<String> phone,
        Optional<String> businessHours,
        Optional<String> description,
        Optional<String> representativeMenu,
        Optional<GeoPoint> coordinates,
        Optional<String> imageUrl,
        BusinessStatus status,
        Set<Certification> certifications,
        Set<OverrideField> overridden,
        List<SourceLink> sources,
        Instant updatedAt) {

    public StoreDetail {
        certifications = Set.copyOf(certifications);
        overridden = Set.copyOf(overridden);
        sources = List.copyOf(sources);
    }

    /** 도로명 주소가 없으면 지번 주소. 둘 다 없으면 빈 문자열. */
    public String address() {
        return roadAddress.or(() -> jibunAddress).orElse("");
    }

    public boolean isOverridden(OverrideField field) {
        return overridden.contains(field);
    }
}
