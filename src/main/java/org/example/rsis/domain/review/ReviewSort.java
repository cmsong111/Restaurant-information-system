package org.example.rsis.domain.review;

/** 상세 리뷰 탭 정렬. 동률은 리뷰 ID 내림차순으로 고정한다. */
public enum ReviewSort {
    LATEST("최신순"),
    RATING_DESC("별점 높은순"),
    RATING_ASC("별점 낮은순");

    private final String label;

    ReviewSort(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
