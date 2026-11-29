# 🍜 음식점 정보 시스템 (RSIS · Restaurant Information System)

[![Gradle CI](https://github.com/cmsong111/Restaurant-information-system/actions/workflows/gradle-build.yml/badge.svg?branch=refactor-v2)](https://github.com/cmsong111/Restaurant-information-system/actions/workflows/gradle-build.yml)
![Java 17](https://img.shields.io/badge/Java-17-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Swing](https://img.shields.io/badge/UI-Java%20Swing-5382A1?style=flat-square&logo=openjdk&logoColor=white)
![JavaFX](https://img.shields.io/badge/Map-JavaFX%20WebView-2C6EBF?style=flat-square)
![H2](https://img.shields.io/badge/DB-H2%202.5-0E4C92?style=flat-square)
![Hibernate](https://img.shields.io/badge/ORM-Hibernate%207.4-59666C?style=flat-square&logo=hibernate&logoColor=white)
![Flyway](https://img.shields.io/badge/Migration-Flyway-CC0200?style=flat-square&logo=flyway&logoColor=white)
![Gradle](https://img.shields.io/badge/Build-Gradle%209.9-02303A?style=flat-square&logo=gradle&logoColor=white)

**부산 공공데이터로 음식점을 찾고, 메뉴·리뷰·지도를 한 화면에서 보는 오프라인 우선 데스크톱 앱입니다.**
설치형 서버 없이 **Fat JAR 한 개**로 실행되며, 첫 실행 때 사용자 홈에 로컬 H2 DB를 만들고 부산 공공데이터 3종(부산맛집·모범음식점·아동급식카드)을 합친 실측 매장 646곳을 바로 보여줍니다.

> [!NOTE]
> 동의대학교 2022학년도 2학기 **객체지향프로그래밍Ⅱ** 텀프로젝트를 다시 설계한 RSIS v2입니다.
> 기존 프로젝트(v1)는 [`main` 브랜치](https://github.com/cmsong111/Restaurant-information-system/tree/main)에서 볼 수 있습니다.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="./img/v2/explore-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="./img/v2/explore-light.png">
  <img alt="음식점 탐색 화면" src="./img/v2/explore-light.png">
</picture>

---

## 📑 목차

- [주요 기능](#-주요-기능)
- [스크린샷](#-스크린샷)
- [진행 현황](#-진행-현황)
- [빠른 시작](#-빠른-시작)
- [아키텍처](#-아키텍처)
- [기술 스택](#-기술-스택)
- [개발 가이드](#-개발-가이드)
- [v1 → v2 무엇이 바뀌었나](#-v1--v2-무엇이-바뀌었나)
- [문서 · 디자인 · 라이선스](#-문서--디자인--라이선스)

---

## ✨ 주요 기능

| 기능 | 설명 |
| --- | --- |
| 🔎 **음식점 탐색** | 상호·주소 검색, 구·군 / 업종 / 인증(모범·부산맛집·착한가격·아동급식카드) 필터, 영업 중 필터, 정렬·페이지 이동. 입력은 디바운스하고 늦게 도착한 응답은 버립니다. |
| 🏪 **음식점 상세** | 대표 사진, 별점 요약, 출처(공공데이터 `UC_SEQ`)와 최근 확인 시각, **정보·카카오 지도 / 메뉴 / 리뷰** 탭. 리뷰는 정렬·페이지 단위로 조회합니다. |
| 🗺️ **카카오 지도 내장** | JavaFX `WebView` + 루프백 전용 HTTP 서버로 앱 안에 지도와 마커를 표시합니다. 키 없음·쿼터 초과·네트워크 실패·좌표 없음은 원인과 주소 복사·브라우저 열기로 대신합니다. |
| 🎲 **오늘의 추천** | 업종·인증 조건을 고르면 로컬 카탈로그에서 오늘의 음식점을 골라 줍니다. 인터넷 없이도 동작합니다. |
| 👤 **계정 · 리뷰** | 로컬 계정으로 로그인하고, 즐겨찾기와 내 리뷰를 관리합니다. |
| 🛠️ **관리자 기능** | 매장 정보와 메뉴를 관리합니다. 시스템 관리자는 회원 역할을 바꾸고 담당 매장을 배정할 수 있습니다. |
| 🔄 **공공데이터 동기화** | 부산 공공데이터 3종을 수집하고, 출처 병합을 검토하며, 실행 이력에서 추가·갱신·연결·검토 대기·건너뜀 건수를 확인합니다. |
| 🖼️ **사진 캐시** | 메모리 LRU + OkHttp 디스크 캐시, 동일 URL 요청 병합, 보이는 행 우선 로딩. 사진이 없으면 대체 이미지로 표시합니다. |
| 🌗 **Light / Dark 테마** | Figma 디자인 토큰을 1:1로 옮긴 자체 테마. OS 설정을 따르는 `SYSTEM` 모드를 지원합니다. |
| 📐 **반응형 레이아웃** | 최소 창 1024×700, Windows 150% 배율, 한글 줄바꿈을 기준으로 배치합니다. |
| 💾 **오프라인 우선** | Flyway로 스키마·초기 데이터를 적용하고 Hibernate는 `validate`만 합니다. DB 잠김·마이그레이션 실패는 경로와 함께 안내합니다. |
| 📜 **오픈소스 고지** | Pretendard·Lucide·OpenJFX 등 배포물에 포함된 라이선스를 앱 안에서 바로 읽을 수 있습니다. |

---

## 📸 스크린샷

> 아래 화면은 임시 DB에서 실제 앱을 실행해 캡처했습니다(`.\gradlew.bat readmeScreenshots`). GitHub 테마에 따라 Light·Dark 화면이 전환됩니다.

### 음식점 상세

| 메뉴 | 정보 · 카카오 지도 | 리뷰 |
| :---: | :---: | :---: |
| <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/detail-menu-dark.png"><source media="(prefers-color-scheme: light)" srcset="./img/v2/detail-menu-light.png"><img alt="상세 - 메뉴" src="./img/v2/detail-menu-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/detail-info-dark.png"><source media="(prefers-color-scheme: light)" srcset="./img/v2/detail-info-light.png"><img alt="상세 - 정보·지도" src="./img/v2/detail-info-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/detail-review-dark.png"><source media="(prefers-color-scheme: light)" srcset="./img/v2/detail-review-light.png"><img alt="상세 - 리뷰" src="./img/v2/detail-review-light.png"></picture> |

### 오늘의 추천 · 오픈소스 라이선스

| 오늘의 추천 | 앱 정보 · 오픈소스 라이선스 |
| :---: | :---: |
| <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/recommend-dark.png"><source media="(prefers-color-scheme: light)" srcset="./img/v2/recommend-light.png"><img alt="오늘의 추천" src="./img/v2/recommend-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/licenses-dark.png"><source media="(prefers-color-scheme: light)" srcset="./img/v2/licenses-light.png"><img alt="오픈소스 라이선스" src="./img/v2/licenses-light.png"></picture> |

### 데이터 동기화 · 시스템 설정

| 데이터 동기화 | 시스템 설정 |
| :---: | :---: |
| <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/sync-dark.png"><img alt="데이터 동기화와 출처 병합 검토" src="./img/v2/sync-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/settings-dark.png"><img alt="테마와 시스템 설정" src="./img/v2/settings-light.png"></picture> |

### 매장 · 회원 관리

| 매장 관리 | 관리자 매장 상세 | 회원·권한·매장 소유권 |
| :---: | :---: | :---: |
| <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/admin-stores-dark.png"><img alt="관리 매장 목록과 정보 수정" src="./img/v2/admin-stores-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/admin-store-detail-dark.png"><img alt="관리자 매장 상세의 메뉴·리뷰 관리" src="./img/v2/admin-store-detail-light.png"></picture> | <picture><source media="(prefers-color-scheme: dark)" srcset="./img/v2/admin-members-dark.png"><img alt="회원 역할과 담당 매장 배정" src="./img/v2/admin-members-light.png"></picture> |

<details>
<summary><b>최소 창 크기(1024×700)에서의 탐색 화면</b></summary>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="./img/v2/explore-compact-1024-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="./img/v2/explore-compact-1024-light.png">
  <img alt="탐색 - 1024" src="./img/v2/explore-compact-1024-light.png">
</picture>

</details>

---

## 🚧 진행 현황

전체 계획과 출시 확인 목록은 [plan.md](./plan.md) 6장을 따릅니다.

| 단계 | 내용 | 상태 |
| --- | --- | :---: |
| 1. 실행 기반 | UTF-8 Gradle 빌드, 단일 `JFrame` + `CardLayout`, 작업 실행기, 중복 실행 방지, Flyway `V1`·`V2` + Hibernate `validate`, 우아한 종료 | ✅ |
| 2. 탐색 · 상세 · 추천 | 자체 테마·공통 컴포넌트, H2 검색, 상세(메뉴·리뷰·출처), 뒤로 가기 상태 복원, 사진 캐시, 오늘의 추천, 카카오 지도, 초기 데이터 `V3~V5` | ✅ |
| 3. 공공데이터 동기화 | 3개 출처 수집, 이력 및 누락 표시, 출처 병합 검토, 재시도 | ✅ |
| 4. 계정 · 메뉴 · 리뷰 · 관리 | 로컬 계정, 리뷰 작성과 수정, 매장 관리, 회원 역할·매장 소유권 관리, 테마 설정 저장 | ✅ |
| 5. 배포 | Windows·Linux CI 통과, Windows 실행 검증, 레거시 코드 제거 | `v2.0.0` 배포 준비 |

---

## 🚀 빠른 시작

### 요구 사항

- **Java 17** (빌드는 Gradle Wrapper가 Java 17 툴체인을 사용합니다)
- Windows 또는 Linux 데스크톱 환경. Fat JAR에는 빌드한 OS와 CPU 아키텍처용 JavaFX 네이티브 모듈이 들어갑니다.

### 배포 JAR 실행

GitHub에서 배포 JAR를 받을 때는 **운영체제와 CPU 아키텍처에 맞는 파일 하나**를 선택하세요. `v2.0.0` 배포 대상은 Windows x64와 Linux x64입니다. [GitHub Releases](https://github.com/cmsong111/Restaurant-information-system/releases)

```powershell
# Windows x64
java -jar .\restaurant-information-system-2.0.0-windows-x64.jar
```

```bash
# Linux x64
java -jar restaurant-information-system-2.0.0-linux-x64.jar
```

첫 실행 때 로컬 DB와 초기 매장 데이터가 자동으로 준비됩니다. API 키는 공공데이터 동기화와 앱 내 지도에 필요합니다.

### 소스에서 빌드

```powershell
# Windows (PowerShell)
.\gradlew.bat clean test shadowJar
java -jar ".\build\libs\restaurant-information-system-2.0.0-SNAPSHOT-all.jar"
```

```bash
# Linux / macOS
./gradlew clean test shadowJar
java -jar build/libs/restaurant-information-system-2.0.0-SNAPSHOT-all.jar
```

CI는 `ubuntu-latest`·`windows-latest`에서 각각 빌드하고 두 OS용 Fat JAR를 산출물로 올립니다. `v2.0.0`처럼 `vMAJOR.MINOR.PATCH` 형식의 태그를 푸시하면 해당 태그 기준으로 빌드합니다. 두 작업이 모두 통과하면 태그 버전이 들어간 JAR 두 개를 GitHub Release에 올립니다.

### 실행 시 만들어지는 파일

| 경로 | 용도 | 바꾸는 방법 |
| --- | --- | --- |
| `~/h2/restaurant-information-system.mv.db` | 로컬 H2 DB | `-Drsis.db.path=...` 또는 `RSIS_DB_PATH` |
| `~/.restaurant-information-system/` | 이미지 캐시(`cache/images`), 로그, 실행 잠금(`app.lock`) | `-Drsis.home=...` 또는 `RSIS_HOME` |

### 환경 변수

API 키 없이도 앱은 열리고 저장된 데이터를 조회할 수 있습니다. 값은 **환경 변수 → 로컬 H2 `SYS_PROPS`** 순서로 읽습니다. 형식은 [.env.template](./.env.template)을 참고하세요.

| 변수 | 설명 |
| --- | --- |
| `KAKAO_JS_KEY` | 카카오 지도 JavaScript 키 (없으면 지도 대신 주소·안내 표시) |
| `KAKAO_LOOPBACK_PORT` | 지도용 루프백 포트 (기본 `18765`) |
| `ODCLOUD_API_KEY` | 공공데이터포털 인증키 (동기화 단계에서 사용) |
| `RSIS_IMAGE_CACHE_MAX_MB` | 이미지 디스크 캐시 상한 (기본 200MB) |

> [!CAUTION]
> `.env`와 인증키 파일은 커밋하지 마세요. 앱은 로그·예외·실행 이력에서 인증키와 쿼리스트링을 지웁니다.

### 🗺️ 앱 내 카카오 지도 설정

1. [카카오 개발자 콘솔](https://developers.kakao.com/)에서 카카오맵을 활성화하고, JavaScript 키의 SDK 도메인에 `http://127.0.0.1:18765`를 등록합니다.
2. `KAKAO_JS_KEY`를 설정합니다. 비어 있으면 로컬 H2의 `admin.data.api.kakao-map.js_key`를 읽습니다.
3. 앱을 실행해 탐색에서 음식점을 선택하거나 상세 화면의 **정보 · 카카오 지도** 탭을 열면 위치가 표시됩니다.

- 포트를 바꾸려면 `KAKAO_LOOPBACK_PORT` 또는 `system.kakao.loopback_port`를 바꾸고, 카카오 콘솔에도 같은 포트를 등록합니다.
- 지도 연결에 실패해도 주소를 복사할 수 있고, 좌표가 있으면 브라우저에서 카카오맵을 열 수 있습니다. [카카오 지도 Web API 가이드](https://apis.map.kakao.com/web/guide/)
- Fat JAR에서 지도를 처음 열 때 JavaFX가 `Unsupported JavaFX configuration: classes were loaded from 'unnamed module'` 경고를 출력할 수 있으며 동작에는 영향이 없습니다. [OpenJFX 안내](https://openjfx.io/openjfx-docs/modular.html)

---

## 🏛️ 아키텍처

애플리케이션 코드는 `org.example.rsis` 아래 **5계층**에 있습니다. 상세 설계는 [ARCHITECTURE.md](./ARCHITECTURE.md)에서, 기존 MVC 코드는 Git 이력에서 확인할 수 있습니다.

### 계층 구조와 의존 방향

```mermaid
flowchart TB
    subgraph BOOT["bootstrap · 조립과 수명 주기"]
        APP["RsisApplication<br/>생성자 DI 조립"]
        EXEC["AppExecutors"]
        SHUT["ShutdownCoordinator"]
        DBB["DatabaseBootstrap<br/>Flyway → validate"]
    end

    subgraph UI["ui · 단일 JFrame + CardLayout"]
        SCREEN["Screens<br/>탐색 · 상세 · 추천 · 설정 · 라이선스"]
        CTRL["Controllers"]
        STATE["EdtStateStore #lt;record#gt;<br/>selector 구독"]
        THEME["ui.theme · ui.components"]
    end

    subgraph APPL["application · 유스케이스 + 포트"]
        SVC["StoreSearchService<br/>StoreDetailService<br/>StoreRecommendService"]
        PORT["Ports<br/>Repository · ImageService<br/>MapContentServer · DatagoResponseParser"]
    end

    subgraph DOM["domain · 순수 Java 17 record"]
        MODEL["StoreSummary · StoreDetail<br/>MenuItem · Review · PublicDataSource"]
    end

    subgraph INFRA["infrastructure · 어댑터"]
        JPA["Hibernate + H2<br/>Jpa*Repository"]
        IMG["DefaultImageService<br/>LRU + OkHttp Cache"]
        MAP["LoopbackMapHttpServer<br/>127.0.0.1 전용"]
        PARSER["BusanFoodResponseParser"]
    end

    BOOT -. 조립 .-> UI
    BOOT -. 조립 .-> APPL
    BOOT -. 조립 .-> INFRA
    SCREEN --> CTRL --> STATE
    CTRL --> SVC
    SVC --> PORT
    SVC --> MODEL
    JPA -. 구현 .-> PORT
    IMG -. 구현 .-> PORT
    MAP -. 구현 .-> PORT
    PARSER -. 구현 .-> PORT
    INFRA --> MODEL
```

- 의존 방향은 `ui → application → domain ← infrastructure`로 고정하고, `bootstrap`만 모든 계층을 알고 조립합니다.
- JPA Entity, Retrofit 응답, Jackson `JsonNode`는 `infrastructure` 밖으로 나가지 않습니다. 화면은 불변 `record`만 받습니다.
- `application` 서비스는 Fake 저장소를 주입해 HTTP·H2 없이 단위 테스트합니다.

### 단방향 상태 흐름

화면은 **이벤트 → 컨트롤러 → 서비스(백그라운드) → 다음 상태 → 화면 반영** 순서로만 바뀝니다.

```mermaid
sequenceDiagram
    autonumber
    actor User as 사용자
    participant View as ExploreScreen (EDT)
    participant Ctrl as ExploreController
    participant Gate as RequestGate
    participant Read as DB Read 실행기
    participant Svc as StoreSearchService
    participant Store as EdtStateStore

    User->>View: 검색어 입력 / 필터 클릭
    View->>Ctrl: changeQuery() — 입력은 180ms 디바운스
    Ctrl->>Store: phase = REFRESHING (이전 결과 유지)
    Ctrl->>Gate: nextToken() — 이전 요청 취소
    Ctrl->>Read: submit(search)
    Read->>Svc: search(criteria, page)
    Svc-->>Read: PageResult (StoreSummary 목록)
    Read-->>Ctrl: invokeLater(결과, token)
    alt token이 최신
        Ctrl->>Store: update(결과, phase = READY)
        Store-->>View: 바뀐 selector 값만 알림
    else 늦게 도착한 응답
        Ctrl-->>Ctrl: 버림
    end
```

### 스레딩 모델

EDT에서는 네트워크·DB·파일 I/O·원격 이미지 디코딩을 하지 않습니다.

```mermaid
flowchart LR
    EDT["🎨 Swing EDT<br/>입력 · 상태 갱신 · 그리기"]
    READ["📖 DB Read ×3<br/>검색 · 상세 · 리뷰"]
    WRITE["✍️ DB Write ×1<br/>짧은 트랜잭션 커밋"]
    HTTP["🌐 HTTP ×3<br/>공공 API · 지도 확인"]
    IMAGE["🖼️ Image<br/>다운로드 · 디코딩 (상한 있는 큐)"]
    FX["🗺️ JavaFX Thread<br/>WebView 지도"]
    H2[("H2 파일 DB")]
    NET(("인터넷"))

    EDT -- submit --> READ & WRITE & HTTP & IMAGE
    READ & WRITE & HTTP & IMAGE -- invokeLater --> EDT
    EDT <-- Platform.runLater --> FX
    READ & WRITE --> H2
    HTTP & IMAGE --> NET
```

### 부팅과 종료

```mermaid
flowchart LR
    subgraph START["시작"]
        direction TB
        S1["단일 인스턴스 잠금<br/>app.lock"] --> S2["Flyway migrate<br/>V1 스키마 · V2 설정·admin · V3 매장 · V4 메뉴 · V5 리뷰"]
        S2 --> S3["Hibernate validate<br/>EntityManagerFactory"]
        S3 --> S4["Pretendard · Lucide 로드<br/>OS 테마 판정"]
        S4 --> S5["EDT: 테마 적용<br/>MainFrame 표시"]
    end
    subgraph STOP["종료 (rsis-shutdown 스레드)"]
        direction TB
        E1["신규 작업 차단"] --> E2["화면 정리 · 구독 해제"]
        E2 --> E3["WebView · 루프백 서버<br/>JavaFX 종료"]
        E3 --> E4["이미지 캐시 · 실행기 종료"]
        E4 --> E5["DB 종료 · 잠금 해제"]
    end
    START ~~~ STOP
```

DB가 잠겨 있거나 마이그레이션·스키마 검증에 실패하면 원인과 DB 경로를 안내하고 안전하게 종료합니다.

### 데이터 모델 (H2 · 10 테이블)

전체 컬럼은 [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)과 [V1 마이그레이션](./src/main/resources/db/migration/V1__create_schema.sql)을 기준으로 합니다.
물리 FK는 **같은 도메인 안의 3개**(실선)만 두고, 도메인 사이는 논리 ID(점선)로 느슨하게 연결합니다. 그래서 회원이 탈퇴해도 리뷰는 남고 `"탈퇴한 사용자"`로 표시됩니다.

```mermaid
erDiagram
    STORE ||--o{ STORE_OVERRIDE : "관리자 수정 (FK)"
    APP_USER ||--o{ STORE_MANAGER : "매장 소유 (FK)"
    APP_USER ||--o{ USER_BOOKMARK : "즐겨찾기 (FK)"

    STORE ||..o{ STORE_SOURCE_RECORD : "출처별 원천값"
    STORE ||..o{ MENU_ITEM : "메뉴"
    STORE ||..o{ REVIEW : "리뷰"
    STORE ||..o{ STORE_MANAGER : "store_id"
    STORE ||..o{ USER_BOOKMARK : "store_id"
    APP_USER ||..o{ REVIEW : "author_id"

    STORE {
        bigint id PK
        varchar name
        varchar road_address
        varchar category_code
        varchar business_status
        double latitude
        double longitude
        boolean is_exemplary
        boolean is_good_price
        boolean is_kids_card
        boolean is_busan_food
        timestamp deleted_at
    }
    STORE_SOURCE_RECORD {
        bigint id PK
        varchar source_code
        varchar external_key
        bigint store_id
        varchar match_status
    }
    SYNC_RUN {
        bigint id PK
        varchar source_code
        varchar status
        varchar error_message
    }
    SYS_PROPS {
        varchar prop_key PK
        varchar scope_type
        boolean is_secret
    }
    APP_USER {
        bigint id PK
        varchar email
        varchar role
        varchar status
    }
    REVIEW {
        bigint id PK
        bigint store_id
        bigint author_id
        int rating
    }
```

- `STORE`(검색용 대표값)와 `STORE_SOURCE_RECORD`(출처별 원천값)를 분리하고, 재동기화가 `STORE_OVERRIDE`·메뉴·리뷰를 덮어쓰지 않습니다.
- 공공 API 주소·파서·토큰 키 같은 정적 스펙은 DB가 아닌 `PublicDataSource` enum에서 관리합니다.
- 권한은 `USER` / `STORE_ADMIN` / `SYSTEM_ADMIN` 3단계입니다. 초기 데이터에는 `admin`(SYSTEM_ADMIN)과 `user1`~`user50` 계정이 들어 있습니다(비밀번호는 아이디와 같고 PBKDF2 해시로 저장).

### 패키지 구조

```text
src/main/java/org/example/rsis/
├── RsisApplication.java     # Fat JAR 진입점 · 생성자 DI 조립
├── bootstrap/               # AppPaths, AppExecutors, DatabaseBootstrap, ShutdownCoordinator, SingleInstanceLock
├── domain/                  # common · store · menu · review · settings · sync (불변 record와 규칙)
├── application/
│   ├── port/                # persistence · media · map · external · system 포트 인터페이스
│   ├── store/               # StoreSearchService, StoreDetailService, StoreRecommendService
│   └── sync/                # CatalogImportService
├── infrastructure/
│   ├── persistence/         # JPA Entity, Jpa*Repository, JpaTransactionRunner
│   ├── media/               # DefaultImageService, LruImageMemoryCache
│   ├── map/                 # LoopbackMapHttpServer
│   ├── external/datago/     # BusanFoodResponseParser
│   └── system/              # 브라우저 열기, OS 테마 감지
└── ui/
    ├── navigation/          # MainFrame, CardLayoutRouter, ScreenRoute, NavSection
    ├── state/               # EdtStateStore, RequestGate, CompositeSubscription
    ├── theme/               # AppTheme, AppThemeDefaults, AppFonts, AppIcons
    ├── components/          # base(버튼·검색창·칩·탭·페이지네이션…) · widget(사이드바·목록·지도·리뷰 카드…)
    └── screens/             # explore · detail · recommend · settings · about

src/main/resources/
├── db/migration/            # V1 스키마 · V2 SYS_PROPS·admin · V3 매장 · V4 메뉴 · V5 계정·리뷰
├── fonts/pretendard/        # Pretendard 4웨이트 + 라이선스
├── icons/lucide/            # 필요한 Lucide SVG만 + 라이선스
├── map/kakao-map.html       # 루프백 서버가 제공하는 지도 페이지
└── licenses/                # OpenJFX 고지
```

---

## 🧰 기술 스택

| 분류 | 사용 기술 |
| --- | --- |
| 언어 · 빌드 | Java 17, Gradle 9.9 Wrapper, Shadow 9.6 (Fat JAR), 의존성 잠금 |
| UI | Java Swing (자체 테마), JSVG 2.2 (Lucide 아이콘), Pretendard 1.3.9 |
| 지도 | JavaFX 21 `JFXPanel` + `WebView`, JDK `HttpServer`, Kakao Maps JavaScript SDK |
| 영속성 | H2 2.5 (파일 DB), Hibernate ORM 7.4 (Jakarta Persistence), Flyway 13 |
| 네트워크 | Retrofit 3, OkHttp 5 (디스크 캐시), Jackson 2.23 |
| 로깅 | SLF4J 2 + Logback 1.6 |
| 테스트 | JUnit 6, OkHttp `mockwebserver3`, 임시 H2 파일 DB |
| 코드 | Lombok (`@Getter`·`@Setter`·`@NoArgsConstructor`만 사용) |

모든 버전은 [gradle/libs.versions.toml](./gradle/libs.versions.toml)에서 관리합니다.

---

## 🛠️ 개발 가이드

```powershell
.\gradlew.bat test                    # 네트워크 없이 결정적으로 통과하는 단위·H2 통합 테스트
.\gradlew.bat build                   # 테스트 + Fat JAR
.\gradlew.bat componentGallery        # 공통 컴포넌트 Light/Dark PNG → build/component-gallery/
.\gradlew.bat exploreGallery          # 탐색 화면 상황별 PNG(빈 결과·오류·최소 창) → build/screen-gallery/
.\gradlew.bat detailGallery           # 상세 화면 상황별 PNG → build/screen-gallery/
.\gradlew.bat readmeScreenshots       # 실제 앱을 띄워 README 스크린샷 캡처 → img/v2/
```

- 의존성을 바꾸면 `.\gradlew.bat :dependencies --write-locks`로 잠금 파일을 갱신해 함께 커밋합니다.
- 스키마 변경은 커밋된 마이그레이션을 고치지 않고 `V{번호}__{설명}.sql`을 새로 추가합니다.
- `readmeScreenshots`는 데스크톱에서 임시 H2 DB를 사용하며 카카오 지도는 키 미설정 상태로 표시합니다. 캡처 중에는 앱 창을 가리지 마세요.
- 에이전트·기여 규칙은 [AGENTS.md](./AGENTS.md)를 따릅니다.

---

## 🔁 v1 → v2 무엇이 바뀌었나

| | v1 (`main`) | v2 (`refactor-v2`) |
| --- | --- | --- |
| 구조 | MVC 패키지(model·view·controller·common) | 5계층(bootstrap·domain·application·infrastructure·ui) + 생성자 DI |
| 데이터 | 별도 백엔드 서버에 의존 | 로컬 H2 + Flyway, 공공데이터 동기화, 오프라인 조회 |
| 창 | 화면마다 `JFrame`, 별도 로딩 창 | 단일 `JFrame` + `CardLayout`, 인라인 로딩·빈 결과·오류 |
| 레이아웃 | 절대 좌표(`setBounds`) | 레이아웃 매니저, 1024×700 · 150% DPI 대응 |
| 스레딩 | EDT에서 동기 HTTP·이미지 로딩 | 용도별 실행기, 요청 취소·최신성 검사 |
| 디자인 | 기본 Swing 룩 | Figma 디자인 시스템 기반 Light/Dark 테마 |
| 배포 | IDE 실행 | 단일 Fat JAR, CI(Windows·Ubuntu) |

<details>
<summary>v1 화면 보기</summary>

v1 화면과 소개는 [`main` 브랜치 README](https://github.com/cmsong111/Restaurant-information-system/tree/main)에서 볼 수 있습니다.

</details>

---

## 📚 문서 · 디자인 · 라이선스

- **설계 문서**: [plan.md](./plan.md)(요구사항·API 실측·출시 기준) · [ARCHITECTURE.md](./ARCHITECTURE.md)(구현 기준 아키텍처) · [docs/rsis-tobe.erd.json](./docs/rsis-tobe.erd.json)(TO-BE ERD)
- **디자인 시스템**: [RSIS Figma](https://www.figma.com/design/26dro9nlRAhnZ4harI1uVD/RSIS) — Foundations(토큰 121개) · Swing Base Components 15종 · Feature Widgets 20종 · Desktop Examples 30종
- **데이터 출처**: [공공데이터포털 · 부산광역시 부산맛집정보 서비스](https://www.data.go.kr/data/15063472/openapi.do). 초기 데이터의 메뉴 일부와 리뷰는 고정 시드로 만든 가상 데이터입니다.
- **포함된 서드파티**: [Pretendard](https://github.com/orioncactus/pretendard) (SIL OFL 1.1) · [Lucide](https://lucide.dev/) (ISC) · [OpenJFX](https://openjfx.io/) (GPLv2 + Classpath Exception). 고지문은 앱의 **시스템 설정 → 오픈소스 라이선스 보기**에서 확인할 수 있습니다.
