# Restaurant Information System (RSIS) · Architecture Specification (`refactor-v2`)

이 문서는 Java 17 Swing + 로컬 H2 DB + 공공데이터 Retrofit2 연동 데스크톱 앱 **RSIS (`refactor-v2`)**의 구현 기준 아키텍처 문서다.
요구사항·실측·출시 기준은 [plan.md](./plan.md), 데이터 스키마 원본은 [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json), 시각·컴포넌트 규격은 RSIS Figma(`fileKey: 26dro9nlRAhnZ4harI1uVD`), 에이전트 불변 규칙은 [AGENTS.md](./AGENTS.md)를 함께 참조한다.

---

## 1. 시스템 아키텍처 개요 및 불변 원칙

RSIS는 별도 설치 서버 없이 **단일 Fat JAR 한 개**로 실행되어 사용자 홈에 H2 파일 DB와 이미지 디스크 캐시를 스스로 구성하는 **오프라인 우선(Offline-First) 데스크톱 애플리케이션**이다.

```mermaid
flowchart TB
    subgraph Bootstrap["bootstrap (Composition Root · 수명 주기 관리)"]
        APP["RsisApplication / ApplicationContext"]
        EXEC["AppExecutors (EDT / Read / Write / Http / Image / FX)"]
        SHUT["ShutdownCoordinator"]
    end

    subgraph UI["ui (Single JFrame · CardLayout · 구독 상태)"]
        FRAME["MainFrame (CardLayout + Owned JDialog)"]
        CTRL["Screen Controllers (Search, Detail, Auth, Admin, Sync, Settings)"]
        STORE["EdtStateStore&lt;S&gt; (불변 record + Selector 구독)"]
        THEME["ui.theme (Light/Dark/System) · ui.components (15 Base + 20 Widget)"]
    end

    subgraph Application["application (UseCase Services · Port Interfaces)"]
        SVC["UseCase Services (Search, StoreDetail, Recommend, Menu, Review, Account, AdminStore, Sync, Settings)"]
        RBAC["AccessGuard (USER / STORE_ADMIN / SYSTEM_ADMIN)"]
        PORTS["Ports (Repository / PublicDataClient / DatagoResponseParser / SecretResolver / ImageService)"]
    end

    subgraph Domain["domain (순수 Java 17 모델 · 규칙 · Enum)"]
        MODEL["Domain Records & Rules (Store, StoreOverride, Menu, Review, UserRole, FoodType, PublicDataSource)"]
    end

    subgraph Infrastructure["infrastructure (어댑터 구현체)"]
        JPA["Hibernate 7.4 + H2 2.5 (10 Tables · 3 Intra-domain FKs)"]
        HTTP["Retrofit 3 + OkHttp 5 (공공 API · 마스킹 인터셉터 · 디스크 캐시)"]
        IMG["ImageService (LinkedHashMap LRU + OkHttp Cache)"]
        MAP["LoopbackMapHttpServer (MapContentServer 구현 · 127.0.0.1 전용)"]
    end

    APP --> FRAME
    APP --> SVC
    APP --> JPA
    APP --> HTTP
    APP --> EXEC
    UI --> Application
    Application --> Domain
    Infrastructure --> Application
    Infrastructure --> Domain
```

### 핵심 불변 원칙 (Architectural Invariants)
1. **의존성 방향 고정**: `ui` → `application` → `domain` ← `infrastructure`. `bootstrap`만 모든 계층을 참조해 생성자 DI로 조립한다.
2. **계층 모델 격리**: Hibernate `@Entity`, Retrofit `Call`/`Response`, Jackson `JsonNode`는 `infrastructure` 밖으로 절대 노출하지 않는다. `ui`는 불변 `record` 화면 모델만 수신한다.
3. **EDT 순수성**: Swing EDT에서는 네트워크, DB I/O, 파일 I/O, 원격 이미지 디코딩을 절대 수행하지 않는다.
4. **트랜잭션과 네트워크 분리**: 원격 HTTP 응답을 기다리는 동안 DB 트랜잭션을 절대 열어 두지 않는다.
5. **도메인 내부 FK만 허용**: 물리 FK는 같은 도메인 내부 3개(`STORE→STORE_OVERRIDE`, `APP_USER→STORE_MANAGER`, `APP_USER→USER_BOOKMARK`)만 유지하고, 도메인 간 참조(`REVIEW.author_id`, `*.store_id`, `SYS_PROPS` 전체)는 논리 ID/Key로 연결한다.
6. **정적 API 스펙의 코드 단일 관리**: 공공 API 기본 URL·상대 경로·HTTP 메서드·파서·토큰 키는 DB가 아닌 `PublicDataSource` enum + Retrofit2 인터페이스에서 단일 관리한다.
7. **비밀정보 격리**: `is_secret = true` 속성(API 토큰 등)은 환경변수 우선 → 로컬 H2 `SYS_PROPS` 폴백으로 읽되, `SYSTEM_ADMIN` 외 접근 금지·UI 마스킹·로그/예외/DB 오류 메시지 출력 절대 금지.

---

## 2. 패키지 구조 및 레거시 공존 전략

기존 레거시 코드(`org.example.{common,controller,data,view}`)와의 충돌을 막고 점진적 이관을 지원하기 위해, 새 코드는 **`org.example.rsis`** 하위 5계층 패키지에 배치한다.

