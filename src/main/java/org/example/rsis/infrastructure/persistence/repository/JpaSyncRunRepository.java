package org.example.rsis.infrastructure.persistence.repository;

import org.example.rsis.application.port.persistence.SyncRunRepository;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.SourceLink;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.entity.SyncRunEntity;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class JpaSyncRunRepository implements SyncRunRepository {
    private final JpaTransactionRunner tx;

    public JpaSyncRunRepository(JpaTransactionRunner tx) {
        this.tx = tx;
    }

    @Override public long start(PublicDataSource source, String endpoint, long actorId, Instant time) {
        var run = new SyncRunEntity(source, endpoint, actorId, time);
        tx.currentEntityManager().persist(run);
        return run.getId();
    }

    @Override public void finish(long runId, SyncRun.Status status, SyncRun.Counts counts, Optional<SyncIssue> issue,
                                 Instant time) {
        var run = tx.currentEntityManager().find(SyncRunEntity.class, runId);
        run.finish(status, counts, issue, time);
    }

    @Override public void finishInterrupted(Instant time) {
        tx.currentEntityManager().createQuery("""
                update SyncRunEntity set status = :ended, finishedAt = :time, errorCode = :code, errorMessage = :message
                where status = :running
                """).setParameter("ended", SyncRun.Status.CANCELLED).setParameter("time", time)
                .setParameter("code", SyncIssue.INTERRUPTED.name()).setParameter("message", SyncIssue.INTERRUPTED.message())
                .setParameter("running", SyncRun.Status.RUNNING).executeUpdate();
    }

    @Override public PageResult<SyncRun> history(PageRequest page) {
        var em = tx.currentEntityManager();
        long total = em.createQuery("select count(r) from SyncRunEntity r", Long.class).getSingleResult();
        var rows = em.createQuery("""
                from SyncRunEntity r order by r.startedAt desc, r.id desc
                """, SyncRunEntity.class)
                .setFirstResult(page.offset()).setMaxResults(page.size()).getResultList();
        return new PageResult<>(rows.stream().map(JpaSyncRunRepository::toRun).toList(), page, total);
    }

    @Override public Optional<Instant> lastSuccess(PublicDataSource source) {
        return Optional.ofNullable(tx.currentEntityManager().createQuery("""
                select max(r.finishedAt) from SyncRunEntity r where r.sourceCode = :source and r.status in :statuses
                """, Instant.class).setParameter("source", source.sourceCode())
                .setParameter("statuses", List.of(SyncRun.Status.SUCCESS, SyncRun.Status.PARTIAL_SUCCESS)).getSingleResult());
    }

    private static SyncRun toRun(SyncRunEntity r) {
        String url = r.getRequestUrl();
        int end = url == null ? -1 : url.indexOf('?');
        return new SyncRun(r.getId(), r.getSourceCode(), SourceLink.sourceOf(r.getSourceCode()), r.getOperationCode(), url == null ? "" : end < 0 ? url : url.substring(0, end),
                r.getStatus(), r.getStartedAt(), Optional.ofNullable(r.getFinishedAt()),
                new SyncRun.Counts(r.getInsertedCount(), r.getUpdatedCount(), r.getUnchangedCount(), r.getFailedCount(),
                        r.getLinkedCount(), r.getPendingCount(), r.getSkippedCount()),
                Optional.ofNullable(r.getErrorCode()).map(JpaSyncRunRepository::errorSummary));
    }

    private static String errorSummary(String code) {
        try {
            return SyncIssue.valueOf(code).message();
        } catch (IllegalArgumentException e) {
            return "동기화를 완료하지 못했습니다.";
        }
    }
}
