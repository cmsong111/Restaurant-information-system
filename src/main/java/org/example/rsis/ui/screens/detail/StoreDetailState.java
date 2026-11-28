package org.example.rsis.ui.screens.detail;

import org.example.rsis.application.store.StoreDetailService.StoreDetailView;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;

import java.util.Optional;

/**
 * 음식점 상세 화면 상태(불변). Swing 컴포넌트·Entity·토큰을 담지 않는다.
 *
 * @param storeId       보고 있는 음식점(아직 없으면 0)
 * @param view          불러온 상세. 다른 음식점으로 바뀌면 비우고, 같은 음식점을 다시 불러올 때는 유지한다
 * @param reviews       리뷰 탭의 현재 페이지(정렬 포함). 처음에는 상세와 함께 온 최신순 첫 페이지
 * @param reviewsBusy   리뷰 페이지·정렬을 바꾸는 중(기존 목록은 유지)
 * @param errorCode     마지막 조회 오류 코드(상세 또는 리뷰). 화면에는 코드 대신 안내 문구를 보여 준다
 */
public record StoreDetailState(
        long storeId,
        Phase phase,
        Optional<StoreDetailView> view,
        Tab tab,
        ReviewSort reviewSort,
        Optional<PageResult<Review>> reviews,
        boolean reviewsBusy,
        Optional<String> errorCode) {

    public enum Phase { IDLE, LOADING, READY, NOT_FOUND, ERROR }

    /** Figma 탭 순서: 정보 · 카카오 지도 / 메뉴 / 리뷰. */
    public enum Tab { INFO, MENU, REVIEW }

    public static final StoreDetailState INITIAL = new StoreDetailState(0, Phase.IDLE, Optional.empty(), Tab.MENU,
            ReviewSort.LATEST, Optional.empty(), false, Optional.empty());

    /** 음식점을 연다. 다른 음식점이면 이전 내용·탭·정렬을 비운다(Figma 04: 상세는 메뉴 탭으로 시작). */
    StoreDetailState loading(long id) {
        if (id == storeId && view.isPresent()) {
            return new StoreDetailState(id, Phase.LOADING, view, tab, reviewSort, reviews, false, Optional.empty());
        }
        return new StoreDetailState(id, Phase.LOADING, Optional.empty(), Tab.MENU, ReviewSort.LATEST, Optional.empty(),
                false, Optional.empty());
    }

    StoreDetailState revealingLatestReview() {
        return new StoreDetailState(storeId, phase, view, Tab.REVIEW, reviewSort, reviews, true, Optional.empty());
    }

    StoreDetailState loaded(StoreDetailView loaded, boolean revealLatestReview) {
        // 같은 음식점을 다시 불러온 경우(view가 남아 있음)에는 보고 있던 리뷰 정렬·페이지를 유지한다.
        boolean keepReviews = !revealLatestReview && view.isPresent() && reviews.isPresent();
        return new StoreDetailState(storeId, Phase.READY, Optional.of(loaded), tab,
                keepReviews ? reviewSort : ReviewSort.LATEST,
                keepReviews ? reviews : Optional.of(loaded.latestReviews()), false, Optional.empty());
    }

    StoreDetailState notFound() {
        return new StoreDetailState(storeId, Phase.NOT_FOUND, Optional.empty(), tab, reviewSort, Optional.empty(), false,
                Optional.empty());
    }

    StoreDetailState failed(String code) {
        return new StoreDetailState(storeId, view.isPresent() ? Phase.READY : Phase.ERROR, view, tab, reviewSort, reviews,
                false, Optional.of(code));
    }

    StoreDetailState withTab(Tab next) {
        return new StoreDetailState(storeId, phase, view, next, reviewSort, reviews, reviewsBusy, errorCode);
    }

    StoreDetailState reviewsRequested(ReviewSort sort) {
        return new StoreDetailState(storeId, phase, view, tab, sort, reviews, true, Optional.empty());
    }

    StoreDetailState reviewsLoaded(PageResult<Review> page) {
        return new StoreDetailState(storeId, phase, view, tab, reviewSort, Optional.of(page), false, Optional.empty());
    }

    StoreDetailState reviewsFailed(String code) {
        return new StoreDetailState(storeId, phase, view, tab, reviewSort, reviews, false, Optional.of(code));
    }

    /** 화면을 떠나며 진행 중인 조회를 취소했을 때. 내용이 있으면 그대로 READY로 둔다. */
    StoreDetailState cancelled() {
        Phase next = phase == Phase.LOADING ? (view.isPresent() ? Phase.READY : Phase.IDLE) : phase;
        return new StoreDetailState(storeId, next, view, tab, reviewSort, reviews, false, errorCode);
    }

    public int reviewPage() {
        return reviews.map(r -> r.request().page()).orElse(1);
    }
}
