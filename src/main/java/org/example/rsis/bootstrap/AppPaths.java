package org.example.rsis.bootstrap;

import java.nio.file.Path;
import java.util.Objects;

/**
 * 앱이 사용하는 파일 경로를 한곳에서 결정한다.
 *
 * <ul>
 *   <li>DB: {@code -Drsis.db.path} → 환경변수 {@code RSIS_DB_PATH} → {@code ${user.home}/h2/restaurant-information-system}</li>
 *   <li>앱 홈(캐시·로그·잠금 파일): {@code -Drsis.home} → 환경변수 {@code RSIS_HOME} → {@code ${user.home}/.restaurant-information-system}</li>
 * </ul>
 *
 * <p>DB 경로는 H2 규칙대로 확장자({@code .mv.db})를 뺀 기본 이름이다. 테스트는 생성자로 임시 경로를 주입한다.
 */
public record AppPaths(Path databaseBasePath, Path appHome) {

    public static final String DB_PATH_PROPERTY = "rsis.db.path";
    public static final String DB_PATH_ENV = "RSIS_DB_PATH";
    public static final String APP_HOME_PROPERTY = "rsis.home";
    public static final String APP_HOME_ENV = "RSIS_HOME";

    public AppPaths {
        Objects.requireNonNull(databaseBasePath, "databaseBasePath");
        Objects.requireNonNull(appHome, "appHome");
        databaseBasePath = databaseBasePath.toAbsolutePath().normalize();
        appHome = appHome.toAbsolutePath().normalize();
    }

    public static AppPaths fromEnvironment() {
        Path userHome = Path.of(System.getProperty("user.home"));
        Path db = firstNonBlank(System.getProperty(DB_PATH_PROPERTY), System.getenv(DB_PATH_ENV))
                .map(Path::of)
                .orElse(userHome.resolve("h2").resolve("restaurant-information-system"));
        Path home = firstNonBlank(System.getProperty(APP_HOME_PROPERTY), System.getenv(APP_HOME_ENV))
                .map(Path::of)
                .orElse(userHome.resolve(".restaurant-information-system"));
        return new AppPaths(db, home);
    }

    /** H2 JDBC URL. 파일 DB만 사용하며, 마지막 연결이 닫히면 DB도 닫힌다. */
    public String jdbcUrl() {
        return "jdbc:h2:file:" + databaseBasePath;
    }

    /** 사용자에게 보여 줄 실제 DB 파일 경로. */
    public Path databaseFile() {
        return databaseBasePath.resolveSibling(databaseBasePath.getFileName() + ".mv.db");
    }

    public Path imageCacheDir() {
        return appHome.resolve("cache").resolve("images");
    }

    public Path logDir() {
        return appHome.resolve("logs");
    }

    public Path instanceLockFile() {
        return appHome.resolve("app.lock");
    }

    private static java.util.Optional<String> firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return java.util.Optional.of(value.trim());
            }
        }
        return java.util.Optional.empty();
    }
}
