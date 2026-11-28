package org.example.rsis.application.sync;

import org.example.rsis.application.port.external.PublicDataClient;
import org.example.rsis.application.port.external.PublicDataClient.FetchFailure;
import org.example.rsis.application.port.persistence.SyncRunRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;

/** 한 출처의 수동 갱신 작업. HTTP 중에는 트랜잭션을 열지 않는다. */
public final class PublicDataSyncService {
    public enum Phase { IDLE, PREPARING, FETCHING, APPLYING, SUCCESS, FAILED, CANCELLED }

    public record Progress(Phase phase, long runId, int pages, int totalPages, int received, int total,
                           SyncRun.Counts counts, Optional<SyncIssue> issue) {
        public static final Progress IDLE = new Progress(Phase.IDLE, 0, 0, 0, 0, 0, SyncRun.Counts.EMPTY, Optional.empty());
        public boolean running() {
            return phase == Phase.PREPARING || phase == Phase.FETCHING || phase == Phase.APPLYING;
        }
    }

    public record History(PageResult<SyncRun> runs, Optional<Instant> lastSuccess) { }

    private static final Logger log = LoggerFactory.getLogger(PublicDataSyncService.class);
    private static final int REQUEST_SIZE = 100;
    private static final int MAX_RECORDS = 10_000;
    private static final Pattern ENCODED = Pattern.compile("%[0-9a-fA-F]{2}");
    private final PublicDataSource source;
    private final PublicDataClient client;
    private final Function<PublicDataSource, String> tokenResolver;
    private final AccessGuard access;
    private final TransactionRunner tx;
    private final CatalogImportService importer;
    private final SyncRunRepository runs;
    private final ExecutorService http;
    private final ExecutorService writes;
    private final Clock clock;
    private final Consumer<Progress> updates;
    private Job active;
    private boolean closing;

    public PublicDataSyncService(PublicDataSource source, PublicDataClient client,
                                 Function<PublicDataSource, String> tokenResolver, AccessGuard access,
                                 TransactionRunner tx, CatalogImportService importer, SyncRunRepository runs,
                                 ExecutorService http, ExecutorService writes, Clock clock, Consumer<Progress> updates) {
        this.source = source;
        this.client = client;
        this.tokenResolver = tokenResolver;
        this.access = access;
        this.tx = tx;
        this.importer = importer;
        this.runs = runs;
        this.http = http;
        this.writes = writes;
        this.clock = clock;
        this.updates = updates;
    }

    /** 앱 인스턴스 잠금을 획득한 뒤, 화면을 띄우기 전에 한 번 실행한다. */
    public void recoverInterruptedRuns() {
        tx.writeTx(() -> {
            runs.finishInterrupted(clock.instant());
            return null;
        });
    }

    public History history(PageRequest page) {
        return tx.readOnly(() -> new History(runs.history(source, page), runs.lastSuccess(source)));
    }

