package org.example.rsis.application.review;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.rsis.application.port.persistence.ReviewWriteRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.account.UserSession;

import java.time.Clock;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

public final class ReviewService {
    public static final int TITLE_LIMIT = 150;
    public static final int BODY_LIMIT = 3000;

    public enum Field { RATING, TITLE, BODY }
    public enum Status { SAVED, INVALID, INACTIVE_AUTHOR, STORE_UNAVAILABLE }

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
    private final ReviewWriteRepository reviews;
    private final Clock clock;

    public ReviewService(Validator validator, TransactionRunner transactions, ReviewWriteRepository reviews, Clock clock) {
        this.validator = validator;
        this.transactions = transactions;
        this.reviews = reviews;
        this.clock = clock;
    }

    public Result create(long storeId, UserSession author, Draft draft) {
        if (author == null) {
            return new Result(Status.INACTIVE_AUTHOR, Map.of());
        }
        var errors = new EnumMap<Field, String>(Field.class);
        validator.validate(draft).forEach(violation -> errors.put(
                Field.valueOf(violation.getPropertyPath().toString().toUpperCase(Locale.ROOT)), violation.getMessage()));
        if (!errors.isEmpty()) {
            return new Result(Status.INVALID, errors);
        }
        Status status = transactions.writeTx(() -> {
            if (!reviews.isActiveAuthor(author.userId())) {
                return Status.INACTIVE_AUTHOR;
            }
            if (!reviews.isVisibleStore(storeId)) {
                return Status.STORE_UNAVAILABLE;
            }
            reviews.insert(storeId, author.userId(), draft.title(), draft.body(), draft.rating(), clock.instant());
            return Status.SAVED;
        });
        return new Result(status, Map.of());
    }
}