```text
src/main/java/org/example/rsis/
├── RsisApplication.java                    # 신규 Fat JAR main 진입점 (Phase 1 완료 시 build.gradle mainClass 전환)
├── bootstrap/
│   ├── AppPaths.java                       # ${user.home}/h2, cache/images 경로 해석 (테스트 주입 가능)
│   ├── AppExecutors.java                   # 4종 백그라운드 실행기 생성·관리
│   ├── DatabaseBootstrap.java              # Flyway migrate → Hibernate validate 초기화·오류 진단
│   ├── ApplicationContext.java             # 생성자 DI 조립 컨테이너 (전역 싱글톤 대신 명시적 수명 소유)
│   └── ShutdownCoordinator.java            # 역순 우아한 종료 오케스트레이터
│
├── domain/
│   ├── common/                             # PageRequest, PageResult, SortOption, GeoPoint, DomainException
│   ├── account/                            # UserRole(USER|STORE_ADMIN|SYSTEM_ADMIN), UserStatus, AppUser, StoreManager, UserBookmark
│   ├── store/                              # Store, StoreOverride, OverrideField(허용 목록), FoodType(9종), BusanDistrict(16개 구·군), BusinessStatus, CertificationFlags
│   ├── menu/                               # MenuItem
│   ├── review/                             # Review, RatingScore(1..5), ReviewAuthorView("탈퇴한 사용자" 처리)
│   ├── sync/                               # PublicDataSource(enum), SyncTriggerType, SyncStatus, MatchStatus, ImportedStoreRecord, ImportedStorePage, SyncRunSummary
│   └── settings/                           # ThemeMode(LIGHT|DARK|SYSTEM), PropScope(USER|ADMIN|SYSTEM), PropValueType, SysPropKey, SysProp
│
├── application/
│   ├── port/
│   │   ├── persistence/                    # TransactionRunner + 10개 Repository 인터페이스
│   │   ├── external/                       # PublicDataClient, DatagoResponseParser, AccountAuthGateway(기존 서버 연동 시)
│   │   ├── media/                          # ImageService, ImageMemoryCache
│   │   ├── map/                            # MapContentServer, ExternalBrowserOpener
│   │   └── system/                         # SecretResolver, OsThemeDetector, ClockProvider
│   ├── security/                           # AuthPrincipal, AccessGuard (3단계 RBAC 검증)
│   ├── store/                              # StoreSearchService, StoreDetailService, StoreRecommendService, BookmarkService
│   ├── menu/                               # MenuManagementService
│   ├── review/                             # ReviewService
│   ├── account/                            # AuthService, AccountService
│   ├── admin/                              # AdminStoreService (매장 CRUD + STORE_OVERRIDE 관리)
│   ├── sync/                               # PublicDataSyncService, StoreMatcher, SourceMergeService
│   └── settings/                           # SysPropsService, ThemeService, StorageMaintenanceService
│
├── infrastructure/
│   ├── persistence/
│   │   ├── JpaTransactionRunner.java       # EntityManager per unit-of-work (readOnly / writeTx)
│   │   ├── entity/                         # JPA @Entity 10종 (도메인 내부 FK 3개만 선언, 교차 도메인은 Long/String 컬럼)
│   │   └── repository/                     # JpaStoreRepository 등 10개 구현체
│   ├── external/
│   │   ├── HttpClientFactory.java          # OkHttpClient(타임아웃, 게이트웨이 호스트 검증, 키 마스킹 로깅) + Retrofit 3
│   │   ├── datago/                         # BusanFoodApi, BusanExemplaryApi (Retrofit2), BusanFoodResponseParser, BusanExemplaryResponseParser
│   │   └── legacy/                         # 필요 시 기존 백엔드 서버 어댑터
│   ├── media/
│   │   ├── LruImageMemoryCache.java        # LinkedHashMap 접근 순서 LRU (예상 바이트 상한, 락 외부 I/O)
│   │   └── DefaultImageService.java        # 메모리 LRU + OkHttp 디스크 캐시 + In-Flight 병합 + 가시 행 우선순위
│   ├── map/
│   │   ├── LoopbackMapHttpServer.java      # 127.0.0.1 전용 JDK HttpServer (JAR 내 kakao-map.html 서빙)
│   │   └── (JFXPanel + WebView 지도 화면은 ui.components.widget.KakaoMapPanel에서 구현)
│   └── system/
│       ├── EnvFirstSecretResolver.java     # System.getenv 우선 -> SYS_PROPS 폴백
│       └── WindowsMacOsThemeDetector.java  # OS 다크/라이트 모드 감지
│
└── ui/
    ├── state/                              # StateStore<S>, EdtStateStore<S>, Subscription, CompositeSubscription, RequestGate
    ├── navigation/                         # ScreenRoute(sealed), NavigationRouter, MainFrame(CardLayout), ScreenLifecycle
    ├── theme/                              # AppTheme, AppThemePalette(Light/Dark), AppThemeDefaults, AppFonts(Pretendard), AppIcons(Lucide+JSVG), ThemeAware
    ├── components/
    │   ├── base/                           # Figma 02 · Swing Base Components 15종 (SwingButton, SwingTextField, ..., SwingDialog)
    │   └── widget/                         # Figma 03 · Feature Widgets 20종 (AppShellSidebar, RestaurantRow, MenuItemCard, ..., SysPropRow)
    └── screens/                            # Figma 04 · Desktop Examples 13종 + Screen Controllers
        ├── explore/                        # 01 탐색, 03 검색 결과 없음, ExploreState, ExploreController
        ├── detail/                         # 04 상세(메뉴·리뷰), DetailState, DetailController
        ├── recommend/                      # 05 오늘의 추천·즐겨찾기
        ├── auth/                           # 06 로그인, 07 회원가입 (좌우 전환 AuthShell)
        ├── account/                        # 08 계정 관리·내 리뷰
        ├── admin/                          # 09 관리자 내 매장 관리, 12 관리자 매장 상세, 17 회원·권한·매장 소유권 관리(SYSTEM_ADMIN)
        ├── sync/                           # 02 데이터 동기화, 출처 병합 검토 패널
        ├── settings/                       # 11 설정 · SYS_PROPS · 테마 · 로컬 DB
        ├── about/                          # 13 앱 정보 · 오픈소스 라이선스
        └── dialog/                         # 10 리뷰 작성/수정, 메뉴 추가/수정, 삭제/탈퇴 확인 JDialog
```

### 레거시 코드 취급 전략
- `src/main/java/org/example/{common,controller,data,view}`는 이관 완료 전까지 참고 자료로 유지하되, 새 기능이나 리팩토링 코드를 레거시 패키지에 추가하지 않는다.
- 기존 `StoreRemoteRepository`에 없던 매장 수정과 `ReviewRemoteRepository`에 없던 매장별 리뷰 조회는 로컬 H2 저장소를 기본 영속 계층으로 설계하고, 기존 백엔드 연동이 필요한 구간만 `AccountAuthGateway` 어댑터로 격리한다.

---

## 3. 부트스트랩 및 수명 주기 (`bootstrap`)

### 3.1 부팅 시퀀스 (7단계)

```mermaid
sequenceDiagram
    autonumber
    participant Main as RsisApplication
    participant DB as DatabaseBootstrap
    participant Ctx as ApplicationContext
    participant EDT as Swing EDT
    participant Frame as MainFrame

    Main->>Main: UncaughtExceptionHandler & Logback 초기화
    Main->>Main: AppPaths 디렉터리 준비 (~/h2, cache/images)
    Main->>DB: Flyway migrate (db/migration V1.. 미적용분만 적용)
    DB->>DB: Hibernate validate로 EntityManagerFactory 생성
    alt DB 잠금 / 마이그레이션 실패 / 스키마 불일치
        DB-->>EDT: 진단 오류 다이얼로그(DB 경로·원인) 표시 후 안전 종료
    end
    Main->>Ctx: AppExecutors, OkHttp/Retrofit2, Repositories, UseCase Services, App-owned Stores 조립
    Ctx->>Ctx: ThemeService 초기 테마 결정 (SYSTEM -> OS 감지 -> LIGHT/DARK)
    Main->>EDT: SwingUtilities.invokeLater()
    EDT->>EDT: Pretendard 4웨이트 등록 & AppThemeDefaults.install(theme)
    EDT->>Frame: MainFrame(CardLayout) 생성 & 초기 화면 진입 (오프라인 바로 탐색 또는 로그인 선택)
```

### 3.2 H2 초기화 상태 머신 (`DatabaseBootstrap`)
0. **단일 인스턴스 확인**: DB를 열기 전에 `${user.home}/.restaurant-information-system/app.lock`에 `FileChannel.tryLock()`을 건다. 실패하면 "이미 실행 중" 안내 후 종료하고, 잠금은 프로세스 종료까지 유지한다.
1. **경로 결정**: 시스템 프로퍼티(`-Drsis.db.path=...`) 또는 환경변수(`RSIS_DB_PATH`)가 있으면 우선 사용하고, 없으면 `${user.home}/h2/restaurant-information-system`을 사용한다. 테스트에서는 임시 디렉터리(`@TempDir`) 경로를 생성자로 주입한다. 이미지 캐시·로그·잠금 파일의 루트(`${user.home}/.restaurant-information-system`)도 `AppPaths`로 같은 방식으로 주입한다.
2. **Flyway 마이그레이션**: `Flyway.configure().dataSource(jdbcUrl, user, password).locations("classpath:db/migration").load().migrate()`를 실행한다. 빈 DB는 V1부터, 기존 DB는 미적용 버전만 적용되므로 신규/기존 판별 코드를 두지 않는다. `cleanDisabled`는 기본값(`true`)을 유지하고 앱이 `clean`·`repair`를 자동 실행하지 않는다.
3. **매핑 검증**: `persistence.xml` 대신 `HibernatePersistenceConfiguration`(Jakarta Persistence 3.2 `PersistenceConfiguration`)으로 Entity 목록과 JDBC URL을 코드에서 지정하고 `hibernate.hbm2ddl.auto=validate`로 `EntityManagerFactory`를 만든다. Hibernate는 DDL을 생성하지 않는다.
4. **오류 분류** (모두 DB 경로와 해결 안내를 표시하고 안전 종료):
   - **파일 잠금(`90020` 등) / 쓰기 불가**: `DatabaseInitFailure(LOCKED_OR_READONLY, dbPath, cause)`
   - **마이그레이션 실행 실패**(SQL 오류, H2 DDL 자동 커밋으로 일부 적용 가능): `DatabaseInitFailure(MIGRATION_FAILED, dbPath, failedVersion, cause)`
   - **Flyway 검증 실패**(적용된 파일의 체크섬 변경, DB가 앱보다 새 버전): `DatabaseInitFailure(MIGRATION_MISMATCH, dbPath, cause)`
   - **Hibernate `validate` 실패**(마이그레이션과 Entity 매핑 불일치 — 개발 중 버그): `DatabaseInitFailure(SCHEMA_MISMATCH, dbPath, cause)`

