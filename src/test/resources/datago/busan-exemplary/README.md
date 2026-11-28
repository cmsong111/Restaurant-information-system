# 부산광역시 구·군 모범음식점(15034029) 응답 샘플

2026-11-28 `GET https://apis.data.go.kr/6260000/BusanTblFnrstrnStusService/getTblFnrstrnStusInfo?resultType=json` 실측 응답이다. 인증키는 포함하지 않는다.

| 파일 | 내용 |
| --- | --- |
| `full/page-{1..3}.json` | 전체 268건(`numOfRows=100`). `totalCount`·`pageNo`·`numOfRows`·`lat`·`lng`가 모두 문자열 |

실측 특징:

- 항목에 레코드 ID가 없다. 파서는 `정규화 상호 | 구·군 코드 | 도로명·건물번호`로 외부 키를 만든다.
- 동구 데이터가 `gugun` "동구"(27건)와 "부산광역시 동구"(10건)로 나뉘어 들어오고, 같은 가게가 주소 표기만 바꿔 최대 3번 반복된다(예: `부산 동구 중앙대로180번길 12-10` / `부산광역시 동구 중앙대로180번길 12-10 (초량동)`).
- `bsnsCond`가 null인 항목이 43건이며, 이때 `bsnsSector`에 업종(한식·일식 등)이 들어 있다.
- `dataDay`(데이터 기준일)는 구·군마다 다르다(2025-12-05, 2025-12-11 등).
