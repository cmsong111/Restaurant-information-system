package org.example.rsis.infrastructure.external.datago;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 출처별 쿼리 파라미터 이름. 호스트마다 다른 이름을 분기문 대신 데이터로 둔다.
 *
 * <ul>
 *   <li>{@link #DATAGO}: {@code apis.data.go.kr} 표준 — {@code serviceKey, pageNo, numOfRows, resultType=json}</li>
 *   <li>{@link #ODCLOUD}: {@code api.odcloud.kr} 파일데이터 변환 API — {@code serviceKey, page, perPage, returnType=JSON}</li>
 * </ul>
 */
public record QuerySpec(String keyParam, String pageParam, String sizeParam, String formatParam, String formatValue) {

    public static final QuerySpec DATAGO = new QuerySpec("serviceKey", "pageNo", "numOfRows", "resultType", "json");
    public static final QuerySpec ODCLOUD = new QuerySpec("serviceKey", "page", "perPage", "returnType", "JSON");

    /** Retrofit이 인코딩할 원문 값. 키를 담으므로 로그에 남기지 않는다. */
    Map<String, String> build(String token, int page, int size) {
        var query = new LinkedHashMap<String, String>();
        query.put(keyParam, token);
        query.put(pageParam, Integer.toString(page));
        query.put(sizeParam, Integer.toString(size));
        query.put(formatParam, formatValue);
        return query;
    }
}
