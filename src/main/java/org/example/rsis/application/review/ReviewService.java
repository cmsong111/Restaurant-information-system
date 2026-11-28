package org.example.rsis.application.review;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.rsis.application.port.persistence.ReviewRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.review.OwnReview;

import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

public final class ReviewService {
    public static final int TITLE_LIMIT = 150;
    public static final int BODY_LIMIT = 3000;

    public enum Field { RATING, TITLE, BODY }
    public enum Status { SAVED, INVALID, INACTIVE_AUTHOR, STORE_UNAVAILABLE, REVIEW_UNAVAILABLE }

    public record Draft(
            @Min(value = 1, message = "별점을 골라 주세요.")
            @Max(value = 5, message = "별점은 1점부터 5점까지 선택할 수 있습니다.") int rating,
            @NotBlank(message = "제목을 입력해 주세요.")
            @Size(max = TITLE_LIMIT, message = "제목을 {max}자 이내로 입력해 주세요.") String title,
            @NotBlank(message = "리뷰 내용을 입력해 주세요.")
            @Size(max = BODY_LIMIT, message = "내용을 {max}자 이내로 입력해 주세요.") String body) {
        public Draft {
            title = title == null ? "" : title.strip();
            body = body == null ? "" : body.strip();
        }
    }

    public record Result(Status status, Map<Field, String> errors) {
        public Result {
            errors = Map.copyOf(errors);
        }
    }

    private final Validator validator;
    private final TransactionRunner transactions;
    private final ReviewRepository reviews;
    private final Clock clock;

    public ReviewService(Validator validator, TransactionRunner transactions, ReviewRepository reviews, Clock clock) {
        this.validator = validator;
        this.transactions = transactions;
        this.reviews = reviews;
        this.clock = clock;
    }

    public Result create(long storeId, UserSession author, Draft draft) {
        return write(author, draft, () -> {
            if (!reviews.isVisibleStore(storeId)) {
                return Status.STORE_UNAVAILABLE;
            }
            reviews.insert(storeId, author.userId(), draft.title(), draft.body(), draft.rating(), clock.instant());
            return Status.SAVED;
        });
    }

    public PageResult<OwnReview> listOwn(UserSession author, PageRequest page) {
        return transactions.readOnly(() -> {
            if (author == null || !reviews.isActiveAuthor(author.userId())) {
                return new PageResult<>(List.of(), new PageRequest(1, page.size()), 0);
            }
            var result = reviews.listOwn(author.userId(), page);
            return page.page() > result.totalPages()
                    ? reviews.listOwn(author.userId(), new PageRequest(result.totalPages(), page.size())) : result;
        });
    }

    public Result updateOwn(long reviewId, UserSession author, Draft draft) {
        return write(author, draft, () -> reviews.updateOwn(reviewId, author.userId(), draft.title(), draft.body(),
                draft.rating(), clock.instant()) ? Status.SAVED : Status.REVIEW_UNAVAILABLE);
    }

    public Status deleteOwn(long reviewId, UserSession author) {
        return writeAsAuthor(author, () -> reviews.deleteOwn(reviewId, author.userId(), clock.instant())
                ? Status.SAVED : Status.REVIEW_UNAVAILABLE);
    }

    private Result write(UserSession author, Draft draft, Supplier<Status> action) {
        if (author == null) {
            return new Result(Status.INACTIVE_AUTHOR, Map.of());
        }
        var errors = new EnumMap<Field, String>(Field.class);
        validator.validate(draft).forEach(violation -> errors.put(
                Field.valueOf(violation.getPropertyPath().toString().toUpperCase(Locale.ROOT)), violation.getMessage()));
        if (!errors.isEmpty()) {
            return new Result(Status.INVALID, errors);
        }
        return new Result(writeAsAuthor(author, action), Map.of());
    }

    private Status writeAsAuthor(UserSession author, Supplier<Status> action) {
        if (author == null) {
            return Status.INACTIVE_AUTHOR;
        }
        return transactions.writeTx(() -> reviews.isActiveAuthor(author.userId()) ? action.get() : Status.INACTIVE_AUTHOR);
    }
}