### 3.3 우아한 종료 순서 (`ShutdownCoordinator`)
`MainFrame`의 `WindowListener.windowClosing`이 기본 종료 경로다. EDT는 창을 "종료 중" 상태로 바꾸고 전용 스레드(`rsis-shutdown`)에서 아래 순서를 실행한다. `awaitTermination` 같은 대기를 **EDT에서 수행하지 않는다**. 모든 단계가 끝나면 EDT에서 창을 정리하고 `System.exit(0)`을 호출한다.
`Runtime.getRuntime().addShutdownHook`은 OS 종료나 콘솔 강제 종료에 대비한 보조 경로로, 중복 실행 방지(`AtomicBoolean`)를 거쳐 DB 종료(5단계)만 제한 시간 안에 수행한다. 종료 훅에서는 `invokeAndWait`나 JavaFX `Platform.runLater` 완료를 기다리지 않는다(교착 위험).

1. **신규 작업 차단**: `AppExecutors.beginShutdown()`으로 신규 UI 조회·동기화 제출 거부.
2. **진행 중 작업 취소**: 활성 화면 `ScreenLifecycle.onLeave()` / `dispose()` 호출(구독 해제), 진행 중인 공공 API 동기화 `CancellationToken` 취소.
3. **네트워크·외부 리소스 정리**:
   - OkHttp `dispatcher.cancelAll()`, `executorService.shutdown()`, `connectionPool.evictAll()`, 디스크 `Cache.close()`
   - `KakaoMapPanel.shutdown()` (`Platform.runLater`로 `WebEngine.load(null)` 정리) → `LoopbackMapHttpServer.stop(1)` → `Platform.exit()` (앱 시작 시 `Platform.setImplicitExit(false)`를 설정했으므로 명시적으로 종료)
4. **실행기 종료**:
   - `dbWriteExecutor.shutdown()` 후 `awaitTermination(5, SECONDS)` — **진행 중인 짧은 DB 쓰기 커밋 완료 보장**
   - `dbReadExecutor`, `httpExecutor`, `imageExecutor` `shutdownNow()`
5. **DB 종료**: `EntityManagerFactory.close()` (H2 파일 락 정상 해제).
6. **창 정리**: EDT에서 `mainFrame.dispose()`.

---

## 4. 스레딩 모델 및 동시성 제어 (`AppExecutors`)

### 4.1 실행 컨텍스트별 책임과 제약

| 실행 위치 | 스레드 이름 / 구성 | 담당 작업 | 금지 사항 |
| --- | --- | --- | --- |
| **Swing EDT** | `AWT-EventQueue-0` (단일) | 키·마우스 이벤트, `StateStore` 상태 변경·구독 알림, Swing 모델 갱신·페인트 | **네트워크, H2 DB I/O, 파일 I/O, 원격 이미지 디코딩, `Future.get()` 블로킹 절대 금지** |
| **DB Read Executor** | `rsis-db-read-%d` (고정 3, 유한 큐 64, `AbortPolicy` — 거부 시 화면 오류 상태로 전달. `DiscardOldestPolicy`는 버려진 `Future`가 완료되지 않아 화면이 로딩 상태로 멈추므로 사용하지 않는다) | 음식점 페이지 검색, 상세 조회, 메뉴·리뷰 조회, 동기화 이력·`SYS_PROPS` 조회 | 쓰기 트랜잭션, 원격 HTTP 호출 |
| **DB Write Executor** | `rsis-db-write-1` (**단일 스레드**, 유한 큐 128) | 동기화 결과 배치 반영, 매장/메뉴/리뷰/계정/`SYS_PROPS`/즐겨찾기 커밋 | **원격 HTTP 대기 중 트랜잭션 유지 절대 금지** |
| **HTTP Executor** | `rsis-http-%d` (고정 3, 유한 큐 32) | 공공데이터 REST 페이지 수집, 응답 JSON 파싱(`DatagoResponseParser`), 기존 백엔드 호출 | DB `EntityManager` 직접 조작 |
| **Image Executor** | `rsis-image-%d` (고정 3, `PriorityBlockingQueue` 상한 128) | 썸네일 HTTP 다운로드(OkHttp 캐시), `ImageIO` 디코딩·리사이징 | 락 내부에서 네트워크/디스크 I/O 수행 금지 |
| **JavaFX Thread** | `JavaFX Application Thread` | `JFXPanel` 내 카카오 지도 `WebView` 초기화, JS 마커/중심 이동 | Swing 컴포넌트 직접 접근 금지(`SwingUtilities.invokeLater` 경유) |

### 4.2 요청 취소·최신성 보장 (`RequestGate`)
검색어·지역·업종 필터가 빠르게 연속 입력될 때 오래된 응답이 최신 결과를 덮어쓰지 않도록 모든 비동기 조회 컨트롤러는 `RequestGate`를 사용한다.

```java
public final class RequestGate {
    private final AtomicLong seq = new AtomicLong(0);
    private final boolean interruptOnCancel;
    private volatile Future<?> inFlight;

    public static RequestGate forDatabase() { return new RequestGate(false); } // H2 보호: 인터럽트 없이 취소
    public static RequestGate forNetwork()  { return new RequestGate(true); }  // HTTP·이미지

    public long nextToken() {
        Future<?> prev = this.inFlight;
        if (prev != null) prev.cancel(interruptOnCancel);
        return seq.incrementAndGet();
    }

    public void track(Future<?> future) { this.inFlight = future; }
    public boolean isLatest(long token) { return seq.get() == token; }
    public void cancelCurrent() { nextToken(); }
}
```
- **규칙**: 백그라운드 작업이 끝나면 반드시 `SwingUtilities.invokeLater(() -> { if (!gate.isLatest(token)) return; store.update(...); })`로 EDT 진입 후 최신 토큰을 검증한다.
- **H2 인터럽트 금지**: H2 파일 DB를 읽는 스레드를 인터럽트하면 파일 채널이 닫혀(`ClosedByInterruptException`) DB 전체가 닫힐 수 있다. DB 조회는 `cancel(false)` + 토큰 무시로 취소하고, 장시간 쿼리는 `jakarta.persistence.query.timeout`으로 제한한다.
- **검색 디바운스**: 텍스트 입력(`DocumentListener`)은 Swing `Timer(180ms, repeats=false)`로 디바운스하고, 필터 칩·페이지 클릭은 즉시 실행한다.

### 4.3 동기화 동시 실행 제어
- `PublicDataSyncService`는 `ConcurrentHashMap<SyncJobKey, ActiveSyncJob>`으로 `(sourceCode, scopeKey)` 조합당 **동시에 1건만 실행**되도록 보장한다.
- 동기화 진행률과 최근 결과는 화면 컨트롤러가 아니라 앱 수명의 `SyncStore`가 소유하므로, 사용자가 `02 · 데이터 동기화`에서 `01 · 음식점 탐색`으로 이동했다가 돌아와도 진행률과 취소 버튼이 그대로 유지된다.

---

## 5. 추상화 전략 및 핵심 Interface 명세

### 5.1 무엇을 인터페이스로 추상화할 것인가?

| 분류 | 추상화 여부 | 대상 | 이유 |
| --- | --- | --- | --- |
| **영속성 포트 (Repository & TX)** | **Interface ✅** | `TransactionRunner`, `*Repository` 10종 | `application` 단위 테스트에 Fake(인메모리 Map) 저장소 주입, H2/Hibernate 상세 격리 |
| **외부 데이터 제공자 & 파서** | **Interface ✅** | `PublicDataClient`, `DatagoResponseParser`, `StoreMatcher`, `AccountAuthGateway` | 새 공공데이터 추가 시 기존 동기화 서비스 분기 없이 어댑터 등록 확장, `mockwebserver3`·샘플 JSON 테스트 |
| **시스템 환경 의존 경계** | **Interface ✅** | `SecretResolver`, `OsThemeDetector`, `ClockProvider`, `ExternalBrowserOpener` | 환경변수·OS 테마·현재 시각·브라우저 실행을 결정적(Deterministic)으로 테스트 |
| **미디어·지도 서브시스템** | **Interface ✅** | `ImageService`, `ImageMemoryCache`, `MapContentServer` | 메모리 캐시(`LinkedHashMap` LRU ↔ Caffeine/JCache) 교체 실험, Headless 테스트 시 가짜 지도 서버 주입 |
| **UI 프레임워크 경계** | **Interface ✅** | `StateStore<S>`, `NavigationRouter`, `ScreenLifecycle`, `ThemeAware` | 화면 전환·구독 수명·실시간 다크/라이트 테마 일괄 전파 표준화 |
| **도메인 모델 & UseCase Service** | **구체 클래스/Record ❌** | `Store`, `Review`, `StoreSearchService` 등 | 1:1 의미 없는 `*ServiceImpl` 보일러플레이트 제거; UseCase는 Fake Port 주입으로 직접 테스트 |

