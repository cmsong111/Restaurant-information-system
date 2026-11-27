package org.example.rsis.application.port.external;

import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.PublicDataSource;

/**
 * 공공데이터 API 응답 본문을 공통 페이지 모델로 바꾼다. HTTP·DB 없이 응답 문자열만으로 동작한다.
 *
 * @see DatagoRemoteErrorException 게이트웨이·서비스 오류. 성공한 빈 페이지는 예외가 아니다.
 */
public interface DatagoResponseParser {

    PublicDataSource source();

    ImportedStorePage parse(String responseBody);
}
