package org.example.rsis.ui.screens.explore;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.state.EdtStateStore;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExploreControllerTest {

    /** 제출된 작업을 테스트가 원하는 순서로 실행하는 실행기. */
    static final class ManualExecutor extends AbstractExecutorService {
        final Deque<Runnable> queue = new ArrayDeque<>();

        void runNext() { queue.pollFirst().run(); }
        void runLast() { queue.pollLast().run(); }
        void runAll() { while (!queue.isEmpty()) runNext(); }

        @Override public void execute(Runnable command) { queue.addLast(command); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    }

    /** 조건별 고정 데이터를 돌려주고, 호출 기록을 남기는 가짜 검색. */
    static final class FakeSearcher implements ExploreController.Searcher {
        final List<String> calls = new ArrayList<>();
        Function<StoreSearchCriteria, Integer> totalFor = c -> c.query().isEmpty() ? 20 : 3;
        RuntimeException failure;

        @Override
        public PageResult<StoreSummary> search(StoreSearchCriteria criteria, PageRequest page) {
            calls.add(criteria.query() + "@" + page.page());
            if (failure != null) {
                throw failure;
            }
            int total = totalFor.apply(criteria);
            List<StoreSummary> items = new ArrayList<>();
            for (int i = page.offset(); i < Math.min(total, page.offset() + page.size()); i++) {
                items.add(new StoreSummary(i + 1, criteria.query() + "가게" + (i + 1), Optional.of(BusanDistrict.JUNG),
                        FoodType.KOREAN, "중구 광복로 " + (i + 1), Set.of(), Optional.empty(), Optional.empty()));
            }
            return new PageResult<>(items, page, total);
        }
    }

    private final ManualExecutor executor = new ManualExecutor();
    private final FakeSearcher searcher = new FakeSearcher();
    private EdtStateStore<ExploreState> store;
    private ExploreController controller;

    private void setUp() {
        store = new EdtStateStore<>(ExploreState.INITIAL);
        controller = new ExploreController(store, searcher, executor, Runnable::run, 6);
    }

    @Test
    void firstEnterLoadsWithSkeletonAndReturningDoesNotRequery() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            assertEquals(ExploreState.Phase.LOADING, store.current().phase(), "첫 조회는 스켈레톤");
            executor.runAll();
            assertEquals(ExploreState.Phase.READY, store.current().phase());
            assertEquals(1L, store.current().selected().orElseThrow().id(), "첫 행을 선택한다");

            controller.select(store.current().result().orElseThrow().items().get(2));
            controller.leave();
            controller.enter(); // 상세에서 돌아옴
            executor.runAll();

            assertEquals(List.of("@1"), searcher.calls, "돌아올 때 기본 목록을 다시 조회하지 않는다");
            assertEquals(3L, store.current().selected().orElseThrow().id(), "선택이 유지된다");
        });
    }

    @Test
    void newQueryKeepsPreviousResultWhileRefreshingAndResetsPage() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            executor.runAll();
            controller.goToPage(3);
            executor.runAll();
            assertEquals(3, store.current().page());

            controller.changeQuery("국밥");
            assertEquals(ExploreState.Phase.REFRESHING, store.current().phase(), "이전 결과를 유지하며 갱신 중");
            assertEquals(20L, store.current().result().orElseThrow().totalCount(), "이전 결과가 남아 있다");
            executor.runAll();

            assertEquals(1, store.current().page(), "조건이 바뀌면 1페이지부터");
            assertEquals(3L, store.current().result().orElseThrow().totalCount());
        });
    }

    @Test
    void laterRequestWinsWhenEarlierFinishesLast() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            executor.runAll();

            controller.changeQuery("A");
            controller.changeQuery("B");
            executor.runLast(); // B 먼저 끝남
            executor.runNext(); // A가 늦게 끝남

            assertEquals("B", store.current().criteria().query());
            assertTrue(store.current().result().orElseThrow().items().get(0).name().startsWith("B"),
                    "늦게 도착한 A 결과는 버린다");
        });
    }

    @Test
    void sameCriteriaDoesNotRequery() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            executor.runAll();
            controller.changeQuery("");
            controller.changeDistrict(Optional.empty());
            controller.goToPage(1);
            assertTrue(executor.queue.isEmpty());
            assertEquals(1, searcher.calls.size());
        });
    }

    @Test
    void failureShowsCodeAndRetryRecovers() throws Exception {
        onEdt(() -> {
            setUp();
            searcher.failure = new IllegalStateException("db down");
            controller.enter();
            executor.runAll();
            assertEquals(ExploreState.Phase.FAILED, store.current().phase());
            assertEquals("DB_READ_FAILED", store.current().errorCode().orElseThrow());

            searcher.failure = null;
            controller.retry();
            executor.runAll();
            assertEquals(ExploreState.Phase.READY, store.current().phase());
            assertTrue(store.current().errorCode().isEmpty());
        });
    }

    @Test
    void emptyCatalogIsDistinguishedFromNoMatches() throws Exception {
        onEdt(() -> {
            setUp();
            searcher.totalFor = c -> 0;
            controller.enter();
            executor.runAll();
            assertTrue(store.current().catalogEmpty(), "필터 없이 0건이면 빈 카탈로그");

            searcher.totalFor = c -> c.certifications().isEmpty() ? 10 : 0;
            controller.toggleCertification(Certification.EXEMPLARY);
            executor.runAll();
            assertTrue(!store.current().catalogEmpty() && store.current().result().orElseThrow().isEmpty(),
                    "필터를 건 0건은 결과 없음");
        });
    }

    @Test
    void leavingWhileLoadingCancelsAndEnterReloads() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            controller.leave();
            executor.runAll(); // 취소된 요청이 늦게 끝나도 반영하지 않는다
            assertEquals(ExploreState.Phase.NOT_LOADED, store.current().phase());

            controller.enter();
            executor.runAll();
            assertEquals(ExploreState.Phase.READY, store.current().phase());
        });
    }

    @Test
    void returningResumesOnlyTheInterruptedRefresh() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            executor.runAll();
            controller.changeQuery("국밥");
            controller.leave();
            executor.runAll();

            controller.enter();
            assertEquals(ExploreState.Phase.REFRESHING, store.current().phase());
            assertEquals(20L, store.current().result().orElseThrow().totalCount());
            executor.runAll();

            assertEquals(List.of("@1", "국밥@1"), searcher.calls);
            assertEquals(3L, store.current().result().orElseThrow().totalCount());
        });
    }

    @Test
    void pageBeyondRangeAfterFilterChangeFallsBackToLastPage() throws Exception {
        onEdt(() -> {
            setUp();
            controller.enter();
            executor.runAll();
            controller.goToPage(4);
            executor.runAll();
            searcher.totalFor = c -> 8; // 2페이지뿐
            controller.retry();
            executor.runAll();

            assertEquals(2, store.current().page());
            assertEquals(2, store.current().result().orElseThrow().items().size());
        });
    }

    private static void onEdt(Runnable body) throws Exception {
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Throwable t) {
                error[0] = t;
            }
        });
        if (error[0] instanceof Error e) throw e;
        if (error[0] instanceof Exception e) throw e;
    }
}
