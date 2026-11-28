package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.rsis.domain.settings.ApiCredential;

import java.time.Instant;

/**
 * {@code SYS_PROPS}: 계층형 키 설정·API 토큰 저장소(물리 FK 없음).
 * {@code isSecret}이 true인 값은 로그·예외·{@link #toString()}에 절대 포함하지 않는다.
 */
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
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

    public SysPropEntity(ApiCredential credential, String value, long updatedBy, Instant now) {
        this.propKey = credential.property();
        changeCredential(credential, value, updatedBy, now);
    }

    public static SysPropEntity appearancePreference(String key, Long owner, String mode, Instant now) {
        var property = new SysPropEntity();
        property.propKey = key;
        property.scopeType = owner == null ? "SYSTEM" : "USER";
        property.ownerUserId = owner;
        property.requiredRole = owner == null ? "SYSTEM_ADMIN" : "USER";
        property.category = "APPEARANCE";
        property.description = owner == null ? "비로그인 상태의 테마 모드" : "사용자 화면 테마 모드";
        property.changeValue(mode, owner, now);
        return property;
    }

    public void changeCredential(ApiCredential credential, String value, long updatedBy, Instant now) {
        this.scopeType = "ADMIN";
        this.ownerUserId = null;
        this.requiredRole = "SYSTEM_ADMIN";
        this.category = credential.category();
        this.valueType = "STRING";
        this.secret = true;
        this.description = credential.label();
        changeValue(value, updatedBy, now);
    }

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
