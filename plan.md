# Restaurant Information System · refactor-v2

## 목표와 범위

기존 앱의 음식점 탐색, 메뉴·리뷰, 계정, 관리 기능을 사용 가능한 Swing 데스크톱 앱으로 재구성한다. 화면과 패키지는 처음부터 다시 설계해도 된다. 기존 코드는 동작과 데이터 계약을 확인하는 참고 자료로 사용하고, 출시 전에 각 기능의 새 흐름을 검증한다.

완성된 앱은 Java 17이 설치된 환경에서 Fat JAR 한 개로 실행한다. 첫 실행에는 사용자 홈에 데이터베이스를 만들고, API 키 없이도 화면을 열 수 있게 한다. 동기화한 음식점은 오프라인에서도 검색할 수 있고, 상세 화면에서 데이터 출처와 최근 갱신 결과를 확인할 수 있어야 한다.

### 현재 코드에서 확인한 문제

- 음식점 목록 생성자와 상세 화면이 동기 HTTP 요청을 수행한다. 목록 셀 렌더러가 재도색 중 원격 이미지를 읽고 크기를 조정한다.
- 화면마다 창을 만들며, 상세에서 뒤로 갈 때 목록을 새로 생성한다. 검색과 스크롤 상태가 이 흐름에 묶여 있다. 로딩에도 별도 창을 사용한다.
- 여러 폼이 절대 좌표와 개별 색상에 의존한다. 창 크기, 글꼴, Windows 화면 배율이 바뀌는 경우를 검증해야 한다.
- 기존 음식점 조회 API를 공공데이터 REST 연동으로 교체한다. 계정·메뉴·리뷰 API의 가용성과 데이터 계약은 구현 초기에 별도로 확인한다.
- Windows의 기본 문자 인코딩에 따라 한글 소스 컴파일 진단이 발생한다. 현재 확인한 Gradle 빌드에는 실행된 자동 테스트가 없다.

## 1. 앱 구조와 서비스 DI

Gradle 단일 프로젝트를 출발점으로 삼는다. Java 17 툴체인과 Java 소스 UTF-8 인코딩을 빌드에 명시한다. 새 패키지와 진입점을 만들고 필요에 따라 Java/Kotlin 코드를 재사용한다. 아래 경로는 책임을 설명하는 예시다.

| 영역 | 책임 |
| --- | --- |
| `bootstrap` | 설정, 서비스, 저장소, 작업 실행기, 테마, 최초 화면을 생성자 DI로 조립하고 종료 순서를 관리한다. |
| `domain` | 음식점, 영업 상태, 메뉴, 리뷰와 출처 연결에 필요한 모델과 규칙을 정의한다. |
| `application` | 검색, 상세, 동기화, 계정 및 관리 작업을 제공한다. 외부 연동 지점은 저장소와 데이터 제공자 인터페이스로 표현한다. |
| `infrastructure` | Jakarta Persistence/Hibernate/H2 저장소, Retrofit/OkHttp 클라이언트, 이미지 캐시를 구현한다. |
| `ui` | Swing 창, 화면 이동, 화면 상태, 자체 테마와 공통 컴포넌트를 관리한다. |

화면은 화면 모델로 결과를 받는다. Retrofit 응답과 Hibernate 엔티티는 각 어댑터 안에서 변환한다. 데이터 제공자를 추가할 때 기존 검색 화면이나 동기화 흐름의 분기를 늘리지 않도록 제공자 인터페이스에 조회 범위, 페이지 처리, 레코드 식별 방식을 맡긴다. 서비스 단위 테스트에는 가짜 저장소와 데이터 제공자를 주입한다.

### 화면과 작업의 수명

- 메인 `JFrame` 하나에 `CardLayout`을 두고 로그인, 음식점 목록·상세, 계정, 관리, 데이터 설정을 `JPanel`로 전환한다. 화면 이동과 뒤로 가기는 내비게이션이 처리한다.
- 삭제 확인이나 짧은 입력처럼 현재 화면에 종속되는 작업은 소유자가 지정된 `JDialog`로 띄운다. 로딩, 빈 결과, 오류와 재시도는 화면 안에 표시한다.
- 목록에서 상세를 열고 돌아오면 검색어, 필터, 정렬, 선택한 음식점 ID, 스크롤 위치를 복원한다. 기본 목록 요청을 다시 날리지 않고 필요한 변경만 반영한다.
- 레이아웃 매니저로 창 크기 변경을 처리한다. 화면 전환을 반복해도 기존 리스너, 작업 구독, 대화상자가 남지 않도록 정리한다.

| 실행 위치 | 담당 작업 |
| --- | --- |
| Swing EDT | 키·마우스 이벤트 처리, 화면과 목록 모델 갱신 |
| DB 조회 실행기 | 음식점 검색, 상세 조회, 동기화 이력 조회 |
| 네트워크 및 이미지 실행기 | REST 호출, 이미지 다운로드와 디코딩. 이미지 작업의 대기열과 동시 실행 수를 제한한다. |
| DB 쓰기 실행기 | 하나의 쓰기 흐름에서 동기화 결과와 사용자 변경을 짧은 트랜잭션으로 반영 |

검색어가 빠르게 바뀌면 이전 요청을 취소하고 늦게 도착한 응답은 무시한다. 화면 조회는 해당 화면이 떠날 때 정리하고, 공공데이터 동기화는 앱이 소유해 화면을 이동해도 진행률을 다시 확인할 수 있게 한다. 같은 출처와 범위의 동기화는 동시에 한 번만 실행한다. 종료할 때는 신규 요청을 막고 실행기와 HTTP 요청을 정리한 뒤 DB를 닫는다.

### 구독 기반 화면 상태 관리

Zustand처럼 화면이 필요한 상태만 구독하고, Flutter Provider처럼 상태 객체의 수명을 사용 범위에 맞춘다. Java 17의 불변 `record`, 함수형 인터페이스, Swing의 EDT를 이용해 프로젝트 안에 구현한다. 객체 생성과 주입은 `bootstrap`에서 담당한다.

