package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;

/**
 * {@code STORE_OVERRIDE}: 관리자가 수정한 음식점 필드. 재동기화는 여기 있는 필드를 덮어쓰지 않는다.
 * {@code STORE}로의 물리 FK는 마이그레이션에 있고, Entity에서는 복합 키의 숫자 컬럼으로만 둔다.
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "STORE_OVERRIDE")
public class StoreOverrideEntity {

    @Embeddable
    public record Key(
            @Column(name = "store_id", nullable = false) Long storeId,
            @Column(name = "field_name", nullable = false, length = 60) String fieldName) implements Serializable {
    }

    @EmbeddedId
    @Setter(AccessLevel.NONE)
    private Key key;

    @Lob
    @Column(name = "field_value")
    private String fieldValue;

    @Column(name = "updated_by", nullable = false)
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public StoreOverrideEntity(long storeId, String fieldName) {
        this.key = new Key(storeId, fieldName);
    }
}