### 5.2 핵심 Interface 계약 (Java 17)

#### (1) 상태 관리 및 내비게이션 (`ui.state`, `ui.navigation`)
```java
@FunctionalInterface
public interface Subscription extends AutoCloseable {
    @Override void close(); // 체크 예외 없는 해제
}

public interface StateStore<S> {
    S current();
    void update(UnaryOperator<S> reducer); // 반드시 Swing EDT에서만 상태 변경·알림
    <T> Subscription subscribe(Function<S, T> selector, Consumer<T> listener);
}

public sealed interface ScreenRoute permits
        ScreenRoute.Explore,
        ScreenRoute.StoreDetail,
        ScreenRoute.Recommend,
        ScreenRoute.Login,
        ScreenRoute.SignUp,
        ScreenRoute.Account,
        ScreenRoute.AdminStores,
        ScreenRoute.AdminStoreDetail,
        ScreenRoute.AdminUsers,
        ScreenRoute.DataSync,
        ScreenRoute.Settings,
        ScreenRoute.Licenses {
    record Explore() implements ScreenRoute {}
    record StoreDetail(long storeId, boolean fromRecommend) implements ScreenRoute {}
    record Recommend() implements ScreenRoute {}
    record Login() implements ScreenRoute {}
    record SignUp() implements ScreenRoute {}
    record Account() implements ScreenRoute {}
    record AdminStores(Long selectedStoreId) implements ScreenRoute {}
    record AdminStoreDetail(long storeId) implements ScreenRoute {}
    record AdminUsers(Long selectedUserId) implements ScreenRoute {}
    record DataSync(boolean openMergeReview) implements ScreenRoute {}
    record Settings() implements ScreenRoute {}
    record Licenses() implements ScreenRoute {}
}

public interface ScreenLifecycle {
    JComponent component();
    void onEnter(ScreenRoute route); // 구독 등록, 필요 시 조회 시작
    void onLeave();                  // 구독 해제, 화면 전용 RequestGate 취소
    void dispose();                  // 앱 종료 시 최종 정리
}

public interface NavigationRouter {
    void navigate(ScreenRoute route);       // 뒤로 가기 기록에 남기고 이동 (목록 → 상세)
    void navigateRoot(ScreenRoute route);   // 기록을 비우고 이동 (사이드바 최상위 메뉴)
    boolean back();                         // 탐색 복귀 시 ExploreState 유지(불필요한 기본 재조회 금지)
    Optional<ScreenRoute> currentRoute();
    Subscription onRouteChanged(Consumer<ScreenRoute> listener); // 사이드바 선택 표시 등
}
```

#### (2) 영속성 및 트랜잭션 경계 (`application.port.persistence`)
```java
public interface TransactionRunner {
    <T> T readOnly(Supplier<T> work);   // EntityManager open -> work -> close (rollback-only)
    <T> T writeTx(Supplier<T> work);    // EntityManager open -> tx.begin -> work -> commit/rollback -> close
    default void writeTxVoid(Runnable work) { writeTx(() -> { work.run(); return null; }); }
}

public interface StoreRepository {
    PageResult<Store> search(StoreSearchCriteria criteria, PageRequest page);
    Optional<Store> findById(long storeId);
    Optional<Store> findRandom(StoreSearchCriteria criteria);
    Store save(Store store);
    void deleteById(long storeId);
}

public interface StoreOverrideRepository {
    Map<OverrideField, StoreOverride> findByStoreId(long storeId);
    void upsert(StoreOverride override);
    void delete(long storeId, OverrideField field);
}

public interface StoreSourceRecordRepository {
    Optional<StoreSourceRecord> findBySourceAndExternalKey(PublicDataSource source, String externalKey);
    List<StoreSourceRecord> findByStoreId(long storeId);
    List<StoreSourceRecord> findByMatchStatus(MatchStatus status);
    StoreSourceRecord save(StoreSourceRecord record);
}

public interface SyncRunRepository {
    SyncRunSummary save(SyncRunSummary run);
    List<SyncRunSummary> findRecent(PublicDataSource sourceFilter, SyncStatus statusFilter, int limit);
    Optional<SyncRunSummary> findLatestSuccess(PublicDataSource source);
}

public interface SysPropsRepository {
    Optional<SysProp> findByKey(String propKey);
    List<SysProp> findByScopeAndOwner(PropScope scope, Long ownerUserId);
    List<SysProp> findAll();
    SysProp save(SysProp prop);
    void deleteByKey(String propKey);
}
// 동일 패턴으로 UserRepository, StoreManagerRepository, BookmarkRepository, MenuRepository, ReviewRepository 정의
```

#### (3) 공공데이터 동기화 · 파서 · 매칭 (`application.port.external`, `domain.sync`)
```java
public enum PublicDataSource {
    BUSAN_FOOD(
        "BUSAN_FOOD", "BUSAN_FOOD_KR", "15063472", "부산맛집정보", "부산광역시",
        "https://apis.data.go.kr/6260000/FoodService",
        "https://www.data.go.kr/data/15063472/openapi.do",
        "admin.data.api.busan-food.token", "ODCLOUD_API_KEY"
    ),
    BUSAN_EXEMPLARY(
        "BUSAN_EXEMPLARY", "BUSAN_EXEMPLARY_LIST", "15034029", "구·군 모범음식점", "부산광역시",
        "https://apis.data.go.kr/6260000/BusanTblFnrstrnStusService",
        "https://www.data.go.kr/data/15034029/openapi.do",
        "admin.data.api.busan-exemplary.token", "ODCLOUD_API_KEY"
    );
    // getters: sourceCode, operationCode, datasetId, displayName, providerName, apiBaseUrl, catalogUrl, tokenPropKey, envVarName
}

public interface DatagoResponseParser {
    PublicDataSource source();
    ImportedStorePage parse(String responseBody); // 오류 코드 시 DatagoRemoteErrorException, 성공 빈 페이지는 empty list 반환
}

public interface PublicDataClient {
    PublicDataSource source();
    ImportedStorePage fetchPage(int pageNo, int numOfRows, String serviceKey) throws IOException;
}

public interface StoreMatcher {
    MatchResult evaluate(ImportedStoreRecord incoming, List<Store> candidates);
    // MatchResult: LINKED(storeId, confidence) | PENDING_REVIEW(candidateStoreId, confidence) | NEW_STORE
}
```

#### (4) 보안·설정·테마·미디어·지도 (`application.port.*`)
```java
public interface SecretResolver {
    Optional<String> resolve(String propKey, String envVarName); // 환경변수 우선 -> SYS_PROPS 폴백
    SecretOrigin originOf(String propKey, String envVarName);    // ENV_VAR | SYS_PROPS | MISSING
}

public interface OsThemeDetector {
    ResolvedTheme detect(); // LIGHT | DARK (Windows Registry AppsUseLightTheme / macOS defaults 조회)
}

public interface ImageMemoryCache {
    Optional<BufferedImage> get(ImageCacheKey key);
    void put(ImageCacheKey key, BufferedImage image, long estimatedBytes);
    void clear();
    CacheStats stats();
}

public interface ImageService {
    Optional<BufferedImage> getCachedSync(String url, int width, int height); // EDT 안전 (메모리 캐시 조회만!)
    Subscription loadAsync(String url, int width, int height, int priority, Consumer<BufferedImage> onReadyOnEdt);
    long diskCacheSizeBytes();
    void clearDiskCache();
}

public interface MapContentServer {          // application.port.map — 루프백 HTML 제공만 추상화
    MapServerStatus start(int port);          // RUNNING | PORT_IN_USE | FAILED
    URI pageUri();                            // 카카오 콘솔에 등록한 호스트 문자열과 동일해야 함
    void stop();
}
```

