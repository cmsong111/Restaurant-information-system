package org.example.rsis.domain.sync;

import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;

import java.math.BigDecimal;
import java.util.Optional;

/** 테스트용 출처 레코드 빌더. 필요한 값만 바꿔 쓴다. */
public final class SyncRecords {

    private SyncRecords() {
    }

    public static ImportedStoreRecord record(PublicDataSource source, String key, String name) {
        return new ImportedStoreRecord(source, key, name, "부산광역시 해운대구 구남로 10", null,
                BusanDistrict.fromCode("26350"), "051-111-2222", null, null, null,
                Optional.empty(), null, FoodType.KOREAN, Optional.empty(), "hash-" + key, "{}");
    }

    public static ImportedStoreRecord with(ImportedStoreRecord r, String phone, String roadAddress, Optional<GeoPoint> coordinates) {
        return new ImportedStoreRecord(r.source(), r.externalKey(), r.name(), roadAddress, r.jibunAddress(), r.district(),
                phone, r.businessHours(), r.description(), r.representativeMenu(), coordinates, r.imageUrl(), r.category(),
                r.sourceUpdatedAt(), r.contentHash(), r.normalizedPayload());
    }

    /** 다른 출처가 같은 음식점을 다른 키·해시로 주는 경우. */
    public static ImportedStoreRecord asSource(ImportedStoreRecord r, PublicDataSource source, String key) {
        return new ImportedStoreRecord(source, key, r.name(), r.roadAddress(), r.jibunAddress(), r.district(),
                r.phone(), r.businessHours(), r.description(), r.representativeMenu(), r.coordinates(), r.imageUrl(),
                r.category(), r.sourceUpdatedAt(), "hash-" + source.name() + "-" + key, r.normalizedPayload());
    }

    public static ImportedStoreRecord withValues(ImportedStoreRecord r, String phone, String hours, String imageUrl) {
        return new ImportedStoreRecord(r.source(), r.externalKey(), r.name(), r.roadAddress(), r.jibunAddress(), r.district(),
                phone, hours, r.description(), r.representativeMenu(), r.coordinates(), imageUrl, r.category(),
                r.sourceUpdatedAt(), "hash-v-" + r.externalKey(), r.normalizedPayload());
    }

    public static Optional<GeoPoint> point(String lat, String lng) {
        return Optional.of(new GeoPoint(new BigDecimal(lat), new BigDecimal(lng)));
    }
}
