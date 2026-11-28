package org.example.rsis.ui.screens.recommend;

import org.example.rsis.application.store.StoreRecommendService.Query;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.domain.store.StoreRecommendation;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;

/** EDT의 추천 화면 이벤트를 로컬 DB 조회로 연결한다. */
public final class RecommendController {
    private static final Logger log = LoggerFactory.getLogger(RecommendController.class);

    private final StateStore<RecommendState> store;
    private final Function<Query, Optional<StoreRecommendation>> recommend;
    private final ExecutorService dbRead;
    private final Consumer<Runnable> toEdt;
    private final Clock clock;
    private final RequestGate gate = RequestGate.forDatabase();
    private boolean active;
    private boolean catalogChanged;

    public RecommendController(StateStore<RecommendState> store, Function<Query, Optional<StoreRecommendation>> recommend,
                               ExecutorService dbRead, Consumer<Runnable> toEdt, Clock clock) {
        this.store = store;
        this.recommend = recommend;
        this.dbRead = dbRead;
        this.toEdt = toEdt;
        this.clock = clock;
    }

    public void enter() {
        active = true;
        var state = store.current();
        Query query = forToday(state.query());
        if (catalogChanged || !query.equals(state.query()) || state.phase() == RecommendState.Phase.IDLE) {
            catalogChanged = false;
            request(query);
        }
    }

    public void leave() {
        active = false;
        gate.cancelCurrent();
        store.update(RecommendState::cancelled);
    }

    public void selectCategory(RecommendationCriteria.Category category) {
        updateCriteria(store.current().query().criteria().withCategory(category));
    }

    public void toggleCertification(Certification certification) {
        updateCriteria(store.current().query().criteria().toggle(certification));
    }

    public void clearFilters() {
        updateCriteria(RecommendationCriteria.ALL);
    }

    public void retry() {
        request(forToday(store.current().query()));
    }

    public void catalogChanged() {
        if (active) {
            retry();
        } else {
            catalogChanged = true;
        }
    }

    public void reroll() {
        var state = store.current();
        if (state.phase() == RecommendState.Phase.READY) {
            Query query = forToday(state.query());
            long storeId = state.recommendation().orElseThrow().store().id();
            request(query.equals(state.query()) ? query.next(storeId) : query);
        }
    }

    private Query forToday(Query query) {
        LocalDate today = LocalDate.now(clock);
        return today.equals(query.date()) ? query : Query.first(today, query.criteria());
    }

    private void updateCriteria(RecommendationCriteria next) {
        var current = store.current().query();
        LocalDate today = LocalDate.now(clock);
        if (!current.criteria().equals(next) || !current.date().equals(today)) {
            request(Query.first(today, next));
        }
    }

    private void request(Query query) {
        long token = gate.nextToken();
        store.update(state -> state.loading(query));
        try {
            gate.track(dbRead.submit(() -> {
                try {
                    var result = recommend.apply(query);
                    toEdt.accept(() -> {
                        if (gate.isLatest(token)) {
                            store.update(state -> state.loaded(result));
                        }
                    });
                } catch (RuntimeException e) {
                    log.warn("음식점 추천 조회 실패", e);
                    toEdt.accept(() -> fail(token));
                }
            }));
        } catch (RejectedExecutionException e) {
            fail(token);
        }
    }

    private void fail(long token) {
        if (gate.isLatest(token)) {
            store.update(RecommendState::failed);
        }
    }
}
