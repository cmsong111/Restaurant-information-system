package org.example.rsis.application.port.external;

import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;

/**
 * 공공데이터 API 응답 본문을 공통 페이지 모델로 바꾼다. HTTP·DB 없이 응답 문자열만으로 동작한다.
 *
 * @see DatagoRemoteErrorException 게이트웨이·서비스 오류. 성공한 빈 페이지는 예외가 아니다.
 */
public interface DatagoResponseParser {

    PublicDataSource source();

    ImportedStorePage parse(String responseBody);

    /**
     * {@code STORE_SOURCE_RECORD.normalized_payload}(항목 하나의 정규화 JSON)를 다시 레코드로 읽는다.
     * 같은 payload면 수집 때와 같은 레코드(외부 키·해시 포함)가 나온다. 병합 검토에서 연결할 때 대표값을 반영하는 데 쓴다.
     */
    ImportedStoreRecord parseItem(String normalizedPayload);

    /**
     * 원격 오류를 화면·이력용 고정 분류로 바꾼다. 기본은 {@code apis.data.go.kr} 게이트웨이 코드 기준이며,
     * 오류 형식이 다른 호스트(예: {@code api.odcloud.kr})의 파서는 재정의한다.
     */
    default SyncIssue classify(DatagoRemoteErrorException error) {
        return switch (error.origin()) {
            case MALFORMED -> SyncIssue.INVALID_RESPONSE;
            case SERVICE -> SyncIssue.REMOTE_ERROR;
            case GATEWAY -> switch (error.code()) {
                case "20" -> SyncIssue.ACCESS_DENIED;
                case "22" -> SyncIssue.QUOTA;
                case "30" -> SyncIssue.UNREGISTERED_KEY;
                case "31" -> SyncIssue.EXPIRED_KEY;
                default -> SyncIssue.REMOTE_ERROR;
            };
        };
    }
}
