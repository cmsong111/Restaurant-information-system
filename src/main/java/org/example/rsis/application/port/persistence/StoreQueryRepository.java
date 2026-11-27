package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;

/** 음식점 조회 포트. {@link TransactionRunner#readOnly} 안에서 호출한다. */
public interface StoreQueryRepository {

    /** 삭제한 음식점을 제외하고 조건·정렬을 적용해 한 페이지를 읽는다. 동률은 내부 ID로 정렬해 페이지 순서를 고정한다. */
    PageResult<StoreSummary> search(StoreSearchCriteria criteria, PageRequest page);
}
