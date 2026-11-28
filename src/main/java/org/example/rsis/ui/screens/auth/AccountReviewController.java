package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.review.ReviewService;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.review.OwnReview;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.state.StateStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/** 계정 화면의 리뷰 페이지와 삭제 작업. 모든 상태 변경은 EDT에서 처리한다. */
public final class AccountReviewController {
    public enum Phase { GUEST, LOADING, READY, ERROR }
    private static final int PAGE_SIZE = 3;
    private static final PageResult<OwnReview> EMPTY = new PageResult<>(List.of(), new PageRequest(1, PAGE_SIZE), 0);
    private static final Logger log = LoggerFactory.getLogger(AccountReviewController.class);

    public record State(Phase phase, PageResult<OwnReview> page, boolean deleting, String message) {
        public static final State GUEST = new State(Phase.GUEST, EMPTY, false, "");
    }

    private final StateStore<State> state;
    private final ReviewService service;
    private final ExecutorService reads;
    private final ExecutorService writes;
    private final LongConsumer onChanged;
    private final RequestGate requests = RequestGate.forDatabase();
    private final Set<Long> deletingUsers = new HashSet<>();
    private UserSession user;
    private int requestedPage = 1;

    public AccountReviewController(StateStore<State> state, ReviewService service, ExecutorService reads,
                                   ExecutorService writes, LongConsumer onChanged) {
        this.state = state;
        this.service = service;
        this.reads = reads;
        this.writes = writes;
        this.onChanged = onChanged;
    }

    public Subscription subscribe(Consumer<State> listener) {
        return state.subscribe(value -> value, listener);
    }

    public void showUser(UserSession user) {
        requests.cancelCurrent();
        this.user = user;
        requestedPage = 1;
        state.update(ignored -> State.GUEST);
        if (user != null) {
            refresh();
        }
    }

    public void goToPage(int page) {
        if (!state.current().deleting() && page >= 1 && page != requestedPage) {
            requestedPage = page;
            refresh();
        }
    }

    public void refresh() {
        if (user == null) {
            return;
        }
        var author = user;
        var page = new PageRequest(requestedPage, PAGE_SIZE);
        long token = requests.nextToken();
        state.update(previous -> new State(Phase.LOADING, previous.page(), deletingUsers.contains(author.userId()), ""));
        try {
            requests.track(reads.submit(() -> {
                try {
                    var result = service.listOwn(author, page);
                    SwingUtilities.invokeLater(() -> {
                        if (requests.isLatest(token)) {
                            requestedPage = result.request().page();
                            state.update(ignored -> new State(Phase.READY, result, deletingUsers.contains(author.userId()), ""));
                        }
                    });
                } catch (RuntimeException e) {
                    log.warn("내 리뷰를 조회하지 못했습니다");
                    SwingUtilities.invokeLater(() -> readFailed(token));
                }
            }));
        } catch (RejectedExecutionException e) {
            readFailed(token);
        }
    }

    private void readFailed(long token) {
        if (requests.isLatest(token)) {
            state.update(previous -> new State(Phase.ERROR, previous.page(), previous.deleting(),
                    "내 리뷰를 불러오지 못했습니다."));
        }
    }

    public void reviewEdited(OwnReview review) {
        onChanged.accept(review.storeId());
        refresh();
    }

    public void delete(OwnReview review) {
        var author = user;
        if (author == null || author.userId() != review.review().authorId() || !deletingUsers.add(author.userId())) {
            return;
        }
        requests.cancelCurrent();
        state.update(previous -> new State(Phase.READY, previous.page(), true, ""));
        try {
            writes.execute(() -> {
                String message;
                try {
                    message = switch (service.deleteOwn(review.review().id(), author)) {
                        case SAVED -> "";
                        case INACTIVE_AUTHOR -> "현재 계정으로는 리뷰를 삭제할 수 없습니다.";
                        default -> "이미 삭제됐거나 삭제할 수 없는 리뷰입니다.";
                    };
                } catch (RuntimeException e) {
                    log.warn("내 리뷰를 삭제하지 못했습니다");
                    message = "리뷰를 삭제하지 못했습니다. 다시 시도해 주세요.";
                }
                String result = message;
                SwingUtilities.invokeLater(() -> finishDelete(author, review, result));
            });
        } catch (RejectedExecutionException e) {
            finishDelete(author, review, "리뷰를 삭제하지 못했습니다. 다시 시도해 주세요.");
        }
    }

    private void finishDelete(UserSession author, OwnReview review, String message) {
        deletingUsers.remove(author.userId());
        if (message.isEmpty()) {
            onChanged.accept(review.storeId());
        }
        if (author.equals(user)) {
            if (message.isEmpty()) {
                refresh();
            } else {
                state.update(previous -> new State(Phase.READY, previous.page(), false, message));
            }
        }
    }
}
