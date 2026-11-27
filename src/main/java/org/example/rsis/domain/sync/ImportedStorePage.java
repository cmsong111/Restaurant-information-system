package org.example.rsis.domain.sync;

import java.util.List;

/** 출처 응답 한 페이지. 성공한 빈 페이지는 {@code records}가 비어 있고, 원격 오류는 예외로 구분한다. */
public record ImportedStorePage(int pageNo, int numOfRows, int totalCount, List<ImportedStoreRecord> records) {

    public ImportedStorePage {
        records = List.copyOf(records);
    }

    /** {@code totalCount}를 다 받으려면 필요한 페이지 수. */
    public int totalPages() {
        return numOfRows <= 0 ? 0 : (totalCount + numOfRows - 1) / numOfRows;
    }
}
