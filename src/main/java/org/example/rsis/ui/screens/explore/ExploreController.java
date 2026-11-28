package org.example.rsis.ui.screens.explore;

import jakarta.persistence.QueryTimeoutException;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;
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
 * 탐색 화면 동작. 모든 공개 메서드는 EDT에서 호출한다.
 *
 * <p>조회는 DB 조회 실행기에서 하고, 결과는 {@code toEdt}로 EDT에 넘긴 뒤 {@link RequestGate}로 최신 요청만 반영한다.
 * 이전 요청은 인터럽트 없이 취소한다(H2 보호). 같은 조건·페이지로는 다시 조회하지 않는다.
 */
public final class ExploreController {

    /** 검색 포트. 운영에서는 {@code StoreSearchService::search}. */
    @FunctionalInterface
    public interface Searcher {
        PageResult<StoreSummary> search(StoreSearchCriteria criteria, PageRequest page);
    }

    private static final Logger log = LoggerFactory.getLogger(ExploreController.class);

    private final StateStore<ExploreState> store;
    private final Searcher searcher;
    private final ExecutorService dbRead;
    private final Consumer<Runnable> toEdt;
    private final RequestGate gate = RequestGate.forDatabase();
    private final int pageSize;
    private long requestCounter;
    private boolean resumeRefresh;
    private boolean active;

    public ExploreController(StateStore<ExploreState> store, Searcher searcher, ExecutorService dbRead,
                             Consumer<Runnable> toEdt, int pageSize) {
        this.store = store;
        this.searcher = searcher;
        this.dbRead = dbRead;
        this.toEdt = toEdt;
        this.pageSize = pageSize;
    }

    /** 첫 조회를 시작하거나 화면 이탈로 중단된 갱신을 다시 시작한다. */
    public void enter() {
        active = true;
        ExploreState s = store.current();
        if (resumeRefresh || s.phase() == ExploreState.Phase.NOT_LOADED) {
            resumeRefresh = false;
            request(s.criteria(), s.page(), true);
        }
    }

    /** 화면을 떠날 때. 진행 중인 조회를 취소하고, 결과가 있으면 그대로 둔다. */
    public void leave() {
        active = false;
        gate.cancelCurrent();
        if (store.current().isBusy()) {
            resumeRefresh = store.current().phase() == ExploreState.Phase.REFRESHING;
            store.update(ExploreState::cancelled);
        }
    }

    public void changeQuery(String query) {
        apply(store.current().criteria().withQuery(query));
    }

    public void changeDistrict(Optional<BusanDistrict> district) {
        apply(store.current().criteria().withDistrict(district));
    }

    public void changeCategory(Optional<FoodType> category) {
        apply(store.current().criteria().withCategory(category));
    }

    public void toggleCertification(Certification certification) {
        apply(store.current().criteria().toggle(certification));
    }

    public void setOpenOnly(boolean openOnly) {
        apply(store.current().criteria().withOpenOnly(openOnly));
    }

    public void changeSort(StoreSearchCriteria.Sort sort) {
        apply(store.current().criteria().withSort(sort));
    }

    public void resetFilters() {
        apply(store.current().criteria().cleared());
    }

    public void goToPage(int page) {
        ExploreState s = store.current();
        if (page != s.page() && page >= 1) {
            request(s.criteria(), page, false);
        }
    }

    public void retry() {
        ExploreState s = store.current();
        request(s.criteria(), s.page(), true);
    }

    public void catalogChanged() {
        if (active) {
            retry();
        } else {
            resumeRefresh = true;
        }
    }

    public void select(StoreSummary store) {
        this.store.update(s -> s.withSelected(store));
    }

    private void apply(StoreSearchCriteria next) {
        if (!next.equals(store.current().criteria())) {
            request(next, 1, false);
        }
    }

    private void request(StoreSearchCriteria criteria, int page, boolean force) {
        ExploreState current = store.current();
        if (!force && criteria.equals(current.criteria()) && page == current.page() && current.phase() == ExploreState.Phase.READY) {
            return;
        }
        long token = gate.nextToken();
        long requestNo = ++requestCounter;
        store.update(s -> s.requesting(criteria, page, requestNo));
        try {
            Future<?> future = dbRead.submit(() -> {
                try {
                    PageResult<StoreSummary> result = searcher.search(criteria, new PageRequest(page, pageSize));
                    toEdt.accept(() -> deliver(token, result));
                } catch (RuntimeException e) {
                    log.warn("음식점 검색 실패 (요청 #{})", requestNo, e);
                    toEdt.accept(() -> fail(token, codeOf(e)));
                }
            });
            gate.track(future);
        } catch (RejectedExecutionException e) {
            log.warn("DB 조회 대기열이 가득 차 검색을 거부했습니다 (요청 #{})", requestNo);
            fail(token, "DB_READ_QUEUE_FULL");
        }
    }

    private void deliver(long token, PageResult<StoreSummary> result) {
        if (!gate.isLatest(token)) {
            return; // 늦게 도착한 이전 요청의 결과
        }
        if (result.items().isEmpty() && result.totalCount() > 0 && result.request().page() > 1) {
            // 필터가 바뀌어 현재 페이지가 범위를 벗어났다. 마지막 페이지로 다시 조회한다.
            request(store.current().criteria(), result.totalPages(), true);
            return;
        }
        store.update(s -> s.loaded(result));
    }

    private void fail(long token, String code) {
        if (gate.isLatest(token)) {
            store.update(s -> s.failed(code));
        }
    }

    static String codeOf(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof QueryTimeoutException) {
                return "DB_READ_TIMEOUT";
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return "DB_READ_FAILED";
    }
}
