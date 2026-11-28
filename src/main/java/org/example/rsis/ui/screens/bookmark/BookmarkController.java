package org.example.rsis.ui.screens.bookmark;

import org.example.rsis.application.store.BookmarkService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;

/** 홈의 즐겨찾기 목록과 매장 상세에서 공유하는 EDT 상태. */
public final class BookmarkController {
    public enum Phase { GUEST, LOADING, READY, SAVING, ERROR }

    private static final int PAGE_SIZE = 4;
    private static final PageResult<StoreSummary> EMPTY = new PageResult<>(List.of(), new PageRequest(1, PAGE_SIZE), 0);
    private static final Logger log = LoggerFactory.getLogger(BookmarkController.class);

    public record State(Phase phase, boolean saved, PageResult<StoreSummary> page, String message) {
        public static final State GUEST = new State(Phase.GUEST, false, EMPTY, "");

        private State withPhase(Phase phase, String message) {
            return new State(phase, saved, page, message);
        }
    }

    private record Target(UserSession user, long storeId) { }

    private final StateStore<Optional<UserSession>> sessions;
    private final StateStore<State> state;
    private final BookmarkService service;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final RequestGate readsGate = RequestGate.forDatabase();
    private final Set<Target> pending = new HashSet<>();
    private Subscription sessionSubscription = Subscription.NONE;
    private UserSession user;
    private long storeId;
    private long listOwner;
    private int listPage = 1;

    public BookmarkController(StateStore<Optional<UserSession>> sessions, StateStore<State> state,
                              BookmarkService service, ExecutorService reads, ExecutorService writes) {
        this.sessions = sessions;
        this.state = state;
        this.service = service;
        this.reads = reads;
        this.writes = writes;
    }

    public Subscription subscribe(java.util.function.Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void openList() {
        open(0);
    }

    public void openDetail(long storeId) {
        open(storeId);
    }

    private void open(long storeId) {
        this.storeId = storeId;
        sessionSubscription = sessions.subscribe(value -> value, current -> {
            user = current.orElse(null);
            long owner = user == null ? 0 : user.userId();
            if (listOwner != owner) {
                listOwner = owner;
                listPage = 1;
            }
            state.update(ignored -> State.GUEST);
            refresh();
        });
    }

    public void leave() {
        sessionSubscription.close();
        sessionSubscription = Subscription.NONE;
        user = null;
        readsGate.cancelCurrent();
        state.update(ignored -> State.GUEST);
    }

    public void goToPage(int page) {
        if (storeId == 0 && page >= 1 && page != listPage) {
            listPage = page;
            refresh();
        }
    }

    public void refresh() {
        long token = readsGate.nextToken();
        if (user == null) {
            return;
        }
        var target = new Target(user, storeId);
        if (pending.contains(target)) {
            state.update(previous -> previous.withPhase(Phase.SAVING, ""));
            return;
        }
        var request = new PageRequest(listPage, PAGE_SIZE);
        state.update(previous -> previous.withPhase(Phase.LOADING, ""));
        try {
            readsGate.track(reads.submit(() -> load(target, request, token)));
        } catch (RejectedExecutionException e) {
            readFailed(token);
        }
    }

    private void load(Target target, PageRequest request, long token) {
        try {
            State result = target.storeId() == 0
                    ? new State(Phase.READY, false, service.list(target.user(), request), "")
                    : new State(Phase.READY, service.contains(target.user(), target.storeId()), EMPTY, "");
            SwingUtilities.invokeLater(() -> {
                if (readsGate.isLatest(token)) {
                    if (target.storeId() == 0) {
                        listPage = result.page().request().page();
                    }
                    state.update(ignored -> result);
                }
            });
        } catch (RuntimeException e) {
            log.warn("즐겨찾기를 조회하지 못했습니다");
            SwingUtilities.invokeLater(() -> readFailed(token));
        }
    }

    private void readFailed(long token) {
        if (readsGate.isLatest(token)) {
            state.update(previous -> previous.withPhase(Phase.ERROR, "즐겨찾기를 불러오지 못했습니다."));
        }
    }

    public void toggle() {
        if (user == null || storeId == 0 || state.current().phase() != Phase.READY) {
            return;
        }
        var target = new Target(user, storeId);
        boolean wasSaved = state.current().saved();
        if (!pending.add(target)) {
            return;
        }
        state.update(previous -> previous.withPhase(Phase.SAVING, ""));
        try {
            writes.execute(() -> save(target, wasSaved));
        } catch (RejectedExecutionException e) {
            finishSave(target, wasSaved, false, "즐겨찾기를 변경하지 못했습니다. 다시 시도해 주세요.");
        }
    }

    private void save(Target target, boolean wasSaved) {
        try {
            boolean success = service.setSaved(target.user(), target.storeId(), !wasSaved);
            SwingUtilities.invokeLater(() -> finishSave(target, wasSaved, success,
                    success ? "" : "현재 이 음식점을 즐겨찾기에 추가할 수 없습니다."));
        } catch (RuntimeException e) {
            log.warn("즐겨찾기를 변경하지 못했습니다");
            SwingUtilities.invokeLater(() -> finishSave(target, wasSaved, false,
                    "즐겨찾기를 변경하지 못했습니다. 다시 시도해 주세요."));
        }
    }

    private void finishSave(Target target, boolean wasSaved, boolean success, String message) {
        pending.remove(target);
        if (!target.user().equals(user)) {
            return;
        }
        if (storeId == target.storeId()) {
            state.update(ignored -> new State(Phase.READY, success != wasSaved, EMPTY, message));
        } else if (storeId == 0 && success) {
            refresh();
        }
    }
}
