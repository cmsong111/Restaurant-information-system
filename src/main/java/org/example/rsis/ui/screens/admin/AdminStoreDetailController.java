package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.store.AdminStoreDetailService;
import org.example.rsis.application.store.AdminStoreDetailService.Detail;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class AdminStoreDetailController {
    private static final int REVIEWS_PER_PAGE = 5;
    private static final String WRITE_ERROR = "변경 사항을 저장하지 못했습니다. 권한과 매장 상태를 확인해 주세요.";

    public record State(Detail detail, boolean loading, boolean saving, String loadError, String writeError) {
        public static final State INITIAL = new State(null, false, false, "", "");
    }

    private final StateStore<State> state;
    private final AdminStoreDetailService service;
    private final Supplier<Optional<UserSession>> session;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final Consumer<Runnable> toEdt;
    private final Runnable catalogChanged;
    private final RequestGate query = RequestGate.forDatabase();
    private long storeId;
    private long visit;
    private int reviewPage;

    public AdminStoreDetailController(StateStore<State> state, AdminStoreDetailService service,
                                       Supplier<Optional<UserSession>> session, ExecutorService reads,
                                       ExecutorService writes, Consumer<Runnable> toEdt, Runnable catalogChanged) {
        this.state = state;
        this.service = service;
        this.session = session;
        this.reads = reads;
        this.writes = writes;
        this.toEdt = toEdt;
        this.catalogChanged = catalogChanged;
    }

    Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    void enter(long storeId) {
        this.storeId = storeId;
        state.update(ignored -> State.INITIAL);
        load(1);
    }

    void leave() {
        visit++;
        query.cancelCurrent();
        state.update(ignored -> State.INITIAL);
    }

    void retry() {
        load(reviewPage);
    }

    void load(int page) {
        if (state.current().saving()) {
            return;
        }
        reviewPage = page;
        var user = session.get();
        long target = storeId;
        long token = query.nextToken();
        state.update(s -> new State(s.detail(), true, false, "", s.writeError()));
        Runnable failed = () -> {
            if (query.isLatest(token)) {
                state.update(s -> new State(null, false, false, "매장 정보를 불러오지 못했습니다.", s.writeError()));
            }
        };
        try {
            query.track(reads.submit(() -> {
                try {
                    var detail = service.load(user, target, new PageRequest(page, REVIEWS_PER_PAGE));
                    toEdt.accept(() -> {
                        if (query.isLatest(token)) {
                            reviewPage = detail.reviews().request().page();
                            state.update(s -> new State(detail, false, false, "", s.writeError()));
                        }
                    });
                } catch (RuntimeException e) {
                    toEdt.accept(failed);
                }
            }));
        } catch (RejectedExecutionException e) {
            failed.run();
        }
    }

    void saveMenu(Long id, MenuDraft draft, Consumer<String> complete) {
        write((user, store) -> service.saveMenu(user, store, id, draft), complete);
    }

    void deleteMenu(long id) {
        write((user, store) -> service.deleteMenu(user, store, id), null);
    }

    void deleteReview(long id) {
        write((user, store) -> service.deleteReview(user, store, id), null);
    }

    private void write(java.util.function.BiConsumer<Optional<UserSession>, Long> action, Consumer<String> complete) {
        var current = state.current();
        if (current.detail() == null || current.saving() || current.loading()) {
            if (complete != null) {
                complete.accept(WRITE_ERROR);
            }
            return;
        }
        long requestVisit = visit;
        long target = storeId;
        var user = session.get();
        state.update(s -> new State(s.detail(), false, true, "", ""));
        Runnable failed = () -> {
            if (requestVisit == visit) {
                state.update(s -> new State(s.detail(), false, false, "", complete == null ? WRITE_ERROR : ""));
                if (complete != null) {
                    complete.accept(WRITE_ERROR);
                }
            }
        };
        try {
            writes.submit(() -> {
                try {
                    action.accept(user, target);
                } catch (RuntimeException e) {
                    toEdt.accept(failed);
                    return;
                }
                toEdt.accept(() -> {
                    catalogChanged.run();
                    if (requestVisit == visit) {
                        state.update(s -> new State(s.detail(), false, false, "", ""));
                        load(reviewPage);
                        if (complete != null) {
                            complete.accept(null);
                        }
                    }
                });
            });
        } catch (RejectedExecutionException e) {
            failed.run();
        }
    }
}
