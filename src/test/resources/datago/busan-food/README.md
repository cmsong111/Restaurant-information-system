# 부산맛집정보(15063472) 응답 샘플

2026-11-27 `GET https://apis.data.go.kr/6260000/FoodService/getFoodKr?resultType=json` 실측 응답이다. 인증키는 포함하지 않는다.

| 파일 | 내용 |
| --- | --- |
| `page-3-items.json` | `pageNo=1&numOfRows=3` 성공 응답 (totalCount 539) |
| `empty-page.json` | `pageNo=50` 성공 응답, `item: []` |
| `gateway-error-403.json` | 등록되지 않은 키: HTTP 403, `OpenAPI_ServiceResponse.cmmMsgHeader.returnReasonCode = 30` |
| `gateway-error.xml` | 같은 게이트웨이 오류의 XML 형식(요청 한도 초과 22). 실측이 아니라 공공데이터포털 오류 형식을 옮긴 샘플 |
| `full/page-{1..6}.json` | 전체 539건(`numOfRows=100`). 개발용 데이터 적재(`devSeedBusanFood`) 전용 |
