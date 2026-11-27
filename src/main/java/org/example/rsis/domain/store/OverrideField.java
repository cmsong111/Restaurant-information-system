package org.example.rsis.domain.store;

import java.util.Optional;

/**
 * 관리자가 수정할 수 있는 음식점 필드(허용 목록). 수정값은 {@code STORE_OVERRIDE}에 기록하고,
 * 공공데이터 재동기화는 여기 있는 필드를 덮어쓰지 않는다. {@code STORE_OVERRIDE.field_name}에는 컬럼명을 저장한다.
 */
public enum OverrideField {
    BUSINESS_HOURS("business_hours"),
    PHONE("phone"),
    DESCRIPTION("description"),
    IMAGE_URL("image_url"),
    REPRESENTATIVE_MENU("representative_menu");

    private final String column;

    OverrideField(String column) {
        this.column = column;
    }

    public String column() {
        return column;
    }

    public static Optional<OverrideField> fromColumn(String column) {
        for (OverrideField f : values()) {
            if (f.column.equals(column)) {
                return Optional.of(f);
            }
        }
        return Optional.empty();
    }
}
