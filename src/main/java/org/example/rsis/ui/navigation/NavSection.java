package org.example.rsis.ui.navigation;

import java.util.Optional;

/**
 * 사이드바의 최상위 메뉴(Figma {@code Widget/AppShellSidebar}). 하위 화면(상세 등)은 부모 메뉴를 선택 상태로 보인다.
 * 권한별 노출은 세션 상태가 생기는 Phase 3~4에서 연결한다.
 */
public enum NavSection {
    EXPLORE("음식점 탐색", new ScreenRoute.Explore()),
    RECOMMEND("오늘의 추천 · 즐겨찾기", new ScreenRoute.Recommend()),
    ADMIN_STORES("내 매장 관리", new ScreenRoute.AdminStores(null)),
    DATA_SYNC("데이터 동기화", new ScreenRoute.DataSync(false)),
    ACCOUNT("내 계정 · 내 리뷰", new ScreenRoute.Account()),
    SETTINGS("시스템 설정", new ScreenRoute.Settings());

    private final String label;
    private final ScreenRoute root;

    NavSection(String label, ScreenRoute root) {
        this.label = label;
        this.root = root;
    }

    public String label() {
        return label;
    }

    public ScreenRoute root() {
        return root;
    }

    /** 라우트가 속한 메뉴. 로그인·회원가입처럼 메뉴에 없는 화면은 빈 값. */
    public static Optional<NavSection> of(ScreenRoute route) {
        // Java 17에는 sealed 타입 switch 패턴이 없으므로 instanceof로 분기한다(Java 21 전환 시 switch로 바꾼다).
        if (route instanceof ScreenRoute.StoreDetail detail) {
            return Optional.of(detail.fromRecommend() ? RECOMMEND : EXPLORE);
        }
        if (route instanceof ScreenRoute.Explore) {
            return Optional.of(EXPLORE);
        }
        if (route instanceof ScreenRoute.Recommend) {
            return Optional.of(RECOMMEND);
        }
        if (route instanceof ScreenRoute.AdminStores || route instanceof ScreenRoute.AdminStoreDetail) {
            return Optional.of(ADMIN_STORES);
        }
        if (route instanceof ScreenRoute.DataSync) {
            return Optional.of(DATA_SYNC);
        }
        if (route instanceof ScreenRoute.Account) {
            return Optional.of(ACCOUNT);
        }
        if (route instanceof ScreenRoute.Settings || route instanceof ScreenRoute.Licenses) {
            return Optional.of(SETTINGS);
        }
        return Optional.empty();
    }
}
