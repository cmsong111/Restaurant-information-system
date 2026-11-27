package org.example.rsis.domain.menu;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Optional;

/** 음식점 메뉴 한 줄. */
public record MenuItem(long id, String name, long priceKrw, Optional<String> description, Optional<String> imageUrl,
                       boolean signature) {

    /** "9,500원". */
    public String priceLabel() {
        return NumberFormat.getIntegerInstance(Locale.KOREA).format(priceKrw) + "원";
    }
}
