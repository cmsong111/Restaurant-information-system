package org.example.rsis.application.store;

import org.example.rsis.application.port.persistence.StoreQueryRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;

/** 탐색 화면의 음식점 검색. DB 조회 실행기에서 호출한다(EDT 금지). */
public final class StoreSearchService {

    /** Figma 탐색 화면 목록의 한 페이지 행 수. */
    public static final int DEFAULT_PAGE_SIZE = 6;

    private final TransactionRunner tx;
    private final StoreQueryRepository stores;

    public StoreSearchService(TransactionRunner tx, StoreQueryRepository stores) {
        this.tx = tx;
        this.stores = stores;
    }

    public PageResult<StoreSummary> search(StoreSearchCriteria criteria, PageRequest page) {
        return tx.readOnly(() -> stores.search(criteria, page));
    }
}