> **포트의 Swing 의존 경계**: `application` 포트는 `javax.swing` 타입(`JComponent`, `ImageIcon`)을 노출하지 않는다. 이미지 포트는 `java.awt.image.BufferedImage`까지만 허용하고 `ImageIcon` 변환은 `ui`에서 한다. 지도 화면(`JFXPanel` + `WebView`)은 `ui.components.widget.KakaoMapPanel`이 직접 구현하고, 루프백 서버만 `MapContentServer` 포트로 `infrastructure`에 둔다. `Subscription`은 `ui.state`와 `application`이 함께 쓰므로 `domain.common`(또는 `application.port`)에 둔다.

---

## 6. 구독 기반 UI 상태 관리 및 13화면 라우팅 (`ui`)

### 6.1 상태 수명 4계층

| 수명 범위 | StateStore 구현체 | 보유 상태 (`record`) | 정리 시점 |
| --- | --- | --- | --- |
| **앱 전체 수명** | `SessionStore`<br>`SyncStore`<br>`ThemeStore` | 현재 로그인 사용자(`AuthPrincipal` / `GUEST`), 출처별 동기화 진행률·최근 결과, 현재 `ThemeMode`·해석된 `AppTheme` | 앱 종료 시 |
| **탐색 흐름 수명** | `ExploreStore` | 검색어, 구·군 필터, 업종(`FoodType`), 인증 필터(모범·착한가격·아동급식), 정렬, 페이지 번호, 결과 목록, 선택 `storeId`, 스크롤 Y 오프셋, 갱신 중 플래그 | 앱 종료 시 (상세→뒤로 가기 복원!) |
| **화면/다이얼로그 수명** | `DetailStore`, `AdminStoreEditorStore`, `SettingsStore` 등 | 현재 상세 데이터(매장·메뉴·리뷰·출처), 폼 초안, 인라인 유효성 오류 맵 | `ScreenLifecycle.onLeave()` / `JDialog.dispose()` |
| **영속 상태** | H2 DB (`10 Tables`) | `STORE`, `STORE_OVERRIDE`, `STORE_SOURCE_RECORD`, `SYNC_RUN`, `APP_USER`, `STORE_MANAGER`, `USER_BOOKMARK`, `MENU_ITEM`, `REVIEW`, `SYS_PROPS` | 디스크 영속 |

### 6.2 `EdtStateStore<S>` 동작 규칙
1. **불변 `record` 상태**: 상태 객체에 Swing 컴포넌트, JPA 엔티티, API 토큰/비밀번호 평문을 절대 넣지 않는다.
2. **선택 구독 (`subscribe(selector, listener)`)**:
   - 구독 등록 시 현재 상태의 `selector.apply(current)` 값을 1회 즉시 전달한다.
   - 이후 `update()`마다 이전 선택 값과 새 선택 값을 `Objects.equals`로 비교해 **실제 변경 시에만** 리스너를 호출한다.
3. **재진입 루프 방지**: `update()`로 UI 입력 컴포넌트 값을 반영할 때 `DocumentListener`/`ItemListener`가 다시 컨트롤러를 호출하지 않도록 화면 단에 `boolean syncingFromState` 가드를 둔다.
4. **이전 결과 유지 갱신**: 기존 검색 결과가 있는 상태에서 필터/검색어가 바뀌면 `ExploreState.isRefreshing = true`만 켜고 이전 `items`를 유지해 화면 깜빡임을 방지한다.

### 6.3 Figma 13화면 ↔ `CardLayout` / `JDialog` 매핑

| Figma 화면 | 라우트 / 표시 방식 | 권한 요구 | 핵심 위젯 (`ui.components`) |
| --- | --- | --- | --- |
| `01 · 음식점 탐색` (`11-2`) | `ScreenRoute.Explore` (`CardLayout`) | 전체(비로그인 허용) | `AppShellSidebar`, `SearchField`, `FilterChip`, `RestaurantRow`, `Pagination`, `KakaoMapPanel` |
| `02 · 데이터 동기화` (`11-184`) | `ScreenRoute.DataSync` (`CardLayout`) | 조회 전체 / 실행 `SYSTEM_ADMIN` | `DataSourceCard`, `SyncProgressCard`, `SyncHistoryRow`, `StatusBadge` |
| `03 · 검색 결과 없음` (`11-367`) | `ScreenRoute.Explore` 내 인라인 상태 | 전체 | `StatePanel(State=Empty)` (별도 화면 전환 없음) |
| `04 · 음식점 상세 (메뉴·리뷰)` (`24-261`) | `ScreenRoute.StoreDetail` (`CardLayout`) | 전체 (리뷰 작성은 로그인) | `TabBar`, `CertificationBadges`, `RatingStars`, `MenuItemCard(User)`, `ReviewCard`, `KakaoMapPanel` |
| `05 · 오늘의 추천·즐겨찾기` (`24-445`) | `ScreenRoute.Recommend` (`CardLayout`) | 추천 전체 / 즐겨찾기 로그인 | `CategorySelector`, `Checkbox`, `RandomRecommendCard`, `RestaurantRow` |
| `06 · 로그인` (`24-605`) | `ScreenRoute.Login` (`AuthShell` 좌측) | 비로그인 | `TextField(Text/Password)`, `Checkbox`, `Button` + 오프라인 둘러보기 CTA |
| `07 · 회원가입` (`34-790`) | `ScreenRoute.SignUp` (`AuthShell` 우측) | 비로그인 | `TextField(Text/Password, Error)`, `Button` (로그인↔회원가입 좌우 전환) |
| `08 · 계정 관리·내 리뷰` (`25-508`) | `ScreenRoute.Account` (`CardLayout`) | `USER` 이상 | `TextField`, `ReviewCard(Author)`, 위험 영역 `Button(Danger)` |
| `09 · 관리자 내 매장 관리` (`25-676`) | `ScreenRoute.AdminStores` (`CardLayout`) | `STORE_ADMIN`, `SYSTEM_ADMIN` | `AdminStoreRow`, `StoreOverrideField`, `ComboBox`, `Checkbox`, `TextArea` |
| `10 · 다이얼로그·출처 병합` (`25-829`) | 소유자 지정 `JDialog` 3종 + `DataSync` 병합 뷰 | 역할별 | `SwingDialog`, `RatingStars(Interactive)`, `SourceMergeCard` |
| `11 · 설정·SYS_PROPS·테마` (`38-752`) | `ScreenRoute.Settings` (`CardLayout`) | 테마 전체 / `admin.*`은 `SYSTEM_ADMIN` | `ThemeModeSelector`, `SysPropRow`, `ToastBanner` |
| `12 · 관리자 매장 상세` (`39-846`) | `ScreenRoute.AdminStoreDetail` (`CardLayout`) | 소유 `STORE_ADMIN`, `SYSTEM_ADMIN` | `MenuItemCard(Admin)`, `ReviewCard(Admin)`, `RatingStars` |
| `13 · 앱 정보 · 오픈소스 라이선스` (`44-998`) | `ScreenRoute.Licenses` (`CardLayout`) | 전체(오프라인 열람) | `LicenseItemRow`, `SearchField`, `ToastBanner` (JAR 내 `LICENSE.txt`/고지문 로드) |
| `17 · 회원 · 권한 · 매장 소유권 관리` (`57-1340`) | `ScreenRoute.AdminUsers` (`CardLayout`) | `SYSTEM_ADMIN` 전용 | KPI 카드, 역할 필터, `APP_USER.role` 변경, `STORE_MANAGER` 복수 매장 배정·해제 |
| `18 · 첫 실행 · 빈 카탈로그 · admin 자동 로그인` (`57-1550`) | `ScreenRoute.Explore` 초기 빈 DB 상태 | 전체(`admin` 자동 로그인) | 기본 비밀번호 변경 배너, Flyway `validate` 완료 배지, 3단계 온보딩 CTA |
| `19 · 부팅 · DB 장애 진단 4종` (`59-1340`) | 부팅 전용 `JDialog` 4종 | 부팅 단계 | `APP_LOCK`, `LOCKED_OR_READONLY`, `MIGRATION_MISMATCH`, `SCHEMA_MISMATCH` |
| `20 · 핵심 모달 3종` (`59-1461`) | 소유자 지정 `JDialog` 3종 | 역할별 | 수동 매장 등록(`MANUAL`), API 키 편집(`%` 이중 인코딩 경고), 회원 탈퇴(`WITHDRAWN` 리뷰 보존) |
| `21 · 상세 정보·출처·지도 5종 폴백` (`61-1340`) | `ScreenRoute.StoreDetail` 1번 탭 | 전체 | `STORE_OVERRIDE` 보호 배지, `STORE_SOURCE_RECORD` 비교, `KakaoMapPanel` 5종 폴백 |
| `22 · 상세 리뷰 전체 탭` (`61-1541`) | `ScreenRoute.StoreDetail` 3번 탭 | 전체 (작성은 로그인) | 별점 분포 차트, 정렬/내 리뷰 필터, `"탈퇴한 사용자"` 보존 리뷰 카드 |
| `23 · 탐색 인증 필터·갱신 중·권한별 사이드바` (`65-1340`) | `Explore` 확장 + `AppShellSidebar` 규격 | 전체 4역할 | 인증 배지 4종 필터, `isRefreshing` 인라인 바, `GUEST`/`USER`/`STORE_ADMIN`/`SYSTEM_ADMIN` 메뉴 비교 |
| `24 · 동기화 진행·오류 진단` (`65-1543`) | `ScreenRoute.DataSync` 실행/예외 상태 | 조회 전체 / 실행 `SYSTEM_ADMIN` | `RUNNING` 진행률·취소, `GATEWAY(30)`·`HTTP 429`·`PARTIAL_FAILED` 롤백 진단, `SYNC_RUN` 로그 연결 |
| `28 · 보조 모달 3종·숨긴 매장 복구` (`70-1358`) | 소유자 지정 `JDialog` 3종 + `AdminStores` 숨김 탭 | 역할별 / `SYSTEM_ADMIN` | 비밀번호 변경(`admin` 경고 해제), 로컬 계정 추가, `SYS_PROPS` 속성 추가, `deleted_at` 숨김 해제 복구 |
| `29 · 반응형 1024×700·150% DPI 규격` (`70-1495`) | `MainFrame` 최소 창(`1024×680`) 레이아웃 규격 | 전체 | `184px` 축소 사이드바, 2줄 필터 래핑, `360px` 목록 + `420px` 상세 최소 폭, 한글 줄바꿈 |
| `30 · 런타임 로딩·오류·이미지·종료` (`71-1358`) | 인라인 상태 + `ShutdownCoordinator` 오버레이 | 전체 | 초기 로딩 스켈레톤, 인라인 조회 오류, 이미지 3단계 폴백(원천→시드 더미→JAR SVG), 5단계 우아한 종료 |

