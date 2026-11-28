# AGENTS.md

이 문서는 `Restaurant-information-system` 저장소에서 작업하는 코딩 에이전트를 위한 핵심 지침과 불변 규칙을 정의한다.
상세 요구사항·API 실측·출시 체크리스트는 [plan.md](./plan.md), 구현 기준 패키지·부트스트랩·스레딩·인터페이스 설계는 [ARCHITECTURE.md](./ARCHITECTURE.md), TO-BE 스키마 원본은 [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)을 참조한다.

---

## 1. 프로젝트 개요 및 현재 상태

- **목표**: 음식점 탐색, 메뉴·리뷰, 계정, 관리 기능을 제공하는 Java 17 기반 Swing 데스크톱 앱(`refactor-v2`)을 단일 Fat JAR로 배포한다.
- **오프라인 우선**: 첫 실행 시 사용자 홈에 로컬 H2 DB를 생성하며, API 키 없이도 앱이 열리고 동기화된 데이터를 오프라인으로 조회할 수 있어야 한다.
- **레거시 코드 취급 (`src/main/java/org/example/**`)**:
  - 기존 MVC/Swing/Retrofit 코드는 기능 범위와 기존 백엔드 계약을 확인하기 위한 참고 자료다.
  - 새 기능과 리팩토링 코드는 `plan.md`의 5계층 구조(`bootstrap`, `domain`, `application`, `infrastructure`, `ui`)로 작성한다.
  - 레거시의 안티패턴(화면별 `JFrame` 생성, 별도 로딩 창, 절대 좌표 배치, EDT 내 동기 HTTP 및 원격 이미지 로딩)을 새 코드에 복제하지 않는다.

---

## 2. 빌드, 테스트, 패키징 명령

- **빌드 기반**: Gradle 9.9.2 Wrapper, Java 17 툴체인, Java 컴파일 인코딩 `UTF-8`, Kotlin 2.4.21, Shadow 9.6.1.
- **CI**: `.github/workflows/gradle-build.yml`이 `ubuntu-latest`와 `windows-latest`에서 모두 `build`를 실행하고 Windows Fat JAR(`build/libs/*-all.jar`)를 업로드한다. OS 종속 경로 구분자나 인코딩에 의존하지 않는다.

```powershell
# Windows (PowerShell)
.\gradlew.bat test
.\gradlew.bat build
.\gradlew.bat clean test shadowJar
java -jar ".\build\libs\restaurant-information-system-2.0.0-SNAPSHOT-all.jar"
```

```bash
# Linux / macOS / CI
./gradlew build
```

### 의존성 및 Lockfile 규칙
- 모든 의존성과 플러그인 버전은 `gradle/libs.versions.toml`에서 관리한다.
- `build.gradle`에 `dependencyLocking { lockAllConfigurations() }`가 활성화되어 있다. 의존성이나 플러그인을 추가·변경한 뒤에는 반드시 아래 명령으로 잠금 파일을 갱신하고 함께 커밋한다(`gradle.lockfile`, `settings-gradle.lockfile` 수동 편집 금지).
  ```powershell
  .\gradlew.bat :dependencies --write-locks
  ```
- `shadowJar`는 `META-INF/services/**` 병합과 `failOnDuplicateEntries = true`가 설정되어 있다. 라이브러리나 리소스를 추가할 때는 `shadowJar` 패키징과 실행 JAR 내 리소스 포함 여부까지 검증한다.

---

## 3. 아키텍처 및 패키지 경계

| 계층 | 책임 |
| --- | --- |
| `bootstrap` | 설정, 서비스, 저장소, 작업 실행기, 테마, 초기 화면을 생성자 DI로 조립하고 종료 순서를 관리 |
| `domain` | 음식점, 영업 상태, 메뉴, 리뷰, 출처 연결에 필요한 도메인 모델과 규칙 |
| `application` | 검색, 상세, 동기화, 계정, 관리 유스케이스 및 저장소·데이터 제공자 포트 인터페이스 |
| `infrastructure` | Jakarta Persistence/Hibernate/H2 저장소, Retrofit/OkHttp 클라이언트, 공공 API 파서, 이미지 캐시 |
| `ui` | 단일 `JFrame`, `CardLayout` 내비게이션, 구독 기반 화면 상태, 자체 테마(`ui.theme`), 공통 컴포넌트(`ui.components`) |

