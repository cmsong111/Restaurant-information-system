package org.example.rsis.domain.sync;

/** 이력과 화면에 표시할 고정 오류. 원격 본문과 요청 쿼리는 저장하지 않는다. */
public enum SyncIssue {
    PERMISSION("시스템 관리자 권한을 확인해 주세요."),
    MISSING_KEY("시스템 설정에서 부산맛집정보 인증키를 등록해 주세요."),
    ENCODED_KEY("공공데이터포털의 Decoding 인증키를 입력해 주세요."),
    UNREGISTERED_KEY("등록되지 않은 인증키입니다. 공공데이터포털 승인과 Decoding 키를 확인해 주세요."),
    EXPIRED_KEY("인증키의 사용 기간이 만료됐습니다."),
    ACCESS_DENIED("이 인증키로 부산맛집정보를 조회할 수 없습니다."),
    HTTP_429("요청 한도를 초과했습니다. 잠시 후 다시 시도해 주세요."),
    QUOTA("공공데이터포털 호출 한도를 초과했습니다."),
    TIMEOUT("부산맛집정보 응답 시간이 초과됐습니다."),
    NETWORK("부산맛집정보에 연결하지 못했습니다."),
    HTTP_ERROR("공공데이터포털에서 HTTP 오류를 반환했습니다."),
    REMOTE_ERROR("부산맛집정보에서 오류를 반환했습니다."),
    INVALID_RESPONSE("응답 페이지가 누락되거나 중복돼 반영을 중단했습니다."),
    STORAGE("동기화 결과를 로컬 DB에 기록하지 못했습니다."),
    CANCELLED("동기화를 취소했습니다."),
    INTERRUPTED("이전 실행이 비정상 종료돼 동기화를 중단했습니다.");

    private final String message;

    SyncIssue(String message) {
        this.message = message;
    }

    public String message() { return message; }
}