> Dark 모드 검증 화면 6종: `14` 탐색(`51-1048`), `15` 상세(`51-1234`), `16` 설정(`51-1313`), `25` 회원·권한 관리(`67-1343`), `26` 동기화 진행·오류(`67-1553`), `27` 로그인(`67-1712`).
> 아이콘·키보드 단축키·포커스 링 규격: [01 · Foundations — Lucide 24종 & 단축키 시트](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=72-2).

---

## 7. 테마 시스템(`ui.theme`), 폰트, 아이콘 및 실시간 Light/Dark 전환

### 7.1 Figma 토큰 → Java 코드 매핑
- Figma `RSIS · Palette` + `RSIS · Semantic`(`Light` / `Dark` 37개 전 토큰 1:1 매핑) + `RSIS · Dimensions` 총 **121개 변수**를 `AppThemePalette` (색상 역할 record)와 `AppThemeMetrics` (간격·반경·컨트롤 크기 상수)로 매핑한다.
- Dark 모드 시각 기준은 [01 · Foundations Dark 시트](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=50-23)와 [04 · Desktop Examples Dark 화면 6종](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS?node-id=51-1048)(`14` 탐색 `51-1048`, `15` 상세 `51-1234`, `16` 설정 `51-1313`, `25` 회원·권한 `67-1343`, `26` 동기화 진행·오류 `67-1553`, `27` 로그인 `67-1712`)을 따른다.
- **절대 규칙**: 화면·위젯 코드에 `new Color(...)`, `new Font(...)`, 임의 px 매직 넘버를 하드코딩하지 않는다.
- **폰트**: `Pretendard` 1.3.9의 4개 웨이트(`Regular`, `Medium`, `SemiBold`, `Bold`)와 `OFL.txt` 라이선스만 `src/main/resources/fonts/pretendard/`에 포함하고, 첫 `JFrame` 생성 전에 `GraphicsEnvironment.registerFont(...)`로 등록한다.
- **아이콘**: 필요한 Lucide SVG만 `src/main/resources/icons/lucide/`에 두고 `AppIcons`가 `jsvg`로 벡터 렌더링하며 현재 테마의 전경색(`Color`)을 동적으로 적용한다.

### 7.2 `LIGHT` / `DARK` / `SYSTEM` 테마 영속화 및 실시간 전환
1. **초기 해석 순서**:
   - 로그인 상태: `SYS_PROPS`의 `user.{userId}.sysprops.appearance.theme` 조회
   - 비로그인 상태: `SYS_PROPS`의 `system.appearance.default_theme` 조회 (기본 `SYSTEM`)
   - 값이 `SYSTEM`이면 `OsThemeDetector.detect()`로 OS 테마(`LIGHT` 또는 `DARK`)를 판정한다.
2. **실시간 전환 파이프라인**:
   - 사용자가 `Widget/ThemeModeSelector`에서 모드를 변경 → `ThemeService.changeMode(principal, mode)`가 `DB Write Executor`로 `SYS_PROPS`에 저장 → EDT에서 `ThemeStore.update(...)` → `AppThemeDefaults.apply(palette)`로 `UIManager` 기본값 갱신 → `SwingUtilities.updateComponentTreeUI(mainFrame)` 호출 및 등록된 커스텀 `ThemeAware` 컴포넌트 재도색.

---

## 8. 영속성 아키텍처 (`infrastructure.persistence`)

### 8.1 경량화 10테이블 및 도메인 경계 구현 규칙
전체 스키마는 [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)을 따른다.

- **물리 FK 허용 (도메인 내부 3개만 JPA `@ManyToOne` / `@JoinColumn` 선언)**:
  1. `StoreOverrideEntity` → `StoreEntity` (`store_id`)
  2. `StoreManagerEntity` → `AppUserEntity` (`user_id`)
  3. `UserBookmarkEntity` → `AppUserEntity` (`user_id`)
- **도메인 간 참조 (JPA 연관관계 금지, 순수 `Long` / `String` 컬럼 매핑)**:
  - `MenuItemEntity.storeId`, `ReviewEntity.storeId`, `ReviewEntity.authorId`, `ReviewEntity.deletedBy`, `StoreManagerEntity.storeId`, `UserBookmarkEntity.storeId`, `StoreSourceRecordEntity.storeId`, `SyncRunEntity.triggeredBy`, `SysPropEntity.ownerUserId`, `SysPropEntity.updatedBy`
  - **효과**: `APP_USER`가 탈퇴(`WITHDRAWN` 또는 물리 삭제)해도 `REVIEW`는 절대 연쇄 삭제되지 않는다. `ReviewService`가 작성자 ID 집합을 `UserRepository.findDisplayNamesByIds(ids)`로 한 번에 조회(N+1 방지)해 미존재/탈퇴 작성자를 `"탈퇴한 사용자"`로 매핑한다.

