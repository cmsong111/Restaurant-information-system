package org.example.rsis.domain.sync;

/** 기존 음식점과 매칭되지 않은 출처 레코드를 어떻게 다룰지. */
public enum ImportPolicy {
    /** 새 음식점을 만든다(부산맛집·모범음식점 등 음식점 목록 자체가 목적인 출처). */
    CREATE_OR_ENRICH,
    /** 음식점을 만들지 않고 건너뛴다(아동급식카드·인허가처럼 기존 음식점 보강이 목적인 출처). */
    ENRICH_EXISTING_ONLY
}
