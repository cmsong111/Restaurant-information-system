package org.example.rsis.ui.navigation;

/**
 * 메인 창의 {@code CardLayout}으로 이동할 수 있는 화면. 값이 같으면 같은 화면으로 본다.
 * 대화상자(리뷰 작성, 삭제 확인 등)는 라우트가 아니라 소유자가 지정된 {@code JDialog}로 띄운다.
 */
public sealed interface ScreenRoute permits
        ScreenRoute.Explore,
        ScreenRoute.StoreDetail,
        ScreenRoute.Recommend,
        ScreenRoute.Login,
        ScreenRoute.SignUp,
        ScreenRoute.Account,
        ScreenRoute.AdminStores,
        ScreenRoute.AdminStoreDetail,
        ScreenRoute.AdminUsers,
        ScreenRoute.DataSync,
        ScreenRoute.Settings,
        ScreenRoute.Licenses {

    /** 01 음식점 탐색 (03 검색 결과 없음은 이 화면의 인라인 상태). */
    record Explore() implements ScreenRoute { }

    /** 04 음식점 상세. */
    record StoreDetail(long storeId, Origin origin) implements ScreenRoute {
        public enum Origin { EXPLORE, RECOMMEND, BOOKMARKS }

        public StoreDetail(long storeId, boolean fromRecommend) {
            this(storeId, fromRecommend ? Origin.RECOMMEND : Origin.EXPLORE);
        }

        public boolean fromRecommend() {
            return origin != Origin.EXPLORE;
        }
    }

    /** 05 오늘의 추천 · 즐겨찾기. */
    record Recommend() implements ScreenRoute { }

    /** 06 로그인. */
    record Login() implements ScreenRoute { }

    /** 07 회원가입. */
    record SignUp() implements ScreenRoute { }

    /** 08 계정 관리 · 내 리뷰. */
    record Account() implements ScreenRoute { }

    /** 09 관리자 · 내 매장 관리. */
    record AdminStores(Long selectedStoreId) implements ScreenRoute { }

    /** 12 관리자 매장 상세. */
    record AdminStoreDetail(long storeId) implements ScreenRoute { }

    /** 17 회원 · 권한 · 매장 소유권 관리. */
    record AdminUsers() implements ScreenRoute { }

    /** 02 데이터 동기화 (10 출처 병합 검토 포함). */
    record DataSync(boolean openMergeReview) implements ScreenRoute { }

    /** 11 설정 · SYS_PROPS · 테마 · 로컬 DB. */
    record Settings() implements ScreenRoute { }

    /** 13 앱 정보 · 오픈소스 라이선스. */
    record Licenses() implements ScreenRoute { }
}