### 경계 불변 규칙
- 객체 조립과 수명 주기 관리는 `bootstrap`에 집중하고 생성자 DI를 사용한다(전역 싱글톤 남용 금지).
- `ui`는 화면 모델만 수신한다. Retrofit 응답 객체, Jackson `JsonNode`, Hibernate/JPA 엔티티를 `ui`나 `domain`으로 노출하지 않는다.
- 새 공공데이터 제공자를 추가할 때 기존 검색 화면이나 동기화 흐름에 분기를 추가하지 말고, 제공자·파서 인터페이스 구현체를 `bootstrap`에 등록해 확장한다.
- `application` 서비스 단위 테스트는 가짜(Fake) 저장소·제공자를 주입해 실제 HTTP·H2 없이 실행할 수 있어야 한다.

### Java 코드 작성 규칙
- 새 코드는 Java 17로 작성한다. 불변 값·상태·화면 모델은 `record`를 사용한다.
- JPA Entity 등 가변 클래스의 접근자는 Lombok `@Getter`·`@Setter`·`@NoArgsConstructor(access = AccessLevel.PROTECTED)`를 사용한다. DB가 발급하는 ID는 `@Setter(AccessLevel.NONE)`으로 막는다.
- `@Data`·`@ToString`·`@EqualsAndHashCode`는 사용하지 않는다(지연 로딩·식별자 없는 Entity 문제, 비밀값 출력 위험). 비밀값을 가진 클래스는 `toString()`을 직접 작성해 값을 제외한다.
- Lombok 제거나 Kotlin 전환 같은 기술 선택은 문서 문구만으로 결정하지 말고 사용자에게 확인한다.

---

## 4. Swing UI, 스레딩 및 상태 관리 규칙

### 창과 내비게이션
- 메인 `JFrame` 1개에 `CardLayout`을 두고 각 화면을 `JPanel`로 전환한다.
- 삭제 확인·짧은 입력 등 현재 화면에 종속된 작업만 소유자가 지정된 `JDialog`로 띄운다.
- 로딩, 빈 결과, 오류 및 재시도 UI는 별도 창이 아니라 현재 화면 안에 인라인으로 표시한다.
- 절대 좌표(`setBounds` 등)를 쓰지 않고 레이아웃 매니저로 창 크기 변경에 대응한다.
- 목록 → 상세 → 뒤로 가기 복귀 시 검색어, 필터, 정렬, 선택한 음식점 ID, 스크롤 위치를 복원하고 불필요한 기본 목록 재조회를 피한다.

### 스레딩 경계
- **Swing EDT**: 키·마우스 이벤트, 컴포넌트/목록 모델 갱신, 상태 변경 및 구독 알림 직렬화. **EDT에서 네트워크, DB I/O, 파일 I/O, 원격 이미지 디코딩을 절대 수행하지 않는다.**
- **DB 조회 실행기**: 음식점 검색, 상세 조회, 동기화 이력 조회.
- **네트워크 및 이미지 실행기**: REST 호출, 이미지 다운로드·디코딩(대기열 크기와 동시 실행 수 제한).
- **DB 쓰기 실행기**: 단일 쓰기 흐름에서 동기화 결과와 사용자 변경을 짧은 트랜잭션으로 커밋. **원격 HTTP 응답을 기다리는 동안 DB 트랜잭션을 열어 두지 않는다.**

### 취소, 수명, 종료
- 검색어/필터가 빠르게 변경되면 이전 요청을 취소하고, 늦게 도착한 응답은 요청 ID 비교로 무시한다.
- 화면 이탈 시 등록한 리스너, `AutoCloseable` 구독, 화면 전용 조회를 반드시 해제해 누수를 방지한다.
- 공공데이터 동기화는 앱이 소유해 화면 전환 중에도 진행률을 유지하며, 동일 출처·범위의 동기화는 동시에 1건만 허용한다.
- 앱 종료 시 **신규 요청 차단 → 실행기·HTTP·JavaFX WebView·로컬 HttpServer 정리 → DB(`EntityManagerFactory`) 종료** 순서를 지킨다.

