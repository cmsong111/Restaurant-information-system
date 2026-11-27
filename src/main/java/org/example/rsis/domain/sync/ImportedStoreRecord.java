package org.example.rsis.domain.sync;

import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 출처 응답 한 건을 출처와 무관한 형태로 정규화한 레코드. API별 JSON 경로는 파서 안에만 둔다.
 *
 * @param externalKey       출처 안에서 레코드를 식별하는 키(부산맛집은 {@code UC_SEQ})
 * @param contentHash       원본 항목의 정규화 JSON SHA-256. 같은 입력이면 같은 값이라 변경 감지에 쓴다.
 * @param normalizedPayload 원본 항목의 정규화 JSON(키 정렬). {@code STORE_SOURCE_RECORD.normalized_payload}에 저장
 * @param sourceUpdatedAt   출처가 밝힌 기준일. 없으면 빈 값
 */
public record ImportedStoreRecord(
        PublicDataSource source,
        String externalKey,
        String name,
        String roadAddress,
        String jibunAddress,
        Optional<BusanDistrict> district,
        String phone,
        String businessHours,
        String description,
        String representativeMenu,
        Optional<GeoPoint> coordinates,
        String imageUrl,
        FoodType category,
        Optional<Instant> sourceUpdatedAt,
        String contentHash,
        String normalizedPayload) {

    public ImportedStoreRecord {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(externalKey, "externalKey");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(district, "district");
        Objects.requireNonNull(coordinates, "coordinates");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(sourceUpdatedAt, "sourceUpdatedAt");
        Objects.requireNonNull(contentHash, "contentHash");
        Objects.requireNonNull(normalizedPayload, "normalizedPayload");
    }
}
