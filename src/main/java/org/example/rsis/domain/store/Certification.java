package org.example.rsis.domain.store;

/** 음식점 인증·등재 표시(Figma {@code Widget/CertificationBadges}). */
public enum Certification {
    EXEMPLARY("모범음식점"),
    GOOD_PRICE("착한가격업소"),
    KIDS_CARD("아동급식카드"),
    BUSAN_FOOD("부산맛집");

    private final String label;

    Certification(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