### 구독 기반 상태 관리
- Java 17 불변 `record` 상태와 `subscribe(selector, listener)` 패턴을 사용한다(구독 시 초기 상태 전달, 선택 값이 실제로 바뀔 때만 알림, `AutoCloseable` 반환).
- 흐름은 **화면 이벤트 → 컨트롤러 → 상태 갱신/서비스 호출 → 다음 상태 → 화면 반영**을 따른다.
- 상태 객체에는 Swing 컴포넌트, JPA 엔티티, API 토큰을 절대 넣지 않는다.
- 기존 결과가 있는 상태에서 새 조회가 시작되면 이전 결과를 유지하면서 갱신 중 상태를 표시한다.

---

## 5. 디자인 시스템, 리소스, 성능, 지도

- **RSIS Figma 디자인 시스템 (`fileKey: 26dro9nlRAhnZ4harI1uVD`)**: UI 구현 시 아래 4개 페이지를 단일 시각 기준으로 삼으며, 임의 색상·간격을 하드코딩하지 않는다.
  - [01 · Foundations](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=0-1): Palette·Semantic(`Light`/`Dark` 37개 전 토큰 1:1 매핑 + [Dark 모드 시맨틱 시트](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=50-23))·Dimensions 변수 121개(`AppTheme.*`), Pretendard 텍스트 스타일 7개(`RSIS/Type/*`), Elevation/Focus Effect Style 4개(`RSIS/Elevation/*`, `RSIS/Focus/Ring`), [Lucide 24종 아이콘·키보드 단축키·포커스 링 시트](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=72-2).
  - [02 · Swing Base Components](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=4-84): Java Swing 기본 컴포넌트 15종(`Swing/Button`, `Swing/SearchField`, `Swing/FilterChip`, `Swing/StatusBadge`, `Swing/TextField`, `Swing/TextArea`, `Swing/ComboBox`, `Swing/Checkbox`, `Swing/RadioButton`, `Swing/TabBar`, `Swing/Pagination`, `Swing/ProgressBar`, `Swing/ToastBanner`, `Swing/TableRow`, `Swing/Dialog`, 내부 SVG 벡터 시맨틱 바인딩 완료).
  - [03 · Feature Widgets](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=18-51): 도메인 기능 위젯 20종(`Widget/AppShellSidebar`, `Widget/SidebarItem`, `Widget/CategorySelector`, `Widget/CertificationBadges`, `Widget/RatingStars`, `Widget/RestaurantRow`, `Widget/StatePanel`, `Widget/MenuItemCard`, `Widget/ReviewCard`, `Widget/RandomRecommendCard`, `Widget/KakaoMapPanel`, `Widget/DataSourceCard`, `Widget/SyncProgressCard`, `Widget/SyncHistoryRow`, `Widget/AdminStoreRow`, `Widget/StoreOverrideField`, `Widget/SourceMergeCard`, `Widget/ThemeModeSelector`, `Widget/SysPropRow`, `Widget/LicenseItemRow`, 내부 SVG 벡터 시맨틱 바인딩 완료).
  - [04 · Desktop Examples](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=4-85): 1440×920 전체 화면 예제 30종 — Light 24종(탐색 `11-2`, 데이터 동기화 `11-184`, 검색 결과 없음 `11-367`, 상세 메뉴·리뷰 `24-261`, 오늘의 추천·즐겨찾기 `24-445`, 로그인 `24-605`, 회원가입 `34-790`, 계정·내 리뷰 `25-508`, 관리자 매장 관리 `25-676`, 다이얼로그·출처 병합 검토 `25-829`, 설정·SYS_PROPS·테마 `38-752`, 관리자 매장 상세 `39-846`, 앱 정보·오픈소스 라이선스 `44-998`, 회원·권한·매장 소유권 관리 `57-1340`, 첫 실행 빈 카탈로그·admin 자동 로그인 `57-1550`, 부팅·DB 장애 진단 4종 `59-1340`, 핵심 모달 3종 `59-1461`, 상세 정보·출처·지도 5종 폴백 `61-1340`, 상세 리뷰 전체 탭 `61-1541`, 탐색 인증 필터·갱신 중·권한별 사이드바 4종 `65-1340`, 동기화 진행·오류 진단 `65-1543`, 보조 모달 3종·숨긴 매장 복구 `70-1358`, 반응형 최소 창 1024×700·150% DPI 규격 `70-1495`, 런타임 로딩·오류·이미지 폴백·우아한 종료 `71-1358`) + Dark 6종(탐색 Dark `51-1048`, 상세 메뉴·리뷰 Dark `51-1234`, 설정 Dark `51-1313`, 회원·권한 관리 Dark `67-1343`, 동기화 진행·오류 Dark `67-1553`, 로그인 Dark `67-1712`).