| 상태의 수명 | 예시 |
| --- | --- |
| 앱 실행 동안 | 로그인 사용자 요약과 권한, 출처별 동기화 진행률과 최근 실행 결과 |
| 탐색 흐름 동안 | 검색어, 지역·업종 필터, 정렬, 현재 결과 페이지, 선택한 음식점 ID와 스크롤 위치. 상세로 갔다가 돌아오는 동안 유지한다. |
| 화면 또는 대화상자가 열려 있는 동안 | 상세 조회 상태, 폼 초안과 유효성 결과. 화면을 닫으면 정리한다. |
| 앱 재시작 이후 | 음식점·출처·동기화 이력은 H2에서 다시 읽고, 사용자 설정은 설정 저장소에서 복원한다. |

- 첫 구현은 음식점 탐색에 집중한다. `SearchState`에는 표시할 데이터와 조회 상태를 두고, `SearchController`가 `changeFilters(...)`, `retry()`, `selectStore(...)` 같은 동작을 제공한다. 결과가 있는 상태에서 새 조회가 시작되면 이전 결과를 유지하면서 갱신 중임을 표시한다.
- 화면은 `subscribe(selector, listener)`로 필요한 값만 구독한다. 최초 상태를 받고 선택한 값이 바뀔 때만 다음 알림을 받는다. 구독은 `AutoCloseable`로 돌려주고 화면이 숨겨지거나 닫힐 때 해제한다. 전체 창을 다시 그리는 대신 바뀐 목록 모델이나 상태 패널을 갱신한다.
- 흐름은 **화면 이벤트 → 컨트롤러 → 상태 갱신과 서비스 호출 → 다음 상태 → 화면 반영**이다. 상태 갱신과 구독 알림은 EDT에서 직렬화한다. 백그라운드 조회가 끝나면 `SwingUtilities.invokeLater`로 결과를 전달하고, 요청 ID를 확인한 뒤 최신 요청만 반영한다. 렌더링 중에 입력 값을 프로그램으로 바꿔 같은 조회를 다시 시작하는 경우도 막는다.
- 상태에 Swing 컴포넌트, JPA 엔티티, API 토큰을 넣지 않는다. 이미지 캐시는 앱 서비스가 소유하고, 이미지가 준비됐을 때는 대상 행만 갱신한다. 검색 흐름에서 검증한 구독 패턴을 세션과 동기화 상태에 확대한다.

## 2. 직접 구현하는 테마와 공통 컴포넌트

테마 코드는 프로젝트 소스의 `ui.theme`에 둔다. 공통 컴포넌트는 `ui.components`에서 Swing 기본 위젯을 조합한다. 앱 진입점에서 `UIManager` 기본값을 적용하고, 공통 컴포넌트와 화면은 테마가 제공하는 값을 사용한다.

| 영역 | 첫 구현 |
| --- | --- |
| `AppTheme` | 민트 계열 강조색, 배경·표면·텍스트·테두리·포커스·위험 색상, 한글 글꼴, 글자 크기, 간격 |
| `AppThemeDefaults` | 첫 화면 생성 전 공통 폰트, 기본 색상, 포커스 스타일을 Swing에 적용 |
| 공통 컴포넌트 | 기본·보조·삭제 버튼, 폼 필드와 오류, 헤더, 검색·필터 바, 음식점 행, 상태 배지, 로딩·오류 패널 |
| 확인 화면 | 개발용 미리보기에서 기본·선택·포커스·비활성·오류 상태를 비교 |

음식점 탐색과 상세에 먼저 적용한 뒤 로그인·회원가입, 메뉴·리뷰, 관리자 화면으로 확대한다. 한글 줄바꿈, 키보드 탐색 및 포커스, 100%·150% Windows 배율, 창 크기 변경을 확인한다.

## 3. 목록 성능과 이미지 캐시

음식점 목록은 H2에서 필터와 정렬을 적용해 페이지 단위로 읽는다. 영속 ID를 보조 정렬 키로 사용해 페이지 간 순서를 안정적으로 유지한다. 고정 행 높이의 `JList` 렌더러는 준비된 이름, 주소, 상태, 이미지로만 그린다. 모델 갱신은 EDT에서 묶어서 반영한다.

- **메모리 캐시**는 Java 표준 `LinkedHashMap`의 접근 순서를 이용한 LRU로 시작한다. URL과 렌더링 크기를 키로 쓰고, 디코딩된 이미지의 예상 바이트 수로 상한을 적용한다. 동시 접근을 보호하고 잠금 안에서 I/O를 수행하지 않는다.
- **디스크 캐시**는 기존 OkHttp의 크기 제한 HTTP 캐시로 구성한다. 경로는 `${user.home}/.restaurant-information-system/cache/images/`로 두고 응답의 캐시 정책과 조건부 재검증을 따르게 한다.
- 하나의 `ImageService`를 목록과 상세에 주입한다. 화면에 보이는 행을 우선 처리하고, 같은 URL을 동시에 요청하면 다운로드를 공유한다. 준비가 끝나면 현재 행의 이미지 키를 확인한 뒤 해당 행만 다시 그린다.
- 디스크 캐시가 비어 있거나 이미지를 읽을 수 없으면 기본 이미지를 사용한다. 오프라인에서는 정책상 재사용할 수 있는 캐시를 표시한다. 음식점·출처·동기화 이력은 H2에 저장한다.
- 표준 캐시 API 사용을 실험할 때는 JCache(JSR 107) 제공자를 메모리 캐시 인터페이스에 연결해 동일한 동시성·상한·갱신 테스트로 비교한다.

변경 전후에 같은 테스트 데이터로 목록 첫 표시 시간, 스크롤 중 EDT 응답 지연, 상세에서 돌아올 때 발생한 재조회, 이미지 다운로드 횟수와 캐시 적중률을 기록한다. 느린 이미지 서버와 동기화를 함께 재현할 수 있는 테스트 데이터를 준비한다.

## 4. 영속 데이터와 공공 API

Java SE 환경에서 Jakarta Persistence와 Hibernate를 사용한다. 기본 DB는 `${user.home}/h2/restaurant-information-system.mv.db`이며, 첫 실행에 사용자 홈 아래 `h2` 폴더를 만든다. JDBC URL은 `jdbc:h2:~/h2/restaurant-information-system`이다. 개발·테스트에서 별도 DB 경로를 지정할 수 있게 한다. 잠기거나 쓰기 불가능한 DB는 경로와 오류를 화면에 표시한다.

앱당 `EntityManagerFactory` 한 개를 만들고 작업마다 `EntityManager`를 열고 닫는다. 원격 응답을 기다리는 동안 DB 트랜잭션을 열어 두지 않는다.