    public synchronized boolean start(Optional<UserSession> session) {
        if (!AccessGuard.canManageSystem(session) || active != null || closing) {
            return false;
        }
        var job = new Job(session);
        active = job;
        publish(job, Phase.PREPARING);
        try {
            writes.execute(() -> begin(job));
        } catch (RejectedExecutionException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.STORAGE);
        }
        return true;
    }

    public synchronized void cancel(Optional<UserSession> session) {
        if (AccessGuard.canManageSystem(session) && active != null) {
            active.cancel();
        }
    }

    public synchronized void stopAccepting() {
        closing = true;
        if (active != null) {
            active.cancel();
        }
    }

    public synchronized void awaitIdle(long seconds) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        long remaining;
        while (active != null && (remaining = deadline - System.nanoTime()) > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }

    private void begin(Job job) {
        try {
            job.runId = tx.writeTx(() -> {
                access.requireSystemAdmin(job.session);
                return runs.start(source, client.endpoint(source), job.session.orElseThrow().userId(), clock.instant());
            });
        } catch (SecurityException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.PERMISSION);
            return;
        } catch (RuntimeException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.STORAGE);
            return;
        }
        try {
            job.checkCancelled();
            String token = tokenResolver.apply(source);
            if (token == null || token.isBlank()) {
                throw new FetchFailure(SyncIssue.MISSING_KEY);
            }
            if (ENCODED.matcher(token).find()) {
                throw new FetchFailure(SyncIssue.ENCODED_KEY);
            }
            publish(job, Phase.FETCHING);
            http.execute(() -> collect(job, token.strip()));
        } catch (FetchFailure e) {
            fail(job, e.issue());
        } catch (RejectedExecutionException e) {
            fail(job, SyncIssue.NETWORK);
        } catch (RuntimeException e) {
            fail(job, SyncIssue.STORAGE);
        }
    }

    private void collect(Job job, String token) {
        try {
            List<ImportedStoreRecord> records = collectPages(job, token);
            job.checkCancelled();
            writes.execute(() -> apply(job, records));
        } catch (FetchFailure e) {
            enqueueFailure(job, e.issue());
        } catch (RejectedExecutionException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.STORAGE);
        } catch (RuntimeException e) {
            enqueueFailure(job, SyncIssue.INVALID_RESPONSE);
        }
    }

    private List<ImportedStoreRecord> collectPages(Job job, String token) {
        var records = new ArrayList<ImportedStoreRecord>();
        var seen = new HashSet<String>();
        int size = REQUEST_SIZE;
        int pages = 1;
        int total = 0;
        for (int number = 1; number <= pages; number++) {
            job.checkCancelled();
            var call = client.page(source, token, number, size);
            job.track(call);
            ImportedStorePage page;
            try {
                page = call.execute();
            } finally {
                job.untrack();
            }
            job.checkCancelled();
            if (number == 1) {
                total = page.totalCount();
                size = page.numOfRows();
                if (total < 0 || total > MAX_RECORDS || size < 0 || size > REQUEST_SIZE || (total > 0 && size == 0)) {
                    throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                }
                pages = Math.max(1, page.totalPages());
            }
            int expected = Math.min(size, total - records.size());
            if (page.pageNo() != number || page.numOfRows() != size || page.totalCount() != total
                    || page.records().size() != expected) {
                throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
            }
            for (ImportedStoreRecord record : page.records()) {
                if (record.source() != source || !seen.add(record.externalKey())) {
                    throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                }
                records.add(record);
            }
            job.pages = number;
            job.totalPages = pages;
            job.received = records.size();
            job.total = total;
            publish(job, Phase.FETCHING);
        }
        return records;
    }

    private void apply(Job job, List<ImportedStoreRecord> records) {
        if (!job.beginApply()) {
            fail(job, SyncIssue.CANCELLED);
            return;
        }
        publish(job, Phase.APPLYING);
        try {
            var counts = tx.writeTx(() -> {
                access.requireSystemAdmin(job.session);
                var result = importer.apply(source, records);
                // SYNC_RUN 카운트 컬럼은 4개다: 기존 음식점에 새로 연결한 건은 수정, 검토 대기·건너뜀은 변경 없음으로 센다.
                var applied = new SyncRun.Counts(result.inserted(), result.updated() + result.linked(),
                        result.unchanged() + result.pending() + result.skipped(), 0);
                runs.finish(job.runId, SyncRun.Status.SUCCESS, applied, Optional.empty(), clock.instant());
                return applied;
            });
            done(job, Phase.SUCCESS, counts, null);
        } catch (SecurityException e) {
            fail(job, SyncIssue.PERMISSION);
        } catch (RuntimeException e) {
            fail(job, SyncIssue.STORAGE);
        }
    }

    private void enqueueFailure(Job job, SyncIssue issue) {
        try {
            writes.execute(() -> fail(job, issue));
        } catch (RejectedExecutionException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.STORAGE);
        }
    }

    private void fail(Job job, SyncIssue issue) {
        SyncIssue reason = job.cancelled() ? SyncIssue.CANCELLED : issue;
        boolean cancelled = reason == SyncIssue.CANCELLED;
        var counts = new SyncRun.Counts(0, 0, 0, !cancelled && job.applying ? job.received : 0);
        try {
            tx.writeTx(() -> {
                runs.finish(job.runId, cancelled ? SyncRun.Status.CANCELLED : SyncRun.Status.FAILED,
                        counts, Optional.of(reason), clock.instant());
                return null;
            });
            done(job, cancelled ? Phase.CANCELLED : Phase.FAILED, counts, reason);
        } catch (RuntimeException e) {
            done(job, Phase.FAILED, counts, SyncIssue.STORAGE);
        }
    }

    private void publish(Job job, Phase phase) {
        updates.accept(job.progress(phase, SyncRun.Counts.EMPTY, null));
    }

    private synchronized void done(Job job, Phase phase, SyncRun.Counts counts, SyncIssue issue) {
        log.info("부산맛집 동기화 종료: 실행 ID={}, 상태={}, 오류={}", job.runId, phase, issue);
        active = null;
        try {
            updates.accept(job.progress(phase, counts, issue));
        } finally {
            notifyAll();
        }
    }

    private static final class Job {
        private final Optional<UserSession> session;
        private long runId;
        private int pages;
        private int totalPages;
        private int received;
        private int total;
        private boolean cancelled;
        private boolean applying;
        private PublicDataClient.PageCall call;

        Job(Optional<UserSession> session) { this.session = session; }

        synchronized void track(PublicDataClient.PageCall call) {
            checkCancelled();
            this.call = call;
        }

        synchronized void untrack() { call = null; }

        synchronized void cancel() {
            if (!applying) {
                cancelled = true;
                if (call != null) {
                    call.cancel();
                }
            }
        }

        synchronized boolean cancelled() { return cancelled; }

        synchronized void checkCancelled() {
            if (cancelled) {
                throw new FetchFailure(SyncIssue.CANCELLED);
            }
        }

        synchronized boolean beginApply() {
            if (cancelled) {
                return false;
            }
            applying = true;
            return true;
        }

        Progress progress(Phase phase, SyncRun.Counts counts, SyncIssue issue) {
            return new Progress(phase, runId, pages, totalPages, received, total, counts, Optional.ofNullable(issue));
        }
    }
}