- **테마와 컴포넌트**: 색상·타이포그래피·간격·모서리·컨트롤 크기는 `ui.theme`(`AppTheme`, `AppThemeDefaults`)로 일원화하고 화면 코드에 하드코딩하지 않는다. 테마 모드는 `LIGHT`, `DARK`, `SYSTEM`(OS 설정 추종)을 지원하며 `SYS_PROPS`(로그인 사용자 `user.{id}.sysprops.appearance.theme`, 비로그인 `system.appearance.default_theme`)에 영속화한다. 공통 위젯은 `ui.components`에 둔다.
- **폰트 (Pretendard 1.3.9)**: 필요한 4개 웨이트(Regular, Medium, SemiBold, Bold)와 라이선스만 앱 리소스에 포함하고 첫 화면 생성 전에 `AppThemeDefaults`에서 로드한다. 루트의 `Pretendard-1.3.9/` 원본 배포 폴더 전체를 저장소에 커밋하지 않는다.
- **아이콘 (Lucide + JSVG)**: `io.github.sgruendel:lucide-jte`로 Lucide SVG를 생성하고 `AppIcons` + `jsvg`로 테마 색상·크기를 적용한다. 라이선스 공지(`src/main/resources/icons/lucide/LICENSE`)를 배포물에 유지하며 아이콘 버튼에는 접근 가능한 이름을 지정한다.
  - 화면에 아이콘이 필요하면 기존 `AppIcons.Glyph`를 재사용하고, 필요한 Lucide 아이콘이 빠져 있으면 `lucide-jte` 팩토리를 `AppIcons`에 연결한다. Figma 시안의 아이콘을 SVG 파일로 내려받거나 직접 작성해 추가하지 않는다. 라디오 버튼이나 상태 배지 같은 컨트롤의 표시에는 기존 Swing 컴포넌트와 테마를 우선 사용한다.
- **UI 검증 기준**: 한글 줄바꿈, 키보드 포커스·탐색, 창 크기 변경, Windows 100%·150% DPI 배율을 항상 고려한다.
- **목록 & 이미지 캐시**:
  - 목록은 H2에서 필터·정렬 + 영속 ID 보조 정렬로 페이지 단위 조회하고, 고정 행 높이 `JList` 렌더러는 준비된 데이터만 그린다.
  - 메모리 캐시(`LinkedHashMap` 접근 순서 LRU, 바이트 상한, 잠금 내 I/O 금지)와 디스크 캐시(OkHttp `Cache`, `${user.home}/.restaurant-information-system/cache/images/`)를 단일 `ImageService`로 조합한다. 가시 행을 우선 처리하고 동일 URL 요청을 병합한다.
- **카카오 지도**: 상세 패널 내 JavaFX 21 `JFXPanel` + `WebView` + 루프백 전용 JDK `HttpServer`로 구현한다. 키 미설정, 쿼터 소진, 네트워크 실패, 포트 충돌, 좌표 누락 시 원인·주소를 표시하고 좌표가 있으면 기본 브라우저 열기를 제공한다.

---

## 6. 영속 데이터(H2/Hibernate) 및 공공 API

