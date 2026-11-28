package org.example.rsis.domain.sync;

import java.util.List;

/**
 * 출처 응답 한 페이지. 성공한 빈 페이지는 {@code records}가 비어 있고, 원격 오류는 예외로 구분한다.
 *
 * @param skipped 응답에는 있었지만 파서가 걸러 낸 항목 수(비외식 업종 등). 페이지 건수 검증에 {@code records}와 함께 쓴다
 */
public record ImportedStorePage(int pageNo, int numOfRows, int totalCount, List<ImportedStoreRecord> records, int skipped) {

    public ImportedStorePage {
        records = List.copyOf(records);
        if (skipped < 0) {
            throw new IllegalArgumentException("skipped < 0");
        }
    }

    public ImportedStorePage(int pageNo, int numOfRows, int totalCount, List<ImportedStoreRecord> records) {
        this(pageNo, numOfRows, totalCount, records, 0);
    }

    /** {@code totalCount}를 다 받으려면 필요한 페이지 수. */
    public int totalPages() {
        return numOfRows <= 0 ? 0 : (totalCount + numOfRows - 1) / numOfRows;
    }

    /** 응답에 들어 있던 원본 항목 수(반영 대상 + 걸러 낸 항목). */
    public int itemCount() {
        return records.size() + skipped;
    }
}
