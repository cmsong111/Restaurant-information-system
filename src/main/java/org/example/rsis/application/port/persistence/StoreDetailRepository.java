package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.review.ReviewStats;
import org.example.rsis.domain.store.StoreDetail;

import java.util.List;
import java.util.Optional;

/** 음식점 상세·메뉴·리뷰 조회 포트. {@link TransactionRunner#readOnly} 안에서 호출한다. */
public interface StoreDetailRepository {

    /** 삭제하지 않은 음식점이면 상세, 없거나 삭제했으면 빈 값. */
    Optional<StoreDetail> findDetail(long storeId);

    /** 표시 순서(display_order, id) 순 메뉴. */
    List<MenuItem> menus(long storeId);

    /** 숨기지 않은 리뷰의 건수·별점 분포. */
    ReviewStats reviewStats(long storeId);

    /** 숨기지 않은 리뷰 한 페이지. 작성자가 없거나 탈퇴했으면 이름을 비운다. */
    PageResult<Review> reviews(long storeId, ReviewSort sort, PageRequest page);
}
