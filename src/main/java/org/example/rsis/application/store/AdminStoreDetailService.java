package org.example.rsis.application.store;

import org.example.rsis.application.port.persistence.AdminStoreRepository;
import org.example.rsis.application.port.persistence.StoreDetailRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.review.ReviewStats;
import org.example.rsis.domain.store.StoreDetail;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class AdminStoreDetailService {
    public record Detail(StoreDetail store, List<MenuItem> menus, ReviewStats rating, PageResult<Review> reviews) {
        public Detail {
            menus = List.copyOf(menus);
        }
    }

    private final TransactionRunner tx;
    private final AdminStoreService admin;
    private final AdminStoreRepository writes;
    private final StoreDetailRepository reads;
    private final Clock clock;

    public AdminStoreDetailService(TransactionRunner tx, AdminStoreService admin, AdminStoreRepository writes,
                                   StoreDetailRepository reads, Clock clock) {
        this.tx = tx;
        this.admin = admin;
        this.writes = writes;
        this.reads = reads;
        this.clock = clock;
    }

    public Detail load(Optional<UserSession> session, long storeId, PageRequest page) {
        return tx.readOnly(() -> {
            admin.requireEditor(session, storeId);
            var store = reads.findDetail(storeId).orElseThrow(() -> new IllegalStateException("공개 중인 매장이 없습니다."));
            var reviews = reads.reviews(storeId, ReviewSort.LATEST, page);
            if (page.page() > reviews.totalPages()) {
                reviews = reads.reviews(storeId, ReviewSort.LATEST, new PageRequest(reviews.totalPages(), page.size()));
            }
            return new Detail(store, reads.menus(storeId), reads.reviewStats(storeId), reviews);
        });
    }

    public void saveMenu(Optional<UserSession> session, long storeId, Long menuId, MenuDraft draft) {
        mutate(session, storeId, () -> {
            if (menuId != null) {
                return writes.updateMenu(storeId, menuId, draft, clock.instant());
            }
            writes.addMenu(storeId, draft, clock.instant());
            return true;
        });
    }

    public void deleteMenu(Optional<UserSession> session, long storeId, long menuId) {
        mutate(session, storeId, () -> writes.deleteMenu(storeId, menuId));
    }

    public void deleteReview(Optional<UserSession> session, long storeId, long reviewId) {
        mutate(session, storeId, () -> writes.deleteReview(storeId, reviewId, session.orElseThrow().userId(), clock.instant()));
    }

    private void mutate(Optional<UserSession> session, long storeId, BooleanSupplier action) {
        tx.writeTx(() -> {
            admin.requireEditor(session, storeId);
            if (!writes.isVisible(storeId) || !action.getAsBoolean()) {
                throw new IllegalStateException("매장 또는 대상 항목을 찾을 수 없습니다.");
            }
            return null;
        });
    }
}
