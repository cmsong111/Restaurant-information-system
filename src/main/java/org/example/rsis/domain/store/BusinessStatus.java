package org.example.rsis.domain.store;

/** 영업 상태. 인허가 출처가 명시한 값을 우선하며, 동기화에서 누락됐다는 이유만으로 {@code CLOSED}로 바꾸지 않는다. */
public enum BusinessStatus {
    OPEN,
    CLOSED,
    UNKNOWN
}
