package org.example.rsis.application.port.external;

/**
 * 공공데이터 원격 오류. 성공한 빈 페이지와 구분한다. 메시지에는 인증키·요청 쿼리를 넣지 않는다.
 *
 * <p>게이트웨이 오류 코드 예: 30 등록되지 않은 키, 22 요청 한도 초과, 31 기한 만료, 20 접근 거부.
 */
public final class DatagoRemoteErrorException extends RuntimeException {

    public enum Origin {
        /** apis.data.go.kr 게이트웨이({@code OpenAPI_ServiceResponse}): 인증·한도 등 */
        GATEWAY,
        /** 개별 API 응답 헤더의 결과 코드가 성공이 아님 */
        SERVICE,
        /** 응답 구조를 해석할 수 없음 */
        MALFORMED
    }

    private final Origin origin;
    private final String code;

    public DatagoRemoteErrorException(Origin origin, String code, String message) {
        super(origin + " " + code + ": " + message);
        this.origin = origin;
        this.code = code;
    }

    public DatagoRemoteErrorException(Origin origin, String code, String message, Throwable cause) {
        super(origin + " " + code + ": " + message, cause);
        this.origin = origin;
        this.code = code;
    }

    public Origin origin() {
        return origin;
    }

    public String code() {
        return code;
    }

    /** 키를 바꾸거나 기다려야 하는 오류인지(재시도해도 같은 결과). */
    public boolean isAuthenticationProblem() {
        return origin == Origin.GATEWAY && ("30".equals(code) || "31".equals(code) || "20".equals(code));
    }

    public boolean isQuotaExceeded() {
        return origin == Origin.GATEWAY && "22".equals(code);
    }
}
