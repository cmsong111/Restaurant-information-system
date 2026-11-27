package org.example.rsis.application.store;

import org.example.rsis.application.port.persistence.StoreDetailRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.review.ReviewStats;
import org.example.rsis.domain.store.StoreDetail;

import java.util.List;
import java.util.Optional;

/** 음식점 상세 화면 조회. DB 조회 실행기에서 호출한다(EDT 금지). */
public final class StoreDetailService {

    /** Figma 리뷰 탭 한 페이지 리뷰 수("1–3 / 28건"). */
    public static final int REVIEW_PAGE_SIZE = 3;

    /** 상세 화면을 처음 그리는 데 필요한 값을 한 트랜잭션에서 읽은 묶음. */
    public record StoreDetailView(StoreDetail store, List<MenuItem> menus, ReviewStats reviewStats,
                                  PageResult<Review> latestReviews) {
        public StoreDetailView {
            menus = List.copyOf(menus);
        }
    }

    private final TransactionRunner tx;
    private final StoreDetailRepository repository;

    public StoreDetailService(TransactionRunner tx, StoreDetailRepository repository) {
        this.tx = tx;
        this.repository = repository;
    }

    /** 음식점이 없거나 삭제됐으면 빈 값. */
    public Optional<StoreDetailView> load(long storeId) {
        return tx.readOnly(() -> repository.findDetail(storeId).map(store -> new StoreDetailView(
                store,
                repository.menus(storeId),
                repository.reviewStats(storeId),
                repository.reviews(storeId, ReviewSort.LATEST, new PageRequest(1, REVIEW_PAGE_SIZE)))));
    }

    public PageResult<Review> reviews(long storeId, ReviewSort sort, int page) {
        return tx.readOnly(() -> repository.reviews(storeId, sort, new PageRequest(page, REVIEW_PAGE_SIZE)));
    }
}
