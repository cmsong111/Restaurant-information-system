package org.example.rsis.domain.store;

/** 업종 9종(Figma {@code Widget/CategorySelector}). {@code STORE.category_code}에 이름 그대로 저장한다. */
public enum FoodType {
    KOREAN("한식"),
    CHINESE("중식"),
    JAPANESE("일식"),
    WESTERN("양식"),
    FASTFOOD("패스트푸드"),
    SNACK("분식"),
    DESSERT("디저트"),
    DRINK("음료·주점"),
    ETC("기타");

    private final String label;

    FoodType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static FoodType fromCode(String code) {
        if (code == null) {
            return ETC;
        }
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            return ETC;
        }
    }
}
