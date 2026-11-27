package org.example.rsis.bootstrap;

import java.nio.file.Path;
import java.util.Objects;

/**
 * DB를 열 수 없을 때 사용자에게 보여 줄 원인 분류와 DB 경로를 담는다.
 * 메시지에는 JDBC URL의 인증 정보나 SYS_PROPS 값이 들어가지 않게 한다.
 */
public final class DatabaseInitFailure extends RuntimeException {

    public enum Kind {
        /** 다른 프로세스가 DB를 열고 있거나 파일·폴더에 쓸 수 없다. */
        LOCKED_OR_READONLY,
        /** 마이그레이션 SQL 실행 중 실패했다. H2 DDL은 자동 커밋되므로 일부만 적용됐을 수 있다. */
        MIGRATION_FAILED,
        /** 적용된 마이그레이션의 체크섬이 바뀌었거나 DB가 앱보다 새 버전이다. */
        MIGRATION_MISMATCH,
        /** Flyway 적용 후에도 Entity 매핑과 스키마가 맞지 않는다(개발 중 버그). */
        SCHEMA_MISMATCH,
        UNKNOWN
    }

    private final Kind kind;
    private final Path databaseFile;

    public DatabaseInitFailure(Kind kind, Path databaseFile, Throwable cause) {
        super(kind + " (" + databaseFile + ")", cause);
        this.kind = Objects.requireNonNull(kind, "kind");
        this.databaseFile = Objects.requireNonNull(databaseFile, "databaseFile");
    }

    public Kind kind() {
        return kind;
    }

    public Path databaseFile() {
        return databaseFile;
    }
}
