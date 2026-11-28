package org.example.rsis.application.port.persistence;

import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;

import java.time.Instant;
import java.util.Optional;

public interface SyncRunRepository {
    long start(PublicDataSource source, String endpoint, long actorId, Instant time);
    void finish(long runId, SyncRun.Status status, SyncRun.Counts counts, Optional<SyncIssue> issue, Instant time);
    void finishInterrupted(Instant time);
    /** 모든 출처의 실행 이력, 최근 순. */
    PageResult<SyncRun> history(PageRequest page);
    Optional<Instant> lastSuccess(PublicDataSource source);
}
