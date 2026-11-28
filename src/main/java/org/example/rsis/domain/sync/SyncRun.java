package org.example.rsis.domain.sync;

import java.time.Instant;
import java.util.Optional;

public record SyncRun(long id, String operation, String endpoint, Status status, Instant startedAt,
                      Optional<Instant> finishedAt, Counts counts, Optional<String> error) {
    public enum Status { RUNNING, SUCCESS, PARTIAL_SUCCESS, FAILED, CANCELLED }

    public record Counts(int inserted, int updated, int unchanged, int failed) {
        public static final Counts EMPTY = new Counts(0, 0, 0, 0);
    }
}
