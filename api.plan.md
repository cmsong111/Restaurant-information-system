# 공공데이터 API 확장 계획서 (`api.plan.md`)

> RSIS(`refactor-v2`)의 인증 배지 4종(`부산맛집`, `모범음식점`, `착한가격업소`, `아동급식카드`)과 영업 상태(`OPEN`/`CLOSED`/`UNKNOWN`)를
> 실제 공공데이터로 채우기 위한 계획이다. **1~3장은 2026-11-28 기준 구현된 구조**, 4장 이후는 남은 출처의 추가 계획이다.
> 스키마·마이그레이션 재구성은 [db-reset.plan.md](./db-reset.plan.md), 전체 요구사항은 [plan.md](./plan.md)를 따른다.

---

## 1. 현재 상태

| `PublicDataSource` | 데이터셋 | 배지 | 반영 정책 | 상태 |
| --- | --- | --- | --- | --- |
| `BUSAN_FOOD` | [부산맛집정보 `15063472`](https://www.data.go.kr/data/15063472/openapi.do) | `is_busan_food` | `CREATE_OR_ENRICH` | ✅ 등록 · 실측 539건(출처 내 중복 95건 병합 → 444곳) |
| `BUSAN_EXEMPLARY` | [구·군 모범음식점 `15034029`](https://www.data.go.kr/data/15034029/openapi.do) | `is_exemplary` | `CREATE_OR_ENRICH` | ✅ 등록 · 실측 268건(키 241개) |
| `BUSAN_KIDS_CARD` | [아동급식카드 가맹점 `15102055`](https://www.data.go.kr/data/15102055/fileData.do) | `is_kids_card` | `ENRICH_EXISTING_ONLY` | ✅ 등록 · 실측 34,685건(음식점·기존 매장 일치분만 412곳 배지) |
| `BUSAN_GOOD_PRICE` | [착한가격업소 `15004512`](https://www.data.go.kr/data/15004512/openapi.do) | `is_good_price` | `CREATE_OR_ENRICH` | ⛔ 현재 키 미등록(게이트웨이 30) → 활용신청 필요 |
| `BUSAN_GOOD_PRICE_MENU` | [착한가격업소 메뉴 `15145474`](https://www.data.go.kr/data/15145474/openapi.do) | (`MENU_ITEM` 보강) | 별도 흐름 | ⛔ 현재 키 미등록(게이트웨이 30) → 활용신청 필요 |
| `MOIS_GENERAL_RESTAURANT` | [행정안전부 일반음식점 `15154916`](https://www.data.go.kr/data/15154916/openapi.do) | `business_status` | `ENRICH_EXISTING_ONLY` | ⬜ 2순위 |

### 초기 데이터(V3) 구성 — 2026-11-28 실측 + 큐레이션

`InitialDataGenerator`가 `SeedCatalogBuilder`로 운영과 같은 반영·병합 서비스를 써서 만든다. 큐레이션은 `src/test/resources/seed/store-curation.txt`.

| 단계 | 결과 |
| --- | --- |
| 부산맛집 539건 반영 | 539곳 |
| 출처 내 중복 병합(`MERGE` 80그룹) | 95건 병합 → 444곳. 예: "1969부원동칼국수 남포본점 ↔ 1969 부원동 칼국수", 합천국밥집 ×3. 남길 레코드가 그 출처의 대표 |
| 모범음식점 241키 | 자동 연결 36 · 신규 201 · 검토 대기 4 → 큐레이션 연결 3, 별도 1 |
| 아동급식카드 34,685건 | 비음식점·미일치 30,517 건너뜀 · 자동 연결 362 · 검토 대기 65 → 큐레이션 연결 50, 거절 15 |
| 업종·대표메뉴 보완(`CATEGORY`·`MENU`) | 출처 소개 문구로 확인한 업종 8곳, 대표 메뉴 9곳 |
| 최종 | **매장 646곳 · 출처 레코드 1,207건 · 검토 대기 0** · 배지 부산맛집 444 / 모범 241 / 아동급식 412 |

데이터 정리 규칙: 전화번호 국내 형식(`82…` → `0…`, 하이픈), 영문 지도식 주소 꼬리(", Busan, 48099, 대한민국") 제거, 부산 범위 밖 좌표 버림.
남은 빈 값: 영업시간 232곳(모범음식점 단독 매장 등 — 영업시간을 주는 출처 없음), 업종 ETC 14곳(태국·베트남·비건·뷔페 등 분류 없음), 대체 이미지 221곳.

---

## 2. 구현된 구조

### 2-1. 계층과 책임

```
application.port.external
  PublicDataProvider        출처 1개: source() · paging() · endpoint() · page(token, n, size) → PageCall
  DatagoResponseParser      응답 문자열 → ImportedStorePage, classify(원격 오류) → SyncIssue (기본: data.go.kr 게이트웨이 코드)
infrastructure.external.datago
  DatagoTransport           공통 HTTP: 허용 호스트(apis.data.go.kr, api.odcloud.kr), HTTPS·443, 리다이렉트 금지,
                            8MB 상한, HTTP 상태·I/O → SyncIssue
  QuerySpec                 쿼리 이름 데이터: DATAGO(serviceKey·pageNo·numOfRows·resultType=json),
                            ODCLOUD(serviceKey·page·perPage·returnType=JSON)
  DatagoProvider            PublicDataSource + QuerySpec + PagingPolicy + 파서 + Transport 조합
  BusanFood/BusanExemplaryResponseParser
application.sync
  PublicDataSyncService     등록된 출처별 작업 Map. 같은 출처는 동시에 1건, 다른 출처는 독립. HTTP 중 트랜잭션 없음
  CatalogImportService      매칭 → 연결/검토 대기/생성/건너뜀, 필드별 우선순위로 대표값 결정
application.security
  ApiCredentialResolver     출처별 환경변수 → 출처별 SYS_PROPS → 공통 ODCLOUD_API_KEY → 공통 SYS_PROPS
domain.sync
  StoreMatcher · StoreValueResolver · SourcePriority/DefaultSourcePriority · StoreField · MatchStatus · ImportPolicy
ui.screens.sync
  SyncBoard(출처별 진행 상태, 앱 소유) · DataSyncScreen(출처별 카드 + 통합 이력)
bootstrap
  RsisApplication.publicDataProviders()  ← 출처 등록은 여기 한 곳
```

### 2-2. 음식점 1 : 출처 레코드 N

- `STORE`는 검색용 대표값, `STORE_SOURCE_RECORD`는 출처별 원천값이다. 유일 제약은 `(source_code, external_key)`뿐이라 한 매장에 여러 출처가 붙는다.
- 처음 보는 `(출처, 키)`만 `StoreMatcher`로 매칭하고, 이미 아는 키는 기존 연결을 그대로 쓴다(재동기화로 연결이 흔들리지 않음).

| 판정 | 기준 | 결과 |
| --- | --- | --- |
| `LINK` 95 | 상호 일치 + (전화 또는 도로명·건물번호 일치) | 기존 매장에 `LINKED`, 대표값 반영, 배지 재계산 |
| `LINK` 90 | 상호 일치 + 좌표 50m 이내 / 상호 포함 관계 + 전화 일치 | 〃 |
| `REVIEW` 80·75·70 | 상호 포함 + (도로명 또는 좌표) / 전화·도로명만 일치 / 상호만 일치(같은 구·군) | `PENDING_REVIEW`, `store_id = NULL` |
| `REVIEW` | 자동 연결 후보가 2곳 이상 | 〃 |
| `NONE` | 그 밖 | `CREATE_OR_ENRICH`면 새 매장, `ENRICH_EXISTING_ONLY`면 건너뜀 |

- 같은 출처가 이미 연결된 매장은 후보에서 뺀다(출처 안의 서로 다른 키는 서로 다른 항목). 삭제(숨김)한 매장도 후보에 넣어 다른 출처로 되살아나지 않게 한다.
- 대표값은 `StoreValueResolver`가 정한다: **관리자 수정(`STORE_OVERRIDE`) > 필드별 우선순위가 가장 높은 연결 출처 > 기존 값**. 낮은 출처는 빈 칸만 채우고, 출처 값이 비어 있으면 지우지 않는다. 대체 이미지는 빈 이미지로 본다.
- 배지는 `LINKED` 출처들의 `certification()` 합집합으로 다시 계산한다.

### 2-3. 페이지 수집 규칙 (`PublicDataSyncService.collectPages`)

- 첫 페이지의 `totalCount`·`numOfRows`로 페이지 수를 정하고, 페이지마다 번호·건수·총계가 첫 페이지와 같은지 확인한다.
- 건수 검증은 `records + skipped`(파서가 걸러 낸 항목 포함)로 한다.
- `PagingPolicy(pageSize, maxRecords, skipDuplicateKeys)`는 출처마다 다르다. 같은 키가 다시 나오면 정책에 따라 건너뛰거나 `INVALID_RESPONSE`로 실패한다.

| 출처 | pageSize | maxRecords | 중복 키 |
| --- | --- | --- | --- |
| `BUSAN_FOOD` | 100 | 10,000 | 실패 (`UC_SEQ`는 유일) |
| `BUSAN_EXEMPLARY` | 100 | 10,000 | 건너뜀 (동구 반복) |

### 2-4. 출처 추가 체크리스트

1. 활용신청 → 키로 1페이지 실측 → 인증키 없는 응답을 `src/test/resources/datago/<source>/`에 저장(+ README에 실측 특징)
2. `PublicDataSource`에 상수 추가: 기본 URL·오퍼레이션 경로·카탈로그 URL·토큰 키·출처별 환경변수·`Certification`·`ImportPolicy`
3. `ApiCredential`에 출처별 키 항목 추가(관리 화면 자동 노출)
4. `<Source>ResponseParser` 구현: 루트·결과 코드 검증, 빈 페이지 구분, 외부 키 규칙, 걸러 낸 건수(`skipped`), 필요 시 `classify` 재정의
5. `DefaultSourcePriority` 표에 필드별 순위 추가
6. `RsisApplication.publicDataProviders()`에 `DatagoProvider` 1줄 등록(`QuerySpec`, `PagingPolicy`)
7. 테스트: 파서 단위(실측 샘플·빈 페이지·오류), 실측 전체를 시드 위에 반영하는 통합 테스트(연결/검토/신규 수치 확인, 재동기화 unchanged)

동기화 서비스·화면·저장소는 바꾸지 않는다.

---

## 3. 인증키

| 순서 | 위치 | 예 |
| --- | --- | --- |
| 1 | 출처별 환경변수 | `RSIS_DATAGO_BUSAN_EXEMPLARY_KEY` |
| 2 | 출처별 `SYS_PROPS` | `admin.data.api.busan-exemplary.token` |
| 3 | 공통 환경변수 | `ODCLOUD_API_KEY` |
| 4 | 공통 `SYS_PROPS` | `admin.data.api.datago.token` |

- 공공데이터포털 계정의 일반 인증키(Decoding) 하나로 모든 출처가 동작한다. 출처별 키는 계정·승인 범위가 다를 때만 넣는다.
- 관리 화면은 공통 키 1행 + 출처별 "개별 인증키 (선택)" 행이며, 각 출처에 적용 단계만 표시한다(값은 마스킹).
- 키 행은 저장할 때 만들어지므로 새 출처를 위해 마이그레이션을 추가할 필요가 없다.

---

## 4. 남은 출처 상세 (미실측 — 활용신청 후 실측으로 확정)

### 4-1. 착한가격업소 `15004512` → `BUSAN_GOOD_PRICE`

- 호스트·경로(포털 명세): `https://apis.data.go.kr/6260000/GoodPriceStoreService` + `getGoodPriceStore`, 자동승인·일 10,000건
- `QuerySpec.DATAGO`, `PagingPolicy(100, 10_000, ?)` — 고유 키(`idx`) 유일성을 실측으로 확인해 중복 정책 결정
- 실측 확인: 응답 루트(`getGoodPriceStore.*` 또는 `response.body.items.item[]`), `cn`(업소구분) 값 목록, `imgFile1` URL 형식(절대·상대), 좌표 제공 여부
- 매핑 초안: `idx` → 외부 키, `sj` → 상호, `adres` → 도로명/지번(도로명 패턴으로 판별), `tel`, `bsnTime` → 영업시간, `intrcn`(+`parkngAt`) → 소개, `imgFile1` → 이미지(HTTPS만), `creatDt` → 기준일
- **비외식 업종(이미용·목욕·세탁·숙박 등)은 파서에서 걸러 `skipped`로 센다.** 외식업은 `cn` 원문 → `FoodType`, 불명확하면 `FoodTypeClassifier`
- 우선순위 반영: `BUSINESS_HOURS`는 착한가격을 맨 앞, `IMAGE_URL`·`DESCRIPTION`은 부산맛집 다음

### 4-2. 착한가격업소 메뉴 `15145474` → `BUSAN_GOOD_PRICE_MENU` (선택)

- `https://apis.data.go.kr/6260000/BsGoodpriceService/getBsGoodprice`, 응답 `bsshNm`·`itemNm`·`menuPrc`·`crtDt`
- 매장을 만들지 않는 **별도 보강 흐름**이다(`STORE` 대상 카탈로그 반영과 다르므로 `PublicDataProvider`와 별개 유스케이스로 둔다).
  `is_good_price` 매장 중 정규화 상호가 유일하게 일치하는 곳에만, 같은 `(store_id, 정규화 메뉴명)`이 없을 때 `MENU_ITEM` 추가. `menuPrc`는 숫자만 남겨 파싱, 실패 시 건너뜀
- 관리자가 등록·수정한 메뉴는 덮어쓰지 않는다

### 4-3. 아동급식카드 가맹점 `15102055` → `BUSAN_KIDS_CARD`

- 호스트 `api.odcloud.kr`(이미 허용 목록에 있음), 기본 경로 `api/15102055/v1/uddi:24e48502-f670-43bb-a236-aff75635dc3b`
- 연간 갱신 때 `uddi`가 바뀔 수 있다 → `DatagoProvider`에 경로 공급자(`Supplier<String>`)를 받는 생성자를 추가하고,
  `SYS_PROPS` `system.data.api.busan-kids-card.uddi`가 있으면 그 값을 쓴다(없으면 코드 기본값). 새 키 기본값을 넣을 때만 V6 마이그레이션
- `QuerySpec.ODCLOUD`, `PagingPolicy(1000, 50_000, true)` (34,685건 → 약 35회)
- 응답: `page`·`perPage`·`totalCount`·`currentCount`·`data[]`. 파서는 `page`/`perPage`를 `ImportedStorePage`의 `pageNo`/`numOfRows`로 옮긴다
- **오류 분류 재정의**: odcloud는 HTTP 400/401/500 + `{"code":-4,"msg":"..."}` 형태 → 파서가 `SERVICE` 오류로 던지고 `classify`에서 `-4` 등을 `UNREGISTERED_KEY` 등으로 매핑
- 외부 키: 고유 ID 없음 → `정규화 가맹점명 | 구·군 | 도로명·건물번호(없으면 지번)` 해시(모범음식점과 같은 규칙)
- 좌표: `위도`/`경도` 문자열 → 부산 범위 검증
- 편의점·마트·약국 등 비음식점은 파서에서 걸러 `skipped`. 실측 `업종` 분포로 허용/제외 목록 확정
- **`ENRICH_EXISTING_ONLY`**: 기존 매장과 매칭된 곳만 배지를 켜고 나머지는 건너뛴다(`skipped`) — 썸네일 없는 3만여 곳이 탐색 목록에 들어오지 않게
- 규모 점검: 3.4만 건을 한 트랜잭션·한 리스트로 처리할 때 시간·메모리 측정. 느리면 `CatalogImportService.apply`를 구간 커밋으로 나누는 방안 검토(트랜잭션 경계 변경이므로 별도 설계)

### 4-4. 행정안전부 일반음식점 `15154916` → `MOIS_GENERAL_RESTAURANT` (2순위)

- 목적: 공식 인허가 영업상태로 `STORE.business_status` 채우기(현재 기본값 `UNKNOWN`, 탐색 필터는 "폐업 매장 제외")
- 실측 확인: 오퍼레이션 경로·호스트, 부산 시군구 필터 파라미터(해운대구 1곳으로 소량 확인 후 확장), 관리번호(`MGTNO` 등)·영업상태 코드·좌표계(TM이면 좌표 미사용)
- 확장: `ImportedStoreRecord`에 `Optional<BusinessStatus>` 추가, `StoreField.BUSINESS_STATUS` 추가(우선순위: MOIS만), `ENRICH_EXISTING_ONLY`
- 폐업 확인 매장은 탐색에서 자동으로 빠진다. 폐업 처리 자체(숨김)는 관리자 판단으로 남긴다

---

## 5. 남은 과제 (출처와 무관)

| 과제 | 내용 |
| --- | --- |
| ~~출처 병합 검토 UI~~ ✅ | 데이터 동기화 화면의 "출처 병합 검토" 섹션(`SourceMergeReviewService` · `MergeReviewController` · `Widget/SourceMergeCard`). 후보는 열 때마다 `StoreMatcher`로 다시 계산, 같은 매장으로 연결/별도 매장으로 유지(보강 전용 출처는 `REJECTED_MERGE`)/방금 한 연결 해제. 연결 해제는 배지만 재계산하고, 연결 때 빈 칸에 채운 값은 되돌리지 않는다. 미리보기: `.\gradlew.bat syncGallery` |
| 관리자 매장 병합 | 중복 매장 둘을 하나로: 출처 레코드·메뉴·리뷰·즐겨찾기 `store_id` 이동 후 한쪽 `deleted_at`. 도메인 간 물리 FK가 없으므로 한 트랜잭션에서 애플리케이션이 이동 |
| `SYNC_RUN` 카운트 | 컬럼이 4개라 연결은 "갱신", 검토 대기·건너뜀은 "변경 없음"에 합산 중. 구분해 보여 주려면 V6에 `linked_count`·`pending_count`·`skipped_count` 추가 |
| 수집에서 빠진 레코드 | 성공한 전체 수집에서 확인되지 않은 같은 출처의 레코드만 `source_status = 'MISSING'`으로 표시한다. 재수집되면 표시를 지우며 매장 연결·영업 상태와 마지막 확인 날짜는 누락 처리 시 유지한다. |
| 실측 회귀 | 출처별 전체 실측 샘플을 시드 위에 반영하는 통합 테스트를 유지해, 매칭 규칙을 바꿀 때 연결/검토/신규 수치 변화를 확인 |

---

## 6. 검증 기준

- 기본 테스트는 네트워크 없이 통과한다: 파서 단위(실측 샘플), `DatagoProviderTest`(MockWebServer: 쿼리 이름·인코딩·HTTP 상태·리다이렉트·호스트 검증), 동기화 서비스(가짜 출처: 출처별 독립 실행·중복 실행 차단·`skipped`·중복 키 정책), 실측 전체 반영 통합 테스트
- 실제 API 호출은 키가 있는 환경에서 수동으로 확인한다. 응답 샘플을 저장할 때 인증키·쿼리스트링이 들어가지 않았는지 확인한다
- 출처를 추가한 뒤 `.\gradlew.bat test`, 의존성·리소스가 바뀌면 `.\gradlew.bat build` 또는 `shadowJar`
