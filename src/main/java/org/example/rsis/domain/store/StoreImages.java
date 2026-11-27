package org.example.rsis.domain.store;

/**
 * 가게 로고·사진을 주는 공공 API가 없어, 출처에 이미지가 없는 음식점에는 처음 들어올 때 무작위(고정 seed) 이미지를 넣는다.
 * 같은 음식점은 항상 같은 이미지가 나오고, 관리자가 {@code STORE_OVERRIDE}로 바꿀 수 있다.
 *
 * @see <a href="https://namju.kim/posts/image-dummy-api/">무료 더미 이미지 API 모음</a>
 */
public final class StoreImages {

    static final String PLACEHOLDER_PREFIX = "https://picsum.photos/seed/rsis-store-";
    static final int WIDTH = 640;
    static final int HEIGHT = 480;

    private StoreImages() {
    }

    /** Lorem Picsum 고정 seed 이미지 URL. */
    public static String placeholderFor(long storeId) {
        return PLACEHOLDER_PREFIX + storeId + "/" + WIDTH + "/" + HEIGHT;
    }

    /** 메뉴 대체 이미지(Lorem Picsum 고정 seed). 샘플·관리자 등록 메뉴에 사진이 없을 때 저장한다. */
    public static String menuPlaceholderFor(long menuId) {
        return "https://picsum.photos/seed/rsis-menu-" + menuId + "/320/240";
    }

    /** 출처 사진이 아니라 넣어 둔 무작위 이미지인지(화면에 "대체 이미지"로 표시할 때 쓴다). */
    public static boolean isPlaceholder(String imageUrl) {
        return imageUrl != null && imageUrl.startsWith(PLACEHOLDER_PREFIX);
    }
}
