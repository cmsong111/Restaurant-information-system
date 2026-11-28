package org.example.rsis.bootstrap;

import org.example.rsis.ui.screens.startup.StartupDiagnostic;
import org.example.rsis.ui.screens.startup.StartupDiagnostic.Detail;
import org.example.rsis.ui.screens.startup.StartupDiagnostic.Severity;
import org.hibernate.tool.schema.spi.SchemaManagementException;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class StartupDiagnostics {
    private static final Pattern MISSING_COLUMN = Pattern.compile(
            "^Schema[ -]validation: missing column \\[([a-zA-Z0-9_]+)] in table \\[([a-zA-Z0-9_.]+)]$");
    private static final Pattern MISSING_TABLE = Pattern.compile("^Schema[ -]validation: missing table \\[([a-zA-Z0-9_.]+)]$");

    private StartupDiagnostics() { }

    public static StartupDiagnostic appLock(AppPaths paths) {
        return new StartupDiagnostic("APP_LOCK", Severity.INFO, "RSIS가 이미 실행 중입니다",
                "같은 앱 폴더의 로컬 데이터를 보호하기 위해 중복 실행을 차단했습니다.",
                List.of(new Detail("잠금 파일", paths.instanceLockFile().toString()),
                        new Detail("감지 방식", "FileChannel.tryLock() · 기존 인스턴스가 잠금을 사용 중"),
                        new Detail("데이터 보호", "H2 파일을 열기 전에 중단했습니다.")),
                "작업 표시줄에서 이미 열려 있는 RSIS 창을 확인해 주세요.",
                "종료 코드 0 · 안전 종료", "잠금 폴더 열기", paths.appHome(), 0);
    }

    public static StartupDiagnostic appFolder(AppPaths paths) {
        return new StartupDiagnostic("LOCKED_OR_READONLY", Severity.WARNING, "앱 폴더에 쓸 수 없습니다",
                "실행 잠금 파일을 만들거나 열 수 없어 시작을 중단했습니다.",
                List.of(new Detail("앱 폴더", paths.appHome().toString()),
                        new Detail("잠금 파일", paths.instanceLockFile().toString())),
                "앱 폴더의 쓰기 권한과 여유 공간을 확인한 뒤 RSIS를 다시 실행해 주세요.",
                "실행 잠금 실패 · 안전 종료", "앱 폴더 열기", paths.appHome(), 1);
    }

    public static StartupDiagnostic database(AppPaths paths, DatabaseInitFailure failure) {
        var db = new Detail("DB 경로", failure.databaseFile().toString());
        String code = failure.kind().name();
        return switch (failure.kind()) {
            case LOCKED_OR_READONLY -> new StartupDiagnostic(code, Severity.WARNING, "로컬 DB 파일을 열 수 없습니다",
                    "다른 프로그램이 데이터베이스 파일을 점유하고 있거나 폴더에 쓰기 권한이 없습니다.",
                    List.of(db, new Detail("오류 코드", cause(failure, SQLException.class)
                                    .map(sql -> "H2 " + sql.getErrorCode()).orElse(code)),
                            new Detail("권한 상태", "파일 잠금 또는 폴더 쓰기 권한 확인 필요")),
                    "H2 Console이나 IDE에서 이 DB 파일을 열고 있다면 닫고, 폴더 쓰기 권한을 확인한 뒤 다시 실행해 주세요.",
                    "JDBC 연결 실패 · 안전 종료", "DB 폴더 열기", failure.databaseFile().getParent(), 1);
            case MIGRATION_MISMATCH, MIGRATION_FAILED -> {
                boolean mismatch = failure.kind() == DatabaseInitFailure.Kind.MIGRATION_MISMATCH;
                yield new StartupDiagnostic(code, Severity.ERROR, mismatch ? "데이터베이스 버전이 앱과 호환되지 않습니다"
                                : "데이터베이스 마이그레이션에 실패했습니다",
                        mismatch ? "Flyway가 적용된 마이그레이션을 현재 앱과 대조하는 중 불일치를 감지했습니다."
                                : "Flyway가 데이터베이스 구조를 갱신하는 중 오류가 발생했습니다.",
                        List.of(db, new Detail("감지 상태", mismatch ? "Flyway 마이그레이션 검증 실패" : "Flyway 마이그레이션 실행 실패"),
                                new Detail("자동 복구", "데이터 보호를 위해 clean과 repair를 자동 실행하지 않습니다.")),
                        "DB 파일을 백업하고 로그를 확인해 주세요. 더 새 버전에서 만든 DB라면 해당 버전 이상의 RSIS로 실행하세요.",
                        "Flyway validate/migrate 중단", "로그 폴더 열기", paths.logDir(), 1);
            }
            case SCHEMA_MISMATCH -> new StartupDiagnostic(code, Severity.ERROR, "Hibernate 스키마 검증에 실패했습니다",
                    "Flyway 적용 후 JPA 매핑과 실제 H2 테이블 구조가 일치하지 않아 부팅을 중단했습니다.",
                    List.of(db, new Detail("검증 모드", "hibernate.hbm2ddl.auto = validate"),
                            new Detail("오류 요약", schemaSummary(failure))),
                    "진단 정보를 복사하고 로그를 확인해 주세요. 앱 버전과 DB 구조가 맞는지 확인한 뒤 다시 실행하세요.",
                    "EntityManagerFactory 생성 차단", "진단 정보 복사", null, 1);
            case UNKNOWN -> new StartupDiagnostic(code, Severity.ERROR, "데이터베이스를 초기화하지 못했습니다",
                    "데이터베이스를 여는 중 분류되지 않은 오류가 발생했습니다.",
                    List.of(db, new Detail("감지 상태", "Hibernate 초기화 실패")),
                    "로그 폴더에서 rsis.log를 확인해 주세요.", "DB 초기화 중단 · 안전 종료", "로그 폴더 열기", paths.logDir(), 1);
        };
    }

    private static String schemaSummary(DatabaseInitFailure failure) {
        String message = cause(failure, SchemaManagementException.class).map(Throwable::getMessage).orElse("");
        var column = MISSING_COLUMN.matcher(message);
        if (column.matches()) {
            return "누락된 열 · " + column.group(2) + "." + column.group(1);
        }
        var table = MISSING_TABLE.matcher(message);
        return table.matches() ? "누락된 테이블 · " + table.group(1) : "실제 DB 구조와 JPA 매핑이 일치하지 않습니다.";
    }

    private static <T extends Throwable> Optional<T> cause(Throwable cause, Class<T> type) {
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        while (cause != null && seen.add(cause)) {
            if (type.isInstance(cause)) {
                return Optional.of(type.cast(cause));
            }
            cause = cause.getCause();
        }
        return Optional.empty();
    }
}
