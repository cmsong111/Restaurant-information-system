package org.example.rsis.domain.review;

import java.util.List;
import java.util.Locale;

/**
 * 음식점 리뷰 요약(숨긴 리뷰 제외).
 *
 * @param countsByRating 별점 1~5점 각각의 건수(인덱스 0 = 1점)
 */
public record ReviewStats(long count, List<Long> countsByRating) {

    public static final ReviewStats EMPTY = new ReviewStats(0, List.of(0L, 0L, 0L, 0L, 0L));

    public ReviewStats {
        countsByRating = List.copyOf(countsByRating);
        if (countsByRating.size() != 5) {
            throw new IllegalArgumentException("별점 분포는 5칸이어야 합니다");
        }
    }

    public static ReviewStats of(long[] countsByRating) {
        long total = 0;
        Long[] boxed = new Long[5];
        for (int i = 0; i < 5; i++) {
            boxed[i] = countsByRating[i];
            total += countsByRating[i];
        }
        return new ReviewStats(total, List.of(boxed));
    }

    public long countOf(int rating) {
        return countsByRating.get(rating - 1);
    }

    /** 평균 별점(소수 첫째 자리 반올림). 리뷰가 없으면 0. */
    public double average() {
        if (count == 0) {
            return 0;
        }
        long sum = 0;
        for (int r = 1; r <= 5; r++) {
            sum += r * countOf(r);
        }
        return Math.round(sum * 10.0 / count) / 10.0;
    }

    /** "4.7". */
    public String averageLabel() {
        return String.format(Locale.ROOT, "%.1f", average());
    }
}
