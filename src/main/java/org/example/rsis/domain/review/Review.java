package org.example.rsis.domain.review;

import java.time.Instant;
import java.util.Optional;

/**
 * 방문 리뷰 한 건.
 *
 * @param authorName 작성자 표시 이름. 작성자가 탈퇴했거나 계정이 없으면 빈 값("탈퇴한 사용자"로 표시)
 */
public record Review(long id, long authorId, Optional<String> authorName, String title, String body, int rating,
                     Instant createdAt) {

    public static final String WITHDRAWN_AUTHOR = "탈퇴한 사용자";

    public Review {
        if (rating < 1 || rating > 5) {
            throw new IllegalArgumentException("별점은 1~5입니다: " + rating);
        }
    }

    public boolean authorWithdrawn() {
        return authorName.isEmpty();
    }

    public String displayAuthor() {
        return authorName.orElse(WITHDRAWN_AUTHOR);
    }

    /** 아바타에 쓰는 첫 글자. 탈퇴한 사용자는 "?". */
    public String authorInitial() {
        return authorName.filter(n -> !n.isBlank()).map(n -> n.substring(0, n.offsetByCodePoints(0, 1))).orElse("?");
    }
}
