package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * {@code STORE}: 검색·목록·상세의 기준이 되는 음식점 대표값. 스키마 원본은 {@code db/migration/V1__create_schema.sql}.
 * 이 클래스는 {@code infrastructure} 밖으로 노출하지 않고 저장소 어댑터에서 도메인 모델로 변환한다.
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "STORE")
public class StoreEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    @Setter(AccessLevel.NONE) // DB가 발급하는 ID는 변경하지 않는다.
    private Long id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "normalized_name", nullable = false, length = 150)
    private String normalizedName;

    @Column(name = "road_address", length = 255)
    private String roadAddress;

    @Column(name = "jibun_address", length = 255)
    private String jibunAddress;

    @Column(name = "district_code", length = 30)
    private String districtCode;

    @Column(name = "category_code", nullable = false, length = 30)
    private String categoryCode = "ETC";

    @Column(name = "business_status", nullable = false, length = 20)
    private String businessStatus = "UNKNOWN";

    @Column(name = "phone", length = 40)
    private String phone;

    @Column(name = "business_hours", length = 150)
    private String businessHours;

    @Lob
    @Column(name = "description")
    private String description;

    @Column(name = "representative_menu", length = 200)
    private String representativeMenu;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "is_exemplary", nullable = false)
    private boolean exemplary;

    @Column(name = "is_good_price", nullable = false)
    private boolean goodPrice;

    @Column(name = "is_kids_card", nullable = false)
    private boolean kidsCard;

    @Column(name = "is_busan_food", nullable = false)
    private boolean busanFood;

    @Column(name = "origin_type", nullable = false, length = 20)
    private String originType = "PUBLIC_DATA";

    /** 삭제(소프트 삭제) 시각. null이면 정상. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** 삭제한 관리자 ID(논리 ID). */
    @Column(name = "deleted_by")
    private Long deletedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public StoreEntity(String name, String normalizedName, Instant now) {
        this.name = name;
        this.normalizedName = normalizedName;
        this.createdAt = now;
        this.updatedAt = now;
    }
}
