package org.example.rsis.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;

import java.time.Instant;
import java.util.Optional;

@Entity
@Table(name = "SYNC_RUN")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SyncRunEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "source_code", nullable = false, length = 50)
    private String sourceCode;
    @Column(name = "operation_code", nullable = false, length = 60)
    private String operationCode;
    @Column(name = "request_url", length = 500)
    private String requestUrl;
    @Column(name = "triggered_by")
    private Long triggeredBy;
    @Column(name = "trigger_type", nullable = false, length = 20)
    private String triggerType = "MANUAL";
    @Column(name = "scope_key", nullable = false, length = 100)
    private String scopeKey = "ALL";
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SyncRun.Status status = SyncRun.Status.RUNNING;
    @Column(name = "started_at", nullable = false)
    private Instant startedAt;
    @Column(name = "finished_at")
    private Instant finishedAt;
    @Column(name = "inserted_count", nullable = false)
    private int insertedCount;
    @Column(name = "updated_count", nullable = false)
    private int updatedCount;
    @Column(name = "unchanged_count", nullable = false)
    private int unchangedCount;
    @Column(name = "failed_count", nullable = false)
    private int failedCount;
    @Column(name = "linked_count", nullable = false)
    private int linkedCount;
    @Column(name = "pending_count", nullable = false)
    private int pendingCount;
    @Column(name = "skipped_count", nullable = false)
    private int skippedCount;
    @Column(name = "error_code", length = 60)
    private String errorCode;
    @Column(name = "error_message", length = 500)
    private String errorMessage;

    public SyncRunEntity(PublicDataSource source, String endpoint, long actorId, Instant time) {
        sourceCode = source.sourceCode();
        operationCode = source.operationCode();
        requestUrl = endpoint;
        triggeredBy = actorId;
        startedAt = time;
    }

    public void finish(SyncRun.Status status, SyncRun.Counts counts, Optional<SyncIssue> issue, Instant time) {
        this.status = status;
        this.finishedAt = time;
        insertedCount = counts.inserted();
        updatedCount = counts.updated();
        unchangedCount = counts.unchanged();
        failedCount = counts.failed();
        linkedCount = counts.linked();
        pendingCount = counts.pending();
        skippedCount = counts.skipped();
        errorCode = issue.map(Enum::name).orElse(null);
        errorMessage = issue.map(SyncIssue::message).orElse(null);
    }
}
