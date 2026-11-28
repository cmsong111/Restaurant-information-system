package org.example.rsis.domain.menu;

import org.example.rsis.domain.store.StoreText;

public record MenuDraft(String name, long priceKrw, String description, String imageUrl, boolean signature) {
    public MenuDraft {
        name = StoreText.blankToNull(name);
        description = StoreText.blankToNull(description);
        imageUrl = StoreText.blankToNull(imageUrl);
        if (name == null || name.length() > 120) {
            throw new IllegalArgumentException("메뉴 이름을 1~120자로 입력해 주세요.");
        }
        if (priceKrw < 0) {
            throw new IllegalArgumentException("가격은 0원 이상의 정수로 입력해 주세요.");
        }
        if (description != null && description.length() > 300) {
            throw new IllegalArgumentException("메뉴 설명을 300자 이내로 입력해 주세요.");
        }
        if (imageUrl != null && imageUrl.length() > 500) {
            throw new IllegalArgumentException("이미지 URL을 500자 이내로 입력해 주세요.");
        }
    }
}
