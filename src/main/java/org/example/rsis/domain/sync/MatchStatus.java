package org.example.rsis.domain.sync;

/** {@code STORE_SOURCE_RECORD.match_status}. 음식점 1개에 출처 레코드 N개가 연결된다. */
public enum MatchStatus {
    /** 음식점에 연결됨. 한 음식점에 출처별로 1건만 둔다. */
    LINKED,
    /** 같은 음식점인지 애매해 관리자 검토 대기. {@code store_id}는 NULL. */
    PENDING_REVIEW,
    /** 관리자가 병합을 거절함. */
    REJECTED_MERGE,
    /** 관리자가 연결을 해제함. */
    UNLINKED
}
