# 음식점 정보 시스템 (Restaurant Information System)

![Swing GUI](https://img.shields.io/badge/Swing%20GUI-000000.svg?style=for-the-badge&logo=openjdk&logoColor=white)


> 해당 프로젝트는 동의대학교 2022학년도 2학기 객체지향프로그래밍Ⅱ 수업의 텀프로젝트로 진행되었습니다.
>
> 해당 브런치는 리팩토링된 브런치로써 기존 프로젝트는 [여기](https://github.com/cmsong111/Restaurant-information-system/tree/main)에서 확인하실 수 있습니다.


![메인화면](./img/capture1.png)

## 앱 내 카카오 지도 (refactor-v2)

1. 카카오 개발자 콘솔에서 카카오맵을 활성화하고 JavaScript 키의 SDK 도메인에 `http://127.0.0.1:18765`를 등록합니다.
2. 앱 실행 환경에 `KAKAO_JS_KEY`를 설정합니다. 환경변수가 비어 있으면 로컬 H2의 `admin.data.api.kakao-map.js_key`를 읽습니다.
3. Windows에서 Java 17로 `java -jar build/libs/restaurant-information-system-2.0.0-SNAPSHOT-all.jar`를 실행합니다. 탐색에서 음식점을 선택하거나 상세 화면의 **메뉴**, **정보 · 카카오 지도** 탭을 열면 매장 위치가 표시됩니다.

지도 포트를 바꾸려면 `KAKAO_LOOPBACK_PORT` 또는 로컬 설정 `system.kakao.loopback_port`를 변경하고, 카카오에 같은 포트로 SDK 도메인을 등록합니다. 지도 연결에 실패해도 화면에서 주소를 복사할 수 있으며, 좌표가 있으면 브라우저에서 카카오맵을 열 수 있습니다. [카카오 지도 Web API 가이드](https://apis.map.kakao.com/web/guide/)

단일 Fat JAR에서는 지도를 처음 열 때 JavaFX가 `Unsupported JavaFX configuration: classes were loaded from 'unnamed module'` 경고를 출력할 수 있습니다. 지도 연결 결과는 지도 영역에서 확인합니다. OpenJFX와 WebKit 고지는 **시스템 설정 → 오픈소스 라이선스 보기**에서 읽을 수 있습니다. [OpenJFX Fat JAR 안내](https://openjfx.io/openjfx-docs/modular.html) · [OpenJFX 배포본](https://gluonhq.com/products/javafx/)

# 📌 프로젝트 소개

**음식점 정보 시스템은 음식점의 정보를 관리하는 시스템입니다.**

해당 시스템은 음식점의 정보를 등록, 수정, 삭제, 검색할 수 있으며, 음식점의 정보는 음식점의 이름, 주소, 전화번호, 음식점의 메뉴, 가격, 음식점의 리뷰, 평점으로 구성되어 있습니다.

또한, 해당 시스템은 음식점의 정보를 서버에 저장하고, 서버에 저장된 음식점의 정보를 불러올 수 있습니다.

서버는 [음식점 정보 시스템 백엔드 시스템](https://github.com/cmsong111/Restaurant-information-system-server)과 통신하도록 구현되었습니다.

# 📌 프로젝트 아키텍쳐

해당 프로젝트는 Java Swing 라이브러리를 활용하여 개발되었습니다.

따라서 다음과 같이 MVC 패턴을 적용하여 구현되었습니다.

![패키지](./img/package.png)

- **Model**: 데이터를 처리하는 클래스를 모아놓은 패키지
- **View**: 사용자에게 보여지는 화면을 구성하는 클래스를 모아놓은 패키지
- **Controller**: 사용자의 입력을 받아 Model과 View를 연결하는 클래스를 모아놓은 패키지
- **Common**: 공통으로 사용되는 리소스 및 클래스를 모아놓은 패키지

# 📌 프로젝트에 적용된 라이브버리

- **Retrofit2**: 서버와 통신을 위한 라이브러리
    - **Jackson**: Java와 Kotlin 객체의 JSON 직렬화·역직렬화
- **SLF4J**: 로깅을 위한 라이브러리
    - **Logback**: SLF4J의 구현체
- **Lombok**: 코드를 간결하게 작성하기 위한 라이브러리
  - 새 Java 코드(JPA Entity 등)는 `@Getter`·`@Setter`·`@NoArgsConstructor(access = PROTECTED)`만 사용하고 `@Data`·`@ToString`·`@EqualsAndHashCode`는 사용하지 않습니다.
