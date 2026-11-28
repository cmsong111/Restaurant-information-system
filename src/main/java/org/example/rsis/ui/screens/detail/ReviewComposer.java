package org.example.rsis.ui.screens.detail;

import org.example.rsis.application.review.ReviewService;
import org.example.rsis.application.review.ReviewService.Draft;
import org.example.rsis.application.review.ReviewService.Field;
import org.example.rsis.application.review.ReviewService.Result;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.review.OwnReview;
import org.example.rsis.ui.screens.dialog.ReviewDialog;
import org.example.rsis.ui.state.EdtStateStore;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppTheme;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.SwingUtilities;
import java.awt.Window;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BiFunction;

/** 리뷰 작성 다이얼로그의 상태와 저장 실행기를 연결한다. */
public final class ReviewComposer {
    public enum Phase { IDLE, SAVING, SAVED }

    public record State(Phase phase, Map<Field, String> errors, String message) {
        public State {
            errors = Map.copyOf(errors);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(ReviewComposer.class);
    private static final State IDLE = new State(Phase.IDLE, Map.of(), "");
    private static final State SAVING = new State(Phase.SAVING, Map.of(), "");
    private static final State UNAVAILABLE = new State(Phase.IDLE, Map.of(),
            "리뷰를 저장하지 못했습니다. 다시 시도해 주세요.");

    private final StateStore<Optional<UserSession>> sessions;
    private final ReviewService service;
    private final ExecutorService writes;
    private final Runnable onLogin;

    public ReviewComposer(StateStore<Optional<UserSession>> sessions, ReviewService service, ExecutorService writes,
                          Runnable onLogin) {
        this.sessions = sessions;
        this.service = service;
        this.writes = writes;
        this.onLogin = onLogin;
    }

    public void open(Window owner, AppTheme theme, long storeId, String storeName, Runnable onSaved) {
        show(owner, theme, storeName, Optional.empty(), (author, draft) -> service.create(storeId, author, draft), onSaved);
    }

    public void edit(Window owner, AppTheme theme, OwnReview own, Runnable onSaved) {
        var review = own.review();
        show(owner, theme, own.storeName(), Optional.of(new Draft(review.rating(), review.title(), review.body())),
                (author, draft) -> service.updateOwn(review.id(), author, draft), onSaved);
    }

    private void show(Window owner, AppTheme theme, String storeName, Optional<Draft> existing,
                      BiFunction<UserSession, Draft, Result> save, Runnable onSaved) {
        var user = sessions.current();
        if (user.isEmpty()) {
            onLogin.run();
            return;
        }
        var state = new EdtStateStore<>(IDLE);
        var dialog = new ReviewDialog(owner, theme, storeName, existing, state,
                draft -> submit(state, user.get(), draft, save));
        dialog.showForm();
        if (state.current().phase() == Phase.SAVED) {
            onSaved.run();
        }
    }

    private void submit(StateStore<State> state, UserSession author, Draft draft, BiFunction<UserSession, Draft, Result> save) {
        if (state.current().phase() != Phase.IDLE) {
            return;
        }
        if (!sessions.current().filter(author::equals).isPresent()) {
            state.update(ignored -> new State(Phase.IDLE, Map.of(), "다시 로그인한 뒤 작성해 주세요."));
            return;
        }
        state.update(ignored -> SAVING);
        try {
            writes.execute(() -> {
                State result;
                try {
                    result = fromResult(save.apply(author, draft));
                } catch (RuntimeException e) {
                    log.warn("리뷰를 저장하지 못했습니다");
                    result = UNAVAILABLE;
                }
                State finalResult = result;
                SwingUtilities.invokeLater(() -> state.update(ignored -> finalResult));
            });
        } catch (RejectedExecutionException e) {
            state.update(ignored -> UNAVAILABLE);
        }
    }

    private static State fromResult(Result result) {
        return switch (result.status()) {
            case SAVED -> new State(Phase.SAVED, Map.of(), "");
            case INVALID -> new State(Phase.IDLE, result.errors(), "");
            case INACTIVE_AUTHOR -> new State(Phase.IDLE, Map.of(), "현재 계정으로는 리뷰를 저장할 수 없습니다.");
            case STORE_UNAVAILABLE -> new State(Phase.IDLE, Map.of(), "현재 이 음식점에 리뷰를 작성할 수 없습니다.");
            case REVIEW_UNAVAILABLE -> new State(Phase.IDLE, Map.of(), "리뷰를 수정할 수 없습니다. 목록에서 다시 확인해 주세요.");
        };
    }
}