### 8.2 데이터 소유권 및 병합 우선순위 (`STORE` vs `STORE_OVERRIDE` vs `STORE_SOURCE_RECORD`)
1. **공적 인허가 상태 (`business_status`)**: 공공데이터 출처가 우선하며 관리자가 임의로 덮어쓰지 않는다. 단, 단일 동기화에서 누락됐다는 이유만으로 `CLOSED`로 바꾸지 않고 `last_seen_at`만 기록한다.
2. **관리자 수정 보호 필드 (`STORE_OVERRIDE`)**: `OverrideField` 허용 목록(`business_hours`, `phone`, `description`, `image_url`, `representative_menu`)에 한해 관리자가 수정하면 `STORE_OVERRIDE`에 기록하고 `STORE` 대표값을 갱신한다. 이후 공공데이터 재동기화가 실행될 때 `STORE_OVERRIDE`에 존재하는 필드는 **덮어쓰기를 건너뛴다**.
3. **복수 출처 병합 (`STORE_SOURCE_RECORD`)**:
   - `UNIQUE(source_code, external_key)`로 동일 출처 재수집 중복을 방지한다(`BUSAN_FOOD`는 `UC_SEQ`, `BUSAN_EXEMPLARY`는 정규화 상호·주소·전화번호 조합).
   - `StoreMatcher`가 기존 `STORE`와 유사도를 계산해 임계치 이상이면 자동 `LINKED`, 애매한 구간이면 `store_id = NULL`, `match_status = PENDING_REVIEW`로 저장해 `SYSTEM_ADMIN`이 `Widget/SourceMergeCard`에서 수동 연결/분리한다. `origin_type = MANUAL` 매장은 매칭 후보에서 제외한다.
4. **매장 삭제는 소프트 삭제 (`STORE.deleted_at`, `deleted_by`)**: 물리 삭제하면 논리 참조(`MENU_ITEM`·`REVIEW`·`USER_BOOKMARK`·`STORE_SOURCE_RECORD`)가 고아가 되고, 다음 동기화가 같은 출처 레코드로 매장을 새로 만든다. `deleted_at`이 있는 매장은 검색·추천에서 제외하고, 동기화는 출처 레코드만 갱신하며 매장을 되살리지 않는다.
5. **회원 탈퇴**: `APP_USER` 행은 유지하고 `status = WITHDRAWN` + 개인정보 익명화, `USER_BOOKMARK`·`STORE_MANAGER`·`user.{id}.sysprops.*`는 같은 트랜잭션에서 삭제한다. 따라서 물리 FK 3개의 `ON DELETE` 동작에 의존하지 않는다.

---

## 9. 공공데이터 동기화(Retrofit2) 및 3단계 RBAC · `SYS_PROPS`

### 9.1 Retrofit2 동기화 파이프라인 (네트워크·트랜잭션 완전 분리)

```mermaid
sequenceDiagram
    participant UI as DataSyncPanel (EDT)
    participant Sync as PublicDataSyncService
    participant Sec as SecretResolver
    participant HTTP as HttpExecutor (Retrofit2)
    participant Write as DbWriteExecutor (H2)

    UI->>Sync: startSync(BUSAN_FOOD, principal)
    Sync->>Sync: AccessGuard.requireSystemAdmin() & 중복 실행 락 획득
    Sync->>Sec: resolve("admin.data.api.busan-food.token", "ODCLOUD_API_KEY")
    Sync->>Write: SYNC_RUN(RUNNING) 생성 (짧은 TX #1)
    Sync->>HTTP: 비동기 페이지 수집 시작 (트랜잭션 없음!)
    loop page = 1..totalPages
        HTTP->>HTTP: GatewayHostAllowlistInterceptor & MaskedLoggingInterceptor
        HTTP->>HTTP: Retrofit2 호출 -> DatagoResponseParser.parse()
        HTTP-->>UI: SyncStore 진행률 갱신 (EDT)
    end
    alt 모든 페이지 파싱 성공
        HTTP->>Write: 짧은 TX #2: STORE_SOURCE_RECORD upsert + STORE 대표값 반영(OVERRIDE 보호) + SYNC_RUN(SUCCESS/PARTIAL) 커밋
    else HTTP 429 / 타임아웃 / 원격 오류 / 취소
        HTTP->>Write: 짧은 TX #2: 기존 STORE 카탈로그 유지 + SYNC_RUN(FAILED/CANCELLED, 마스킹된 오류 요약) 기록
    end
    Write-->>UI: SyncStore 완료 반영 & ExploreStore 새로고침 트리거
```

- **호스트 검증 인터셉터**: 요청 전 `url.isHttps()` 및 `url.host().equals("apis.data.go.kr")` 공식 게이트웨이 검증을 통과하지 못하면 요청을 차단한다.
- **마스킹 인터셉터**: OkHttp 로그·예외 메시지·`SYNC_RUN.error_message` 생성 시 `serviceKey=...` 등 쿼리스트링을 완전히 제거한다.

### 9.2 3단계 RBAC (`AccessGuard`) 및 `SYS_PROPS` 권한 매트릭스

| 기능 / 리소스 | 비로그인 (`GUEST`) | 일반 사용자 (`USER`) | 매장 관리자 (`STORE_ADMIN`) | 시스템 관리자 (`SYSTEM_ADMIN`) |
| --- | :---: | :---: | :---: | :---: |
| 탐색·상세·지도·랜덤 추천·동기화 이력 조회 | ✅ | ✅ | ✅ | ✅ |
| 즐겨찾기(`USER_BOOKMARK`) · 본인 리뷰 CRUD | ❌ | ✅ | ✅ | ✅ |
| `user.{본인ID}.sysprops.*` (개인 테마 등) | ❌ (`system.*` 폴백) | ✅ (본인만) | ✅ (본인만) | ✅ (전체) |
| 매장 등록·수정(`STORE_OVERRIDE`)·삭제 | ❌ | ❌ | ✅ (`STORE_MANAGER` 소유 매장만) | ✅ (전체 매장) |
| 매장 메뉴 CRUD · 매장 리뷰 삭제 | ❌ | ❌ | ✅ (소유 매장만) | ✅ (전체 매장) |
| 공공데이터 동기화 실행 · 출처 병합 승인 | ❌ | ❌ | ❌ | ✅ |
| `admin.data.api.*.token` · `system.*` 조회/수정 | ❌ | ❌ | ❌ | ✅ (`is_secret` 마스킹) |

- **최초 `SYSTEM_ADMIN` (`admin / admin` 자동 생성 및 자동 로그인)**: `APP_USER`가 비어 있으면 부팅 시 기본 `SYSTEM_ADMIN` 계정(`admin` / `admin`, PBKDF2 해시 저장)을 자동 생성하고 앱 시작과 함께 자동 로그인 상태로 진입한다(화면 상단에 기본 비밀번호 변경 권장 배너 표시). 이후 회원가입은 `USER`이며, 승격과 `STORE_MANAGER` 소유권 배정은 `SYSTEM_ADMIN` 전용 `ScreenRoute.AdminUsers`에서 처리한다. 동기화(Phase 3)가 이 흐름에 의존하므로 `AuthService`의 기본 `admin` 시드·자동 로그인과 `AccessGuard`는 Phase 3(또는 Phase 1 부트스트랩)에서 먼저 구현한다.
- **비밀번호**: JDK `PBKDF2WithHmacSHA256`, 사용자별 salt, `pbkdf2-sha256$<iterations>$<salt>$<hash>` 형식.
- **보안 경계 아님**: 로컬 H2 파일은 OS 사용자가 직접 수정할 수 있으므로 RBAC는 앱 내 기능 분리 수단이다. `SYS_PROPS` 비밀값은 평문 저장이며 `is_secret`은 마스킹·로그 차단 표시다.

---

## 10. 이미지 캐시 및 카카오 지도 서브시스템

### 10.1 2단계 `ImageService`
- **메모리 캐시 (`LruImageMemoryCache`)**: `LinkedHashMap(16, 0.75f, true)` 기반 접근 순서 LRU. 키는 `(url, targetWidth, targetHeight)`이며 디코딩된 `BufferedImage`의 예상 바이트(`w * h * 4`) 합계가 상한(예: 48MB)을 넘으면 가장 오래 미사용된 항목을 제거한다. 동기화 잠금 안에서는 메모리 조회·갱신만 수행하고 **절대 I/O를 수행하지 않는다**.
- **디스크 캐시**: 이미지 전용 OkHttp `Cache` (`${user.home}/.restaurant-information-system/cache/images/`, 기본 200MB — `system.cache.image.max_mb` 연동). HTTP `ETag`/`Cache-Control` 조건부 재검증과 오프라인 캐시 재사용을 지원한다.
- **중복 요청 병합 & 가시 행 우선**: 동일 `ImageCacheKey`가 이미 다운로드 중이면 `ConcurrentHashMap<ImageCacheKey, CompletableFuture<BufferedImage>>`에 합류한다. `JList` 렌더러는 `getCachedSync()`로 메모리 히트만 즉시 그리고, 미스 시 `loadAsync(..., priority)`를 요청한 뒤 완료 시 **해당 행이 여전히 같은 `storeId`/URL을 표시 중일 때만** 부분 `repaint(cellBounds)`한다.