- **DB 경로**: 기본 `${user.home}/h2/restaurant-information-system.mv.db` (`jdbc:h2:~/h2/restaurant-information-system`). 개발·테스트에서는 별도 경로를 주입할 수 있어야 한다.
- **JPA/Hibernate**: Java SE `RESOURCE_LOCAL` 구성으로 앱당 `EntityManagerFactory` 1개, 작업마다 `EntityManager`를 열고 닫는다.
- **스키마 & 초기화**:
  - 스키마와 기본값의 원본은 Flyway SQL 마이그레이션(`src/main/resources/db/migration/V{번호}__{설명}.sql`)이다. [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)(경량화 10테이블)은 설계 문서이며, 스키마를 바꿀 때 ERD·마이그레이션·Entity를 함께 갱신한다.
  - 부팅 시 Flyway `migrate` 후 Hibernate는 `hibernate.hbm2ddl.auto=validate`로만 연다(`create`/`update` 금지). 마이그레이션 실패, 검증 실패, 잠김/쓰기 불가 시 오류와 DB 경로를 명확히 표시한다.
  - **마이그레이션 구성**: `V1__create_schema.sql`(스키마) / `V2__seed_required.sql`(`SYS_PROPS` 시스템 기본값 + 기본 `admin` 계정) / `V3__seed_stores.sql`(부산맛집·모범음식점·아동급식카드 실측을 합친 매장 646곳·출처 레코드) / `V4__seed_menus.sql`(메뉴) / `V5__seed_reviews.sql`(샘플 계정 user1~50·리뷰). V3~V5는 `InitialDataGenerator`(`.\gradlew.bat generateInitialData`)가 생성하므로 손으로 고치지 않는다. 시드 파일은 직접 넣은 ID 다음 값으로 해당 테이블 IDENTITY를 `RESTART`한다.
  - **커밋된 마이그레이션 파일은 수정하지 않는다.** (2026-11-28 V1~V5 재구성과 같은 날 V3~V5 재생성은 로컬 DB 초기화를 전제로 한 개발 중 예외다. 출시 후에는 새 버전 파일로만 바꾼다.) 변경은 새 버전 파일로 추가하고, 기본값 마이그레이션은 사용자가 바꾼 값을 덮어쓰지 않도록 새 키만 `INSERT`한다. 앱 코드에서 Flyway `clean`/`repair`를 호출하지 않는다.
  - 초기 구축용 실측 공공데이터(매장·메뉴)와 샘플 계정·리뷰는 시드 마이그레이션에 넣는다. 시드 매장은 `STORE_SOURCE_RECORD`(출처 키·해시)를 함께 넣어 이후 실제 동기화가 중복 없이 이어서 갱신하게 한다. 정적 공공 API 스펙(기본 URL·상대 경로·HTTP 메서드·파서·토큰 키)은 DB가 아닌 코드(`PublicDataSource` enum + Retrofit2 인터페이스)에서 단일 관리한다.
- **데이터 소유권 및 FK 경계**:
  - `STORE`(검색용 대표값)와 `STORE_SOURCE_RECORD`(출처별 원천값)를 분리하고, 재동기화가 `STORE_OVERRIDE`(관리자 수정)나 사용자 리뷰·메뉴를 덮어쓰지 않게 한다.
  - **도메인 내부 FK만 허용, 도메인 간 물리 FK 금지**: 같은 도메인 내부 종속 관계 3개(`STORE→STORE_OVERRIDE`, `APP_USER→STORE_MANAGER`, `APP_USER→USER_BOOKMARK`)만 물리 FK를 두고, 도메인 간 참조(`REVIEW.author_id`, `MENU_ITEM/REVIEW/STORE_MANAGER/USER_BOOKMARK/STORE_SOURCE_RECORD.store_id`, `SYS_PROPS` 전체)는 논리 ID/Key로 느슨하게 연결한다. 회원 탈퇴 시 `REVIEW`를 삭제하지 않으며, 미존재 작성자는 `"탈퇴한 사용자"`로 표시한다.
- **공공 API 파서 (`DatagoResponseParser`)**:
  - 오퍼레이션별 파서(`BUSAN_FOOD_KR` → `BusanFoodResponseParser`, `BUSAN_EXEMPLARY_LIST` → `BusanExemplaryResponseParser`)가 응답 코드·구조를 검증하고 `ImportedStorePage`로 변환한다.
  - 원격 오류 응답과 성공한 빈 페이지를 반드시 구분한다.
  - 동기화 DB 테이블은 `STORE_SOURCE_RECORD`(중복 방지·복수 출처 병합)와 `SYNC_RUN`(실행 이력·오류 요약) 2개만 유지하며, 실제 호출 전 공식 HTTPS 게이트웨이 호스트를 검증한다.

---

## 7. 보안, 비밀정보 및 로깅

