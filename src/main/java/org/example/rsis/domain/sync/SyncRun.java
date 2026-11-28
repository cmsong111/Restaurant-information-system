package org.example.rsis.domain.sync;

import java.time.Instant;
import java.util.Optional;

/**
 * 동기화 실행 이력 한 건.
 *
 * @param sourceCode {@code SYNC_RUN.source_code} 원문
 * @param source     코드에 등록된 출처. 지금은 없는 출처 코드가 DB에 남아 있으면 빈 값
 */
public record SyncRun(long id, String sourceCode, Optional<PublicDataSource> source, String operation, String endpoint,
                      Status status, Instant startedAt, Optional<Instant> finishedAt, Counts counts,
                      Optional<String> error) {
    public enum Status { RUNNING, SUCCESS, PARTIAL_SUCCESS, FAILED, CANCELLED }

    public record Counts(int inserted, int updated, int unchanged, int failed, int linked, int pending, int skipped) {
        public static final Counts EMPTY = new Counts(0, 0, 0, 0, 0, 0, 0);
    }

    /** 화면 표시용 출처 이름. */
    public String sourceLabel() {
        return source.map(PublicDataSource::displayName).orElse(sourceCode);
    }
}
