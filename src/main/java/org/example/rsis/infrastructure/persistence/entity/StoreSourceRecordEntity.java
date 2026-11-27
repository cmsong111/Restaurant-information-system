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
 * {@code STORE_SOURCE_RECORD}: 출처별 원천 레코드. {@code UNIQUE(source_code, external_key)}로 재수집 중복을 막는다.
 * {@code store_id}는 도메인 간 논리 참조라 연관관계 없이 숫자로만 둔다.
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "STORE_SOURCE_RECORD")
public class StoreSourceRecordEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(name = "store_id")
    private Long storeId;

    @Column(name = "source_code", nullable = false, length = 50)
    private String sourceCode;

    @Column(name = "external_key", nullable = false, length = 150)
    private String externalKey;

    @Column(name = "match_status", nullable = false, length = 25)
    private String matchStatus = "LINKED";

    @Column(name = "match_confidence", precision = 5, scale = 2)
    private BigDecimal matchConfidence;

    @Column(name = "source_status", length = 30)
    private String sourceStatus;

    @Column(name = "source_updated_at")
    private Instant sourceUpdatedAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Lob
    @Column(name = "normalized_payload", nullable = false)
    private String normalizedPayload;

    public StoreSourceRecordEntity(String sourceCode, String externalKey) {
        this.sourceCode = sourceCode;
        this.externalKey = externalKey;
    }
}