### 10.2 카카오 지도 (`ui` `KakaoMapPanel` + `infrastructure` `LoopbackMapHttpServer`)
- **지연 초기화**: 앱 부팅 시 바로 JavaFX WebView를 띄우지 않고, 사용자가 상세 패널/지도 탭을 처음 열 때 초기화한다.
- **지연 초기화 시 JavaFX 런타임 유지**: 첫 `JFXPanel` 생성 전에 `Platform.setImplicitExit(false)`를 호출한다. 그렇지 않으면 지도 탭을 닫아 마지막 JavaFX 장면이 사라질 때 런타임이 종료되고, 같은 프로세스에서 재시작할 수 없어 재열기가 실패한다.
- **루프백 서버**: `com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0)`으로 루프백에만 바인딩해 JAR 리소스 `map/kakao-map.html`을 서빙한다. 포트는 `system.kakao.loopback_port`(기본 `18765`)를 사용한다.
  - 카카오 JavaScript 키는 **등록한 도메인(호스트+포트)**에서만 동작한다. 웹뷰가 여는 주소(`MapContentServer.pageUri()`)의 호스트 문자열을 카카오 콘솔 등록값과 일치시키고, `localhost`→`::1` 해석 문제에 대비해 `http://localhost:18765`와 `http://127.0.0.1:18765`를 모두 등록한다.
  - 포트를 바꾸면 카카오 콘솔 등록도 바꿔야 하므로, 포트 충돌 시 임의 포트로 자동 전환하지 않고 ④ 폴백 상태로 안내한다.
- **5종 폴백 상태**: ① 카카오 JS 키 미설정(`NoKey`), ② 네트워크 오프라인/타일 로드 실패(`OfflineFallback`), ③ 일일 쿼터 소진, ④ 루프백 포트 충돌, ⑤ 좌표(`lat/lng`) 누락 시 각각 명확한 안내 문구 + 주소 복사 + (좌표가 있으면) 기본 브라우저 `https://map.kakao.com/link/map/...` 열기 버튼을 제공한다.

---

## 11. 테스트 전략, Fat JAR 패키징 및 단계별 구현 로드맵

### 11.1 결정적(Deterministic) 오프라인 테스트 피라미드
1. **Domain & Application 단위 테스트 (JUnit 6)**: Fake Repository + Fake `PublicDataClient` + Fake `SecretResolver`/`OsThemeDetector`를 주입해 실제 H2·HTTP 없이 RBAC 권한, `STORE_OVERRIDE` 우선순위, 회원 탈퇴 시 리뷰 보존, `SYS_PROPS` 환경변수 우선순위, `EdtStateStore` 선택 구독·중복 알림 차단·해제를 검증한다.
2. **Parser & HTTP 통합 테스트 (`mockwebserver3`)**: 부산맛집/모범음식점 실측 JSON 샘플, 빈 페이지, 원격 오류 코드, HTTP 429, 지연·취소, 공식 게이트웨이 호스트 차단, 로그/오류 인증키 마스킹, 이미지 조건부 캐시(`304 Not Modified`)를 로컬에서 검증한다.
3. **Persistence 통합 테스트 (`@TempDir` H2 파일 DB)**: 빈 폴더에서 Flyway 전체 적용 + Hibernate `validate` → 재시작 시 추가 적용 없음 → 이전 버전까지만 적용된 DB의 업그레이드 → `STORE_SOURCE_RECORD` 중복 방지 → 동기화 중 실패 롤백을 검증한다.
4. **Swing/UI 검증**: `Pretendard` 번들 폰트 로드, `jsvg` Lucide SVG 100%/150% DPI 렌더링, `RequestGate` 역전 응답 무시, Light/Dark 테마 전환 검증.

### 11.2 Fat JAR 패키징 (`shadowJar`)
- 산출물: `build/libs/restaurant-information-system-<version>-all.jar` (Windows/Linux CI 병행 검증).
- 포함 리소스: `META-INF/services/**` 병합(Hibernate/H2/SLF4J), (`persistence.xml`은 사용하지 않고 `HibernatePersistenceConfiguration`으로 Entity 목록을 코드에 명시), Flyway 서비스 디스크립터, `db/migration/*.sql`, `logback.xml`, `fonts/pretendard/*` (4웨이트+라이선스), `icons/lucide/*` (+라이선스), `map/kakao-map.html`, Windows JavaFX 21 네이티브 모듈(카카오 지도 단계).
- 의존성 추가/변경 시 `gradle/libs.versions.toml` 반영 후 `.\gradlew.bat :dependencies --write-locks`로 잠금 파일 동시 갱신.

### 11.3 단계별 구현 로드맵 (`plan.md` 6장 연계)

| Phase | 구현 범위 | 완료 검증 기준 |
| --- | --- | --- |
| **Phase 1 · 코어 기반 & 부트스트랩** | `bootstrap`, 단일 인스턴스 잠금, `AppExecutors`, `DatabaseBootstrap`(Flyway `V1` 10테이블 + `V2` 기본 `SYS_PROPS` → Hibernate `validate`), `EdtStateStore`, `AppTheme`(Light/Dark/System) + `Pretendard`/`AppIcons`, `MainFrame`(`CardLayout` + 6메뉴 사이드바). `Swing/*` 기본 컴포넌트와 `AppIcons`(JSVG)는 쓰는 화면이 생기는 Phase 2부터 필요한 것만 추가 | 빈 사용자 홈에서 Fat JAR 실행 → Flyway 적용·재시작 `validate` 통과 → API 키 없이 앱 오픈 |
| **Phase 2 · 탐색 · 상세 · 추천 · 지도** | `StoreSearchService`, `StoreDetailService`, `StoreRecommendService`, `ImageService`(LRU + OkHttp), `KakaoMapPanel` + `LoopbackMapHttpServer`, 화면 `01`, `03`, `04`, `05` | H2 페이지 검색, 상세→뒤로 가기 상태 복원, 요청 취소, 이미지 캐시 적중, 카카오 지도 및 폴백 동작 |
| **Phase 3 · 공공데이터 동기화 & 설정** | `PublicDataSource` enum + Retrofit2(`BusanFood`, `BusanExemplary`) + 파서 2종 + `StoreMatcher`, 최초 `SYSTEM_ADMIN` 생성·로그인 + `AccessGuard`, `SysPropsService` + `ThemeService`, 화면 `02`, `11`, `10(병합)` | `mockwebserver3` + 실측 JSON 통과, 오프라인 재조회, 중복 방지, `SYS_PROPS` 비밀값 마스킹, Light/Dark 실시간 전환 |
| **Phase 4 · 3단계 계정 · 메뉴 · 리뷰 · 관리자** | `AuthService`, `AccountService`, `AccessGuard`, `MenuManagementService`, `ReviewService`, `AdminStoreService`, 화면 `06`, `07`, `08`, `09`, `10(다이얼로그)`, `12` | `USER`/`STORE_ADMIN`/`SYSTEM_ADMIN` RBAC 테스트, 복수 매장 소유, `STORE_OVERRIDE` 재동기화 보호, 탈퇴 시 리뷰 `"탈퇴한 사용자"` 표기 |
| **Phase 5 · 성능 · DPI · 배포 최종 검증** | Windows 100%/150% DPI·한글 줄바꿈·키보드 포커스 검수, JFR EDT 지연 측정, 빈 폴더 Fat JAR 단독 실행 및 `plan.md` 출시 체크리스트 전 항목 통과 | CI(Ubuntu/Windows) `build` + Windows Fat JAR 단독 실행 검증 완료 |
