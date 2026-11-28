package org.example.rsis.ui.screens.detail;

import org.example.rsis.application.store.StoreDetailService.StoreDetailView;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

/**
 * 상세 화면 이벤트 → 상태 갱신/조회. 모든 공개 메서드는 EDT에서 호출하고, 조회는 DB 조회 실행기에서 한다.
 * 상세 조회와 리뷰 페이지 조회는 각자 {@link RequestGate}로 늦게 온 응답을 버린다.
 */
public final class StoreDetailController {

    /** 상세 포트. 운영에서는 {@code StoreDetailService::load}. */
    @FunctionalInterface
    public interface Loader {
        Optional<StoreDetailView> load(long storeId);
    }

    /** 리뷰 페이지 포트. 운영에서는 {@code StoreDetailService::reviews}. */
    @FunctionalInterface
    public interface ReviewLoader {
        PageResult<Review> reviews(long storeId, ReviewSort sort, int page);
    }

    private static final Logger log = LoggerFactory.getLogger(StoreDetailController.class);

    private final StateStore<StoreDetailState> store;
    private final Loader loader;
    private final ReviewLoader reviewLoader;
    private final ExecutorService dbRead;
    private final Consumer<Runnable> toEdt;
    private final RequestGate detailGate = RequestGate.forDatabase();
    private final RequestGate reviewGate = RequestGate.forDatabase();
    private long reviewRefreshStoreId;
    private boolean active;

    public StoreDetailController(StateStore<StoreDetailState> store, Loader loader, ReviewLoader reviewLoader,
                                 ExecutorService dbRead, Consumer<Runnable> toEdt) {
        this.store = store;
        this.loader = loader;
        this.reviewLoader = reviewLoader;
        this.dbRead = dbRead;
        this.toEdt = toEdt;
    }

    /** 화면에 들어올 때. 같은 음식점이어도 최신 값을 다시 읽되, 보고 있던 내용은 유지한다. */
    public void open(long storeId) {
        active = true;
        reviewGate.cancelCurrent();
        boolean revealLatestReview = reviewRefreshStoreId == storeId;
        store.update(s -> {
            var loading = s.loading(storeId);
            return revealLatestReview ? loading.revealingLatestReview() : loading;
        });
        long token = detailGate.nextToken();
        submit(detailGate, () -> {
            Optional<StoreDetailView> view = loader.load(storeId);
            toEdt.accept(() -> {
                if (detailGate.isLatest(token)) {
                    if (revealLatestReview) {
                        reviewRefreshStoreId = 0;
                    }
                    store.update(s -> view.map(result -> s.loaded(result, revealLatestReview)).orElseGet(s::notFound));
                }
            });
        }, code -> {
            if (detailGate.isLatest(token)) {
                store.update(s -> s.failed(code));
            }
        });
    }

    public void reviewCreated(long storeId) {
        if (store.current().storeId() == storeId) {
            reviewRefreshStoreId = storeId;
            open(storeId);
        }
    }

    /** 계정 화면에서 수정·삭제한 리뷰가 상세에 남아 있으면 다음 조회에서 교체한다. */
    public void ownReviewChanged(long storeId) {
        if (store.current().storeId() == storeId) {
            reviewRefreshStoreId = storeId;
            if (active) {
                open(storeId);
            }
        }
    }

    public void retryReviews() {
        var current = store.current();
        if (reviewRefreshStoreId == current.storeId()) {
            retry();
        } else {
            requestReviews(current.reviewSort(), current.reviewPage());
        }
    }

    public void retry() {
        long id = store.current().storeId();
        if (id > 0) {
            open(id);
        }
    }

    /** 화면을 떠날 때. 진행 중인 조회를 취소한다. */
    public void leave() {
        active = false;
        detailGate.cancelCurrent();
        reviewGate.cancelCurrent();
        store.update(StoreDetailState::cancelled);
    }

    public void selectTab(StoreDetailState.Tab tab) {
        if (store.current().tab() != tab) {
            store.update(s -> s.withTab(tab));
        }
    }

    public void changeReviewSort(ReviewSort sort) {
        StoreDetailState s = store.current();
        if (sort != s.reviewSort()) {
            requestReviews(sort, 1);
        }
    }

    public void goToReviewPage(int page) {
        StoreDetailState s = store.current();
        if (page >= 1 && page != s.reviewPage()) {
            requestReviews(s.reviewSort(), page);
        }
    }

    private void requestReviews(ReviewSort sort, int page) {
        var current = store.current();
        long storeId = current.storeId();
        if (storeId <= 0 || current.view().isEmpty()
                || (reviewRefreshStoreId == storeId && current.phase() == StoreDetailState.Phase.LOADING)) {
            return;
        }
        store.update(s -> s.reviewsRequested(sort));
        long token = reviewGate.nextToken();
        submit(reviewGate, () -> {
            PageResult<Review> result = reviewLoader.reviews(storeId, sort, page);
            toEdt.accept(() -> {
                if (reviewGate.isLatest(token)) {
                    store.update(s -> s.reviewsLoaded(result));
                }
            });
        }, code -> {
            if (reviewGate.isLatest(token)) {
                store.update(s -> s.reviewsFailed(code));
            }
        });
    }

    private void submit(RequestGate gate, Runnable work, Consumer<String> onFailure) {
        try {
            Future<?> future = dbRead.submit(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    log.warn("음식점 상세 조회 실패", e);
                    toEdt.accept(() -> onFailure.accept(codeOf(e)));
                }
            });
            gate.track(future);
        } catch (RejectedExecutionException e) {
            log.warn("DB 조회 대기열이 가득 차 상세 조회를 거부했습니다");
            onFailure.accept("DB_READ_QUEUE_FULL");
        }
    }

    static String codeOf(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof jakarta.persistence.QueryTimeoutException) {
                return "DB_READ_TIMEOUT";
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return "DB_READ_FAILED";
    }

}