### Entity 기반 DDL과 `data.sql` 초기화

- JPA Entity 매핑을 스키마의 기준으로 삼는다. 테이블·컬럼·연관관계·유일성 제약·인덱스는 Entity에 선언한다. 앱 관리 테이블이 없는 새 DB에서는 `hibernate.hbm2ddl.auto=create-only`로 Hibernate가 DDL을 생성하고 적용한다. 기존 DB를 열 때는 `hibernate.hbm2ddl.auto=validate`로 동작한다. 일부 테이블만 생성됐거나 기존 스키마가 모델과 맞지 않으면 오류와 DB 경로를 표시한다. Flyway는 이번 범위에서 보류한다. [Hibernate DDL 동작](https://docs.hibernate.org/orm/7.4/javadocs/org/hibernate/tool/schema/Action.html) · [설정값 목록](https://docs.hibernate.org/orm/7.4/javadocs/constant-values.html#org.hibernate.tool.schema.Action.ACTION_CREATE_ONLY)
- `data.sql`에는 두 공공데이터 출처와 호출 경로처럼 첫 실행에 필요한 기본값을 둔다. Hibernate가 Entity 기반 테이블을 준비한 뒤 앱 초기화 코드가 스크립트를 실행한다. 기존 DB의 초기화 완료 상태도 같은 코드에서 확인한다.
- 초기 데이터 삽입과 초기화 완료 표시는 같은 트랜잭션에서 커밋한다. 실패하면 롤백하고 다음 실행에서 다시 시도한다. 정상적으로 초기화된 DB를 열 때는 기존 데이터를 읽는다. 공공 API 수집 결과, 수정한 기본값, 동기화 이력이 재시작 후에도 유지되는지 테스트한다.

| DB 모델 | 저장할 정보 |
| --- | --- |
| `Store` | 내부 ID, 조회에 사용할 이름·주소·업종·좌표·영업 상태 |
| `DataSource` | 제공 기관, 데이터셋 ID, 포털 상세 링크, API 기본 주소 |
| `SourceEndpoint` | 출처의 오퍼레이션 코드, HTTP 메서드, 상대 경로 |
| `StoreSourceRecord` | 음식점과 출처 레코드의 연결, 출처별 레코드 키, 출처 수정 시각(제공 시), 수집 시각, 변경 감지용 해시와 출처별 값 |
| `SyncRun` | 호출한 엔드포인트, 실행 당시의 쿼리 없는 요청 URL, 조회 범위, 시작·종료 시각, 결과, 추가·수정·변경 없음·실패 건수 및 오류 |
| `SyncChange` | 동기화 실행 중 변경된 출처 레코드, 당시 연결된 음식점, 변경 유형과 필드별 이전·이후 값 |
| `SyncCheckpoint` | 증분 조회 엔드포인트와 범위의 마지막 성공 위치 |

### 카탈로그와 동기화 ERD

```mermaid
erDiagram
    STORE o|--o{ STORE_SOURCE_RECORD : "연결"
    DATA_SOURCE ||--o{ STORE_SOURCE_RECORD : "제공"
    DATA_SOURCE ||--o{ SOURCE_ENDPOINT : "호출 기능"
    SOURCE_ENDPOINT ||--o{ SYNC_RUN : "실행"
    SOURCE_ENDPOINT ||--o{ SYNC_CHECKPOINT : "조회 범위별 위치"
    SYNC_RUN ||--o{ SYNC_CHANGE : "변경 기록"
    STORE_SOURCE_RECORD ||--o{ SYNC_CHANGE : "변경 대상"
    STORE o|--o{ SYNC_CHANGE : "변경 당시 연결"

    STORE {
        bigint id PK
        string name
        string normalized_name
        string road_address
        string district_code
        string category_code
        string business_status
        string phone
        decimal latitude
        decimal longitude
        string image_url
        timestamp updated_at
    }
    DATA_SOURCE {
        bigint id PK
        string source_code UK
        string provider_name
        string dataset_id
        string catalog_url
        string api_base_url
    }
    SOURCE_ENDPOINT {
        bigint id PK
        bigint data_source_id FK
        string operation_code
        string http_method
        string relative_path
    }
    STORE_SOURCE_RECORD {
        bigint id PK
        bigint store_id FK
        bigint data_source_id FK
        string external_key
        string match_status
        string source_status
        timestamp source_updated_at
        timestamp last_seen_at
        string content_hash
        text normalized_payload
    }
    SYNC_RUN {
        bigint id PK
        bigint source_endpoint_id FK
        string request_url
        string scope_key
        string status
        timestamp started_at
        timestamp finished_at
        int inserted_count
        int updated_count
        int unchanged_count
        int failed_count
        string error_code
    }
    SYNC_CHANGE {
        bigint id PK
        bigint sync_run_id FK
        bigint source_record_id FK
        bigint store_id FK
        string change_type
        text field_diff
    }
    SYNC_CHECKPOINT {
        bigint source_endpoint_id PK, FK
        string scope_key PK
        string cursor_value
        timestamp updated_at
    }
```

- **검색 기준**은 `STORE`다. 앱 내부 ID를 고정하고, 외부 레코드는 `STORE_SOURCE_RECORD`의 `UNIQUE(data_source_id, external_key)`로 식별한다. 첫 출처의 키는 부산맛집정보의 `UC_SEQ`다. 출처 간 일치가 불확실하면 `store_id`를 비워 두고 검토 대기로 남긴다. 변경 이력의 `store_id`도 당시 미연결 상태였다면 비어 있을 수 있다.
- **대표 값과 출처 값**을 각각 유지한다. 예를 들어 부산맛집의 사진·소개와 인허가 데이터의 주소·영업 상태를 출처별로 보관하고, 정해진 우선순위에 따라 `STORE`의 검색용 값을 갱신한다. 시군구 코드는 정규화하고, 좌표는 위·경도 쌍으로 변환한 경우에만 저장한다.
- **동기화 요약과 변경 상세**를 각각 조회할 수 있게 한다. `SYNC_RUN`은 실패·취소도 기록하고, `SYNC_CHANGE`는 추가·수정·연결 변경 등 실제 변경된 레코드에만 남긴다. 출처 값, 음식점 반영, 변경 이력, 체크포인트는 같은 커밋 단위에 포함한다. 실패한 커밋을 되돌린 뒤 실행의 실패 상태를 기록한다. 이미 연결된 레코드는 후속 동기화에 없더라도 이력을 보존한다.
- `SOURCE_ENDPOINT`에는 `UNIQUE(data_source_id, operation_code)`를 적용한다. 동일 데이터셋의 목록 조회와 이력 조회는 각각의 오퍼레이션으로 관리한다. 증분 체크포인트는 엔드포인트와 조회 범위의 조합으로 식별한다.
- 첫 인덱스 후보는 `STORE(district_code, category_code, normalized_name, id)`, `STORE_SOURCE_RECORD(store_id)`, `SYNC_RUN(source_endpoint_id, scope_key, started_at)`, `SYNC_CHANGE(store_id, sync_run_id)`다. 실제 필터 조합과 정렬로 실행 계획을 확인한다.

### 메뉴·리뷰·관리 권한 ERD

아래는 로컬에서 제공할 기능의 후보 모델이다. 기존 서버가 계속 담당하는 메뉴·리뷰·계정은 서버가 원본이며, 이 모델의 적용 범위는 API 계약을 확인한 뒤 확정한다.

```mermaid
erDiagram
    STORE ||--o{ MENU_ITEM : "메뉴"
    STORE ||--o{ REVIEW : "리뷰"
    APP_USER ||--o{ REVIEW : "작성"
    STORE ||--o{ STORE_MANAGER : "관리 대상"
    APP_USER ||--o{ STORE_MANAGER : "관리 권한"
    STORE ||--o{ STORE_OVERRIDE : "관리자 수정"
    APP_USER ||--o{ STORE_OVERRIDE : "수정자"

    APP_USER {
        bigint id PK
        string display_name
        string role
    }
    MENU_ITEM {
        bigint id PK
        bigint store_id FK
        string name
        bigint price_krw
        string image_url
    }
    REVIEW {
        bigint id PK
        bigint store_id FK
        bigint author_id FK
        string title
        text body
        int rating
        timestamp created_at
        timestamp updated_at
    }
    STORE_MANAGER {
        bigint store_id PK, FK
        bigint user_id PK, FK
    }
    STORE_OVERRIDE {
        bigint store_id PK, FK
        string field_name PK
        text field_value
        bigint updated_by FK
        timestamp updated_at
    }
```

메뉴와 리뷰는 내부 음식점 ID를 참조한다. 수정 가능한 음식점 필드는 허용 목록으로 검증하고 `STORE_OVERRIDE`에 기록한다. 예를 들어 관리자가 표시할 영업시간을 수정해도 다음 공공데이터 동기화가 이를 덮어쓰지 않는다. 공적 인허가 상태는 출처에 근거해 표시한다. 외부 계정 ID와 리뷰 작성자 ID의 계약은 별도로 확인하며, 사용자 이름으로 계정을 자동 연결하지 않는다.

첫 Entity 집합에는 카탈로그와 동기화 모델을 포함한다. 메뉴·리뷰·관리 Entity는 해당 기능을 이관할 때 추가하고, 기존 개발 DB를 유지해야 하는 시점에 별도 변경 절차를 정한다.

### 연동 대상

1. **부산맛집정보 서비스(15063472)**로 국문 추천 업소 카탈로그를 만든다. JSON을 페이지로 조회하고 `totalCount`와 응답 결과 코드를 확인한다. `UC_SEQ`를 출처 레코드 키로 쓰고 이름·주소·좌표·이미지를 매핑한다. [공공데이터포털 공식 명세](https://www.data.go.kr/data/15063472/openapi.do)
2. **부산광역시 구군 모범음식점 현황(15034029)**을 붙여 같은 음식점에 두 출처를 연결한다. 제공 키 유무를 먼저 확인하고, 공통 ID가 없으면 정규화한 상호·주소·전화번호의 일치 여부를 평가한다. 애매한 경우에는 병합 후보로 남긴다. [공공데이터포털 공식 명세](https://www.data.go.kr/data/15034029/openapi.do)
3. **행정안전부 일반음식점 조회서비스(15154916)**로 범위를 넓힐 때는 부산 한 구에서 먼저 검증한다. `/info`와 `/history`의 지역 필터, 고유 키, 이력 조회 조건, 좌표계와 공개 범위를 실제 응답으로 확인한다. 위생등급·안심식당·착한가격업소는 검증된 제공자 인터페이스로 추가할 수 있다. [공공데이터포털 공식 명세](https://www.data.go.kr/data/15154916/openapi.do)

### 개발계정과 REST 응답 실측

2026-11-27 공공데이터포털에서 일반 인증키 재발급 기록을 확인했다. 같은 재발급 키를 사용한 두 공식 REST 요청의 JSON 응답에서 성공 코드 `00`을 확인했다. 아래 건수는 검증 당시 응답의 `totalCount` 값이다.

| 데이터셋 | 개발계정 | 요청 경로 및 실측 |
| --- | --- | --- |
| 부산맛집정보(15063472) | 기존 승인 유지. 만료 예정일 2027-02-12 | `GET /6260000/FoodService/getFoodKr`. JSON, 페이지 2, 2건 요청에 2건 반환. 전체 539건. |
| 구군 모범음식점(15034029) | 만료된 개발계정에 변경신청을 제출해 승인 확인. 만료 예정일 2028-11-27 | `GET /6260000/BusanTblFnrstrnStusService/getTblFnrstrnStusInfo`. 상호 필터 없이 JSON, 페이지 1, 2건 요청에 2건 반환. 전체 268건. |

모범음식점 변경신청의 목적은 앱개발이며, 개인 학습용 Java Swing 토이 프로젝트에서 부산 모범음식점 데이터를 로컬 H2에 저장해 음식점 검색·상세에 지정 정보와 데이터 출처를 표시한다고 기재했다. 행정안전부 일반음식점 조회서비스는 카탈로그 범위를 넓힐 때 별도로 신청하고 검증한다.

- **부산맛집정보**는 `getFoodKr.header.code`, `getFoodKr.totalCount`, `getFoodKr.item[]` 구조다. 실측에서 페이지 값, `UC_SEQ`, `LAT`, `LNG`는 JSON 숫자였다. 음식점 이름은 `PLACE`와 `MAIN_TITLE`의 의미를 구분해 매핑하고, `ADDR1`, `GUGUN_NM`, `RPRSNTV_MENU`, `MAIN_IMG_THUMB`를 사용한다. 확인한 썸네일 URL의 호스트는 `www.visitbusan.net`이었다.
- **구군 모범음식점**은 `response.header.resultCode`, `response.body.totalCount`, `response.body.items.item[]` 구조다. 실측에서 페이지 값과 `lat`, `lng`는 문자열이었고, 응답 항목에는 별도의 레코드 ID가 없었다. `bsnsNm`, `addrRoad` 또는 `addrJibun`, `tel`을 정규화한 조합의 중복과 변경 가능성을 전체 조회에서 확인한 뒤 출처별 식별 규칙을 정한다. `specDate`와 `ovrdDate`는 지정 관련 날짜이며, 샘플의 `dataDay`는 2025-12-05였다. 화면에는 데이터 기준일과 앱의 수집 시각을 구분해 표시한다.
- **어댑터 검증**은 출처별 응답 모델로 수행한다. 두 형식의 성공 JSON을 바탕으로 테스트 데이터를 구성하고, 빈 페이지, 좌표 누락, 오류 응답을 추가로 검증한다. 검증 요청 URL과 로그에는 인증키 쿼리 값을 기록하지 않는다.

### 공통 파서 계약과 API별 구현체

Java 인터페이스 이름은 `DatagoResponseParser`로 둔다. 파서는 응답 본문을 읽어 코드와 구조를 검증하고, 결과를 공통 페이지 모델로 변환한다. 파서 단위 테스트는 실제 HTTP나 H2 연결 없이 응답 샘플만 사용한다.

```java
public interface DatagoResponseParser {
    ImportedStorePage parse(String responseBody);
}
```

`ImportedStorePage`에는 페이지 번호, 요청당 건수, 전체 건수, 정규화된 음식점 레코드를 담는다. 실패 응답은 원격 결과 코드가 있는 파싱 오류로 전달하고, 성공한 빈 페이지와 구분한다.

| 오퍼레이션 코드 | 파서 | 응답 처리 |
| --- | --- | --- |
| `BUSAN_FOOD_KR` | `BusanFoodResponseParser` | `getFoodKr.header.code`와 `getFoodKr.item[]`을 읽고, `UC_SEQ`를 레코드 키로 매핑한다. |
| `BUSAN_EXEMPLARY_LIST` | `BusanExemplaryResponseParser` | `response.header.resultCode`와 `response.body.items.item[]`을 읽고, 문자열 건수·좌표를 변환한다. 출처가 제공하는 ID가 없으므로 앞서 정의한 식별 규칙을 검증한 뒤 키를 생성한다. |

공통 HTTP 클라이언트는 URL 조립, 인증키 주입, 타임아웃, HTTP 상태 처리를 담당한다. API별 어댑터는 지원하는 요청 변수와 파서를 제공한다. `bootstrap`에서 출처 코드와 오퍼레이션 코드로 어댑터를 등록하면, 동기화 서비스는 동일한 흐름으로 페이지를 수집하고 H2에 반영할 수 있다. 공통 모델에는 각 API의 JSON 경로를 노출하지 않는다.

### API URL 저장

최초 H2 초기화의 `data.sql`에 승인된 두 출처와 확인한 호출 경로를 기본 데이터로 넣는다. `DATA_SOURCE.catalog_url`은 출처를 표시할 때 사용하는 포털 문서 링크다. `DATA_SOURCE.api_base_url`과 `SOURCE_ENDPOINT.relative_path`를 합쳐 실제 호출 주소를 만든다.

| 오퍼레이션 코드 | API 기본 주소 | 상대 경로 |
| --- | --- | --- |
| `BUSAN_FOOD_KR` | `https://apis.data.go.kr/6260000/FoodService` | `/getFoodKr` |
| `BUSAN_EXEMPLARY_LIST` | `https://apis.data.go.kr/6260000/BusanTblFnrstrnStusService` | `/getTblFnrstrnStusInfo` |

호출 전에 기본 주소의 HTTPS 호스트가 공식 게이트웨이인지 확인한다. 인증키와 페이지·검색 조건은 요청을 보낼 때 붙이고, 실행 이력의 `request_url`에는 쿼리를 제거한 주소를 남긴다. 이후 API 경로가 변경돼도 지난 실행에서 호출한 주소를 이력에서 확인할 수 있다.

### 갱신 규칙

- 첫 버전은 출처별 **지금 동기화**와 **동기화 이력**을 제공한다. 요청 제한, 타임아웃, 일시적인 네트워크 오류와 인증 오류를 구분한다. API 키는 로컬 설정으로 주입하고 저장소, 로그, 동기화 이력에 남기지 않는다.
- 목록형 API는 전체 페이지의 응답을 검증한 뒤 한 번에 반영한다. 조회에 실패하면 기존 카탈로그를 유지한다. 증분 API의 마지막 성공 위치는 해당 데이터 변경과 같은 트랜잭션에서 커밋한다.
- 출처의 안정적인 레코드 키에는 출처 ID와 함께 유일성 제약을 둔다. 키가 제공되지 않는 데이터셋은 식별 규칙을 검증한 뒤 사용한다. 동일한 입력을 다시 받아도 중복 없이 처리하고 변경된 값만 갱신한다.
- 인허가 출처가 명시한 영업 상태를 우선한다. 출처에서 한 항목이 누락되면 해당 출처의 검증 상태를 기록하고, 누락만으로 폐업을 판단하지 않는다. 상세 화면에는 출처별 값과 최근 확인 시각을 표시한다.
- SLF4J와 Logback으로 동기화 실행 ID, 제공자, 처리 건수, 소요 시간, 실패 원인을 기록한다. 로그는 화면에 표시하는 실행 이력과 연결할 수 있게 한다.

### 음식점 상세의 카카오 지도

기존 네이버 정적 지도 창(`ViewMap`, `NaverMapAPI`)은 음식점 상세 패널 안의 카카오 지도 탭으로 이관한다. 상세 화면에서 보유한 위도·경도로 중심과 마커를 설정한다. 기존 지도 호출 경로는 새 지도 패널의 검증을 끝낸 뒤 정리한다. [카카오 지도 Web SDK 가이드](https://apis.map.kakao.com/web/guide/)

- **화면과 스레드** — Swing EDT에서 `JFXPanel`을 연결하고, JavaFX 스레드에서 `WebView`와 지도 JavaScript를 실행한다. 지도 탭을 처음 열 때 초기화하고, 음식점 선택이 바뀌면 현재 좌표와 마커를 갱신한다. 화면에서 나갈 때 로딩과 구독을 정리하고, 앱 종료 시 웹뷰와 로컬 서버를 순서대로 종료한다. [OpenJFX Swing 연동](https://openjfx.io/javadoc/21/javafx.swing/javafx/embed/swing/JFXPanel.html) · [WebEngine 스레딩](https://openjfx.io/javadoc/21/javafx.web/javafx/scene/web/WebEngine.html)
- **로컬 주소와 키** — JDK의 `HttpServer`를 루프백에만 바인딩해 JAR에 포함된 지도 HTML을 제공한다. JavaScript 키에 앱이 사용하는 고정 주소와 포트(예: `http://localhost:18765`)를 등록하고, 키는 로컬 설정으로 전달한다. DB의 출처 정보와 실행 로그에는 키를 남기지 않는다.
- **무료 쿼터** — 2026-11-27 확인 기준으로 카카오맵을 첫 번째로 활성화한 앱에 개발자 계정의 무료 쿼터가 적용되며, Web SDK의 일간 한도는 30만 건이다. 실제 사용할 앱에서 무료 쿼터 배지를 확인한다. 키 미설정, 쿼터 소진, 네트워크 실패, 포트 충돌 또는 좌표 누락 시 이유와 주소를 표시한다. 좌표가 있으면 기본 브라우저에서 지도 열기도 제공한다. [카카오맵 이용 정책](https://developers.kakao.com/docs/ko/kakaomap/common) · [쿼터](https://developers.kakao.com/docs/ko/getting-started/quota)
- **실측과 남은 검증** — Windows의 임시 Swing 창에서 Java 17과 JavaFX 21.0.13으로 카카오 공식 예제의 지도 타일 로드에 성공했다. 루프백 HTML을 로드하고 Java에서 JavaScript 함수에 좌표를 전달하는 것도 확인했다. 실제 앱의 JavaScript 키로 등록 도메인에서 지도·마커·확대를 확인하고, Windows 네이티브 모듈을 포함한 Fat JAR에서 지도 탭의 열기·닫기·재열기를 검증한다. [카카오 공개 검증 예제](https://apis.map.kakao.com/web/sample/basicMap/)

## 5. 라이브러리 최종 후보

선정 기준은 Java 17, Windows와 CI의 동일한 빌드, 기존 Java/Kotlin 소스의 호환성, JAR 단독 실행, 실제 응답과 파일 DB의 검증 가능성이다. 첫 빌드 기반은 Gradle 9.9.2와 Kotlin 2.4.21이다. 실제 적용 버전은 `gradle/libs.versions.toml`과 의존성 잠금 파일에서 관리한다.

### 상태·UI·이미지

| 영역 | 우선 후보 | 대안과 전환 조건 |
| --- | --- | --- |
| 화면 상태와 DI | Java 17 `record`, 화면별 상태 저장소와 선택 구독, `AutoCloseable`, 생성자 DI | Java `Flow`나 RxJava 3는 여러 이벤트 스트림의 합성·취소가 반복되어 현재 구조보다 단순해지는 경우 비교한다. |
| 비동기 작업 | Java `ThreadPoolExecutor`와 크기가 제한된 큐, 필요에 따라 `CompletableFuture`, Swing EDT | Kotlin을 주 구현 언어로 유지하기로 결정하면 Coroutines와 Swing 디스패처를 재검토한다. 첫 탐색 흐름은 실행기와 구독 해제 규칙을 한 가지 방식으로 검증한다. |
| 테마와 컴포넌트 | Swing, `UIManager`, Java2D와 프로젝트의 `ui.theme`, `ui.components` | 복잡한 폼에서 기존 레이아웃 매니저로 제약 관리가 반복되면 MigLayout을 검토한다. |
| 상세 지도 | JavaFX 21 계열의 `javafx-swing`·`javafx-web`과 카카오 지도 Web SDK | Windows용 네이티브 라이브러리와 Fat JAR를 먼저 검증한다. [JavaFX Fat JAR 안내](https://openjfx.io/openjfx-docs/modular.html) |
| 아이콘 | Lucide 원본 SVG + `com.github.weisj:jsvg:2.2.0` | 복잡한 SVG 변환이 실제로 필요해지면 Apache Batik을 비교한다. 제한된 고정 아이콘만 필요한 경우 다중 해상도 PNG도 가능하다. [Lucide SVG 원본](https://github.com/lucide-icons/lucide/tree/main/icons) · [JSVG](https://github.com/weisJ/jsvg) · [Apache Batik](https://xmlgraphics.apache.org/batik/) |
| 이미지 메모리 캐시 | Java `LinkedHashMap` 접근 순서 LRU + `ImageIO` 디코딩 | 동시 적재, 바이트 가중 퇴출, 만료 정책이 커지면 Caffeine 3.3.1을 비교한다. JSR 107을 검증할 경우 Caffeine JCache 제공자를 같은 캐시 테스트에 연결한다. [Java LRU 문서](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/util/LinkedHashMap.html) · [Caffeine](https://github.com/ben-manes/caffeine) |
| 이미지 디스크 캐시 | OkHttp `Cache`. 이미지 요청 전용 디렉터리와 크기 제한을 적용한다. | 별도 파일 캐시는 HTTP 캐시 정책으로 충족할 수 없는 오프라인 이미지 요구가 확인되면 검토한다. [OkHttp 캐시 구현](https://github.com/square/okhttp/blob/parent-4.12.0/okhttp/src/main/kotlin/okhttp3/Cache.kt) |

Lucide 아이콘은 필요한 SVG만 릴리스에서 골라 `src/main/resources/icons/lucide`에 넣고, 원본 릴리스 정보와 ISC·Feather MIT 공지문을 배포물에 포함한다. `AppIcons`가 `Icon`을 반환하고, 아이콘 색상과 크기는 자체 테마에서 가져온다. 첫 세트는 검색, 필터, 뒤로 가기, 새로고침, 지도 핀, 경고로 정한다. SVG는 리소스에서 읽어 재사용하고, 버튼은 접근 가능한 이름을 갖는다. [Lucide 라이선스 원문](https://github.com/lucide-icons/lucide/blob/main/LICENSE)

### DB·REST·설정

| 영역 | 우선 후보 | 대안과 전환 조건 |
| --- | --- | --- |
| ORM과 접근 표준 | Jakarta Persistence 3.2 + `org.hibernate.orm:hibernate-core:7.4.17.Final`. Java SE의 `RESOURCE_LOCAL`로 시작한다. | EclipseLink는 Hibernate 통합에 구체적인 문제가 생길 때 비교한다. JDBC로 작성할 쿼리는 JPA에서 병목이 확인된 경로에 한해 따로 평가한다. [Hibernate 호환 표](https://hibernate.org/orm/releases/) |
| 임베디드 DB | `com.h2database:h2:2.5.250`. 파일 DB로 초기화·재시작·락 처리를 확인한다. | H2 인메모리는 빠른 테스트용이다. 여러 PC가 한 DB를 공유해야 하면 백엔드 구성을 별도로 설계한다. [H2 릴리스](https://github.com/h2database/h2database/releases) · [Hibernate H2 방언](https://docs.hibernate.org/orm/7.4/dialect/) |
| DB 초기화 | JPA Entity 기반 Hibernate DDL 생성 및 검증, 기본값 적재용 `data.sql` | 기존 DB를 여러 앱 버전 사이에 유지해야 하는 요구가 생기면 마이그레이션 도구를 검토한다. |
| HTTP 클라이언트 | Retrofit 3.0.0 + OkHttp 5.5.1. OkHttp BOM으로 관련 모듈을 맞춘다. 기존 Retrofit 서비스는 이관에 재사용한다. | 새 공공 API의 요청 선언이 단순하면 OkHttp 직접 사용도 가능하다. JDK `HttpClient`는 외부 HTTP 의존성을 줄여야 하는 경우 비교한다. [Retrofit–OkHttp 호환 설명](https://github.com/square/retrofit/discussions/4684) · [OkHttp BOM](https://central.sonatype.com/artifact/com.squareup.okhttp3/okhttp-bom) |
| JSON 파싱 | Jackson 2.23.0 BOM, `jackson-databind`, `jackson-module-kotlin`, Retrofit Jackson 변환기를 사용한다. | API별 `DatagoResponseParser`에서는 `JsonNode`로 구조, 성공 코드, 숫자·문자열 변환, 누락 필드를 명시적으로 검증한다. [Jackson 2.23 릴리스](https://github.com/FasterXML/jackson/wiki/Jackson-Release-2.23) · [Kotlin 모듈](https://github.com/FasterXML/jackson-module-kotlin) |
| 설정·인증키 | Java `System.getenv`와 타입이 있는 앱 설정. 사용자 설정 파일이 필요한 경우 Java `Properties`를 사용한다. | IDE 또는 실행 스크립트에서 개발용 환경변수를 주입한다. Fat JAR로 실행할 때 필요한 키 설정 절차를 README에 기록한다. |
| 로깅 | `org.slf4j:slf4j-api:2.0.19` + `ch.qos.logback:logback-classic:1.6.8` 후보. SLF4J 안정 계열과 런타임 제공자 하나를 유지한다. | 기존 로깅 의존성의 전이 버전을 확인하고 Fat JAR에서 로깅을 검증한다. HTTP 로그에는 인증키가 포함된 요청 URL을 출력하지 않는다. [Logback 호환성](https://logback.qos.ch/download.html) |

웹 작업의 초기 범위는 Swing에서 외부 REST를 호출하고 H2를 갱신하는 것이다. 공용 카탈로그나 여러 사용자의 동시 편집이 요구되면 백엔드의 API 계약·DB·인증을 별도 결정한다. 입력 검증은 서비스와 파서에서 시작하며, 여러 폼·DTO가 같은 선언형 제약을 공유해야 할 때 Jakarta Validation과 구현체를 평가한다.

### 테스트·빌드·최종 확정 조건

| 영역 | 우선 후보 | 검증 범위 |
| --- | --- | --- |
| 단위·통합 테스트 | `org.junit:junit-bom:6.1.3`과 Jupiter. 가짜 저장소 및 임시 H2 파일 DB를 사용한다. | Java 17과 Kotlin 2.4로 실행한다. [JUnit 6.1.3](https://docs.junit.org/6.1.3/release-notes.html) |
| HTTP 테스트 | `com.squareup.okhttp3:mockwebserver3`, 선택한 OkHttp 5 BOM과 같은 버전 | 부산 API 두 응답 구조, 느린 응답, 취소, HTTP 429, 응답 본문의 오류 코드, 이미지 조건부 요청을 로컬에서 검증한다. |
| Fat JAR | Gradle `application` + Shadow 9.6.1 | Java 17과 Gradle 9.9.2에서 패키징한다. [Shadow 호환 표](https://gradleup.com/shadow/) · [플러그인 9.6.1](https://plugins.gradle.org/plugin/com.gradleup.shadow/9.6.1) |
| 진단 | JDK의 JFR, Gradle `dependencies`와 `dependencyInsight` | EDT 지연, 메모리 및 캐시를 측정하고, Kotlin 표준 라이브러리·SLF4J·JSON 라이브러리의 중복 버전을 확인한다. |

첫 검증 빌드에서 다음 조합을 함께 확인한다.

1. **DB** — 새 H2 파일에서 Hibernate가 Entity 매핑으로 스키마를 만들고 기본값 적재와 조회를 통과한다. 재실행 시 스키마 검증이 통과하고 초기 데이터가 중복되거나 이미 수정한 값이 덮어써지지 않는지 확인한다. 실행 JAR 안의 `data.sql`, JDBC 드라이버와 JPA 리소스도 확인한다.
2. **HTTP** — Retrofit과 OkHttp가 Java 17 및 Kotlin 2.4에서 함께 빌드되는지 확인한다. 두 실측 JSON과 오류 응답을 파싱하고, 캐시와 요청 취소를 테스트한다.
3. **Swing** — JSVG가 패키징된 Lucide SVG를 100%·150% 배율에서 표시한다. 상태 구독·해제, 이미지 로딩, 창 전환이 EDT 규칙을 지키는지 확인한다.
4. **배포** — 확정 버전을 Gradle 버전 카탈로그와 의존성 잠금 파일에 기록한다. 빈 폴더에서 Fat JAR를 실행하고 H2, API, 로그, 아이콘이 함께 동작하는 조합을 배포 기준으로 삼는다. [Gradle 의존성 잠금](https://docs.gradle.org/current/userguide/dependency_locking.html)

## 6. 기능 이관과 출시 기준

| 단계 | 결과 |
| --- | --- |
| 1. 기준선과 실행 기반 | 기존 화면·기능 목록을 만들고 서버 의존 기능을 실제로 확인한다. UTF-8 빌드, 앱 진입점, 단일 창, 작업 실행기, Fat JAR의 첫 실행을 검증한다. |
| 2. 탐색·목록·상세 | 검색 상태와 선택 구독을 실제 화면에 연결하고 자체 테마와 공통 컴포넌트를 적용한다. H2 검색, 상세와 뒤로 가기, 썸네일 캐시, 음식점 추천, 상세 패널의 카카오 지도와 마커를 연결한다. |
| 3. 첫 공공데이터 동기화 | 부산맛집 데이터를 H2에 수집하고 오프라인 조회, 중복 방지, 출처와 동기화 이력을 검증한다. |
| 4. 계정·메뉴·리뷰·관리 | 로그인·회원가입·계정, 메뉴·리뷰, 관리자 CRUD를 새 화면과 서비스로 이관한다. 기존 서버가 지원하는 기능은 어댑터로 연결하고, 계약이나 서버를 사용할 수 없는 기능은 로컬 또는 새 서버에서 제공할 범위를 결정해 구현한다. |
| 5. 복수 출처와 배포 | 모범음식점 출처를 추가하고 병합 후보, 실패 후 재시도, UI 성능, 완성된 Fat JAR의 실제 실행을 검증한다. |

공공데이터 탐색과 동기화는 기존 계정 서버와 독립적으로 동작하도록 설계한다. 공공데이터 필드, 사용자 리뷰·메뉴, 관리자 수정 내용을 데이터 소유권에 따라 분리해 재동기화가 사용자 작업을 덮어쓰지 않게 한다. 기존 코드의 미구현·주석 처리 기능은 기능 목록에서 찾아 처리 방법을 결정하고, 출시 화면의 각 동작은 실제 저장 또는 명확한 실패 상태를 제공해야 한다.

### Fat JAR

- Gradle `application`과 Shadow 9.6.1을 사용한다. Wrapper 변경 시 Java 17 빌드와 CI를 함께 검증한다.
- `Main-Class`, 런타임 의존성, H2 JDBC·Hibernate·SLF4J 서비스 디스크립터, Entity와 JPA 설정, `data.sql`, 폰트와 이미지를 산출물에 포함한다. 서비스 디스크립터 병합과 중복 리소스 정책을 명시하고 리플렉션으로 로드하는 의존성이 남아 있는지 확인한다. [Shadow Application 연동](https://gradleup.com/shadow/application-plugin/) · [리소스 병합](https://gradleup.com/shadow/configuration/merging/)
- 최종 배포 파일 이름은 `restaurant-information-system-<version>-all.jar`로 정한다. CI에서 테스트하고 실행 JAR를 빌드 산출물로 보관한다.
- 카카오 지도 이관 시 Windows용 JavaFX 네이티브 모듈을 해당 플랫폼용 Fat JAR에 포함하고, 배포 산출물을 플랫폼별로 식별할 수 있게 한다.
- 프로젝트 외부의 빈 폴더에 JAR 한 개를 복사해 Java 17에서 실행한다. IDE와 Gradle 없이 메인 화면이 열리고, 임시 사용자 홈에서 DB가 생성되며, 재시작 후 같은 데이터가 보이는지 확인한다. Windows에서는 JAR 파일 연결이 구성된 환경에서 더블클릭 실행도 확인한다. README에 Java 요구 버전과 실행 명령을 남긴다.

계획된 Windows 빌드와 실행 명령

```powershell
.\gradlew.bat clean test shadowJar
java -jar ".\build\libs\restaurant-information-system-<version>-all.jar"
```

### 출시 확인 목록

JUnit으로 서비스 단위 테스트와 H2 통합 테스트를 실행한다. REST 오류와 느린 이미지 응답은 로컬 HTTP 테스트 서버에서 재현하고, 실제 공공 API 호출은 인증키가 제공된 환경에서 별도로 검증한다.

- [ ] Windows와 CI에서 UTF-8 빌드와 자동 테스트가 통과한다.
- [ ] 깨끗한 사용자 홈에서 Fat JAR 한 개로 메인 화면이 열리고 H2 파일이 생성된다.
- [ ] 최초 실행의 `data.sql` 기본값이 재시작 후에도 남는다. 저장한 데이터와 수정한 기본값이 유지되고, 초기 데이터가 중복으로 삽입되지 않는다.
- [ ] 느린 네트워크와 동기화 중에도 검색·스크롤·클릭·뒤로 가기가 동작한다.
- [ ] 목록에서 상세를 열었다 돌아오면 상태가 복원되고, 반복 전환해도 작업과 리스너가 누적되지 않는다.
- [ ] 검색 A보다 늦게 시작한 검색 B가 먼저 끝나도 B의 결과를 유지한다. 같은 상태의 재발행이나 선택한 값과 무관한 변경은 화면을 갱신하지 않으며, 해제한 구독에는 알림이 도착하지 않는다.
- [ ] 같은 이미지 요청이 합쳐지고, 메모리·디스크 캐시 상한과 오프라인 동작이 검증된다.
- [ ] 동일 데이터 재수집, 실제 변경, 페이지 중간 실패, 재시도, 앱 재시작을 테스트한다. 출처와 갱신 결과가 음식점 상세 및 이력 화면에 표시된다.
- [ ] 두 파서가 각자의 JSON을 공통 페이지 모델로 변환한다. 응답 오류와 빈 페이지를 구분하고, 저장된 API 주소로 요청을 조립해도 인증키가 실행 이력에 남지 않는다.
- [ ] 검색·지도, 계정, 메뉴·리뷰, 관리자 기능의 성공·실패 흐름을 기능 목록과 대조한다.
- [ ] Windows용 Fat JAR의 음식점 상세 패널에서 카카오 지도와 마커를 확인한다. 지도 탭의 반복 전환·종료, 키 미설정 및 네트워크 실패 상태를 검증한다.
- [ ] 키보드 탐색, 한글 줄바꿈, Windows 화면 배율에서 공통 테마와 컴포넌트를 확인한다.
