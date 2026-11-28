package org.example.rsis.domain.sync;

import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.OverrideField;

import java.util.Optional;

/**
 * 출처가 채울 수 있는 음식점 대표값({@code STORE}) 단위. 같은 필드를 여러 출처가 주면 {@link SourcePriority}로 고른다.
 * 주소(도로명·지번·구군)처럼 함께 바뀌어야 하는 값은 한 필드로 묶는다.
 */
public enum StoreField {
    NAME(null),
    CATEGORY(null),
    ADDRESS(null),
    COORDINATES(null),
    PHONE(OverrideField.PHONE),
    BUSINESS_HOURS(OverrideField.BUSINESS_HOURS),
    DESCRIPTION(OverrideField.DESCRIPTION),
    REPRESENTATIVE_MENU(OverrideField.REPRESENTATIVE_MENU),
    IMAGE_URL(OverrideField.IMAGE_URL);

    private final OverrideField override;

    StoreField(OverrideField override) {
        this.override = override;
    }

    /** 관리자가 수정할 수 있는 필드면 대응하는 {@link OverrideField}. */
    public Optional<OverrideField> override() {
        return Optional.ofNullable(override);
    }

    /** 출처 레코드가 이 필드에 쓸 값을 가지고 있는가. 빈 값으로 기존 값을 지우지 않기 위해 쓴다. */
    public boolean presentIn(ImportedStoreRecord r) {
        return switch (this) {
            case NAME -> hasText(r.name());
            case CATEGORY -> r.category() != FoodType.ETC;
            case ADDRESS -> hasText(r.roadAddress()) || hasText(r.jibunAddress());
            case COORDINATES -> r.coordinates().isPresent();
            case PHONE -> hasText(r.phone());
            case BUSINESS_HOURS -> hasText(r.businessHours());
            case DESCRIPTION -> hasText(r.description());
            case REPRESENTATIVE_MENU -> hasText(r.representativeMenu());
            case IMAGE_URL -> hasText(r.imageUrl());
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