- `.env`, `src/main/resources/NaverAPI-KEY.json` 등 인증키·비밀정보 파일은 절대 커밋하거나 내용을 출력·로그에 남기지 않는다.
- 계정 권한은 **3단계(`USER` 일반 사용자 / `STORE_ADMIN` 복수 매장 소유 관리자 / `SYSTEM_ADMIN` 전체 권한·API 토큰 관리자)**로 구분하며, 전체 TO-BE 스키마는 [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)을 기준으로 한다. 기본 `SYSTEM_ADMIN` 계정(`admin` / `admin`)은 `V2__seed_required.sql`에 있고, 이 계정이 기본 비밀번호를 쓰는 동안 앱을 열면 자동 로그인하며 비밀번호 변경 권장 배너를 표시한다(변경은 강제하지 않음, `AccountService.defaultAdminSession`). 이후 가입은 `USER`로 생성된다. 회원 탈퇴는 즐겨찾기·매장 소유권·개인 설정을 지우고 로그인 아이디·비밀번호 해시·이름을 지워 `WITHDRAWN`으로 바꾸며 리뷰는 남긴다. 마지막 활성 `SYSTEM_ADMIN`은 탈퇴할 수 없다.
- API 토큰과 앱·사용자 설정은 **환경변수(`System.getenv`) 우선 → 로컬 H2 `SYS_PROPS` 테이블 폴백**으로 관리한다.
  - 사용자 설정(`scope_type=USER`, `owner_user_id` 논리 ID, 물리 FK 없음): `user.{id}.sysprops.appearance.theme` (`LIGHT`/`DARK`/`SYSTEM`) 등.
  - 관리자 API 토큰(`scope_type=ADMIN`, `required_role=SYSTEM_ADMIN`, `is_secret=true`): 공공데이터 공통 `admin.data.api.datago.token`, 출처별(선택) `admin.data.api.busan-food.token`·`admin.data.api.busan-exemplary.token`, `admin.data.api.kakao-map.js_key` (코드의 `ApiCredential`·`PublicDataSource` enum이 키로 조회).
  - 공공데이터 인증키는 `ApiCredentialResolver`가 **출처별 환경변수(`RSIS_DATAGO_<SOURCE>_KEY`) → 출처별 `SYS_PROPS` → 공통 환경변수 `ODCLOUD_API_KEY` → 공통 `SYS_PROPS`** 순서로 찾는다. 관리 화면에는 값 대신 적용 단계만 표시한다.
  - 시스템 전역(`scope_type=SYSTEM`): `system.appearance.default_theme`, `system.kakao.loopback_port`, `system.cache.image.max_mb`.
  - `is_secret = true` 항목은 `SYSTEM_ADMIN` 외 접근 금지, UI 마스킹, Git 저장소·로그·예외 메시지 출력 절대 금지.
- **URL/로그 마스킹**: HTTP 로그, 예외 메시지, DB(`SYNC_RUN.error_message` 등)에 인증키나 쿼리스트링이 포함되지 않도록 반드시 제거한다.
- 로깅은 `SLF4J` + `Logback` 단일 구현을 유지한다.

---

## 8. 테스트 및 완료 기준

- **기본 자동 테스트는 외부 네트워크 없이 결정적으로 통과해야 한다.**
  - 서비스·파서 단위 테스트: JUnit 6 + Fake 저장소/제공자 + 실측 기반 JSON 샘플.
  - HTTP 테스트: `mockwebserver3`로 정상 응답, 빈 페이지, 원격 오류 코드, HTTP 429, 지연·취소, 이미지 조건부 캐시 검증.
  - 영속성 테스트: 임시 H2 파일 DB로 Flyway 전체 적용 + Hibernate `validate`, 재시작·이전 버전 DB 업그레이드, 중복 방지, 동기화 변경·롤백 검증.
- 실제 공공 API 및 카카오 지도 라이브 호출은 키가 주입된 환경에서 별도 검증한다.
- 코드 변경 후 최소 `.\gradlew.bat test`(의존성·리소스·진입점 변경 시 `.\gradlew.bat build` 또는 `shadowJar` 포함) 통과를 확인하고, 단계별 완료 조건은 `plan.md` 6장의 출시 확인 목록과 대조한다.
