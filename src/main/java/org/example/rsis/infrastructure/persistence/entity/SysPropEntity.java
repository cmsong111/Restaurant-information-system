package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * {@code SYS_PROPS}: 계층형 키 설정·API 토큰 저장소(물리 FK 없음).
 * {@code isSecret}이 true인 값은 로그·예외·{@link #toString()}에 절대 포함하지 않는다.
 */
@Entity
@Table(name = "SYS_PROPS")
public class SysPropEntity {

    @Id
    @Column(name = "prop_key", length = 200)
    private String propKey;

    @Column(name = "scope_type", nullable = false, length = 20)
    private String scopeType;

    @Column(name = "owner_user_id")
    private Long ownerUserId;

    @Column(name = "required_role", nullable = false, length = 20)
    private String requiredRole = "USER";

    @Column(name = "category", nullable = false, length = 50)
    private String category;

    @Lob
    @Column(name = "prop_value")
    private String propValue;

    @Column(name = "value_type", nullable = false, length = 20)
    private String valueType = "STRING";

    @Column(name = "is_secret", nullable = false)
    private boolean secret;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "updated_by")
    private Long updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SysPropEntity() {
    }

    public String getPropKey() { return propKey; }
    public String getScopeType() { return scopeType; }
    public Long getOwnerUserId() { return ownerUserId; }
    public String getRequiredRole() { return requiredRole; }
    public String getCategory() { return category; }
    public String getPropValue() { return propValue; }
    public String getValueType() { return valueType; }
    public boolean isSecret() { return secret; }
    public String getDescription() { return description; }
    public Long getUpdatedBy() { return updatedBy; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void changeValue(String newValue, Long changedBy, Instant now) {
        this.propValue = newValue;
        this.updatedBy = changedBy;
        this.updatedAt = now;
    }

    @Override
    public String toString() {
        return "SysPropEntity[" + propKey + ", secret=" + secret + "]";
    }
}
