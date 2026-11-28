package org.example.rsis.application.sync;

import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.application.port.external.PublicDataProvider.FetchFailure;
import org.example.rsis.application.port.persistence.SyncRunRepository;
import org.example.rsis.application.port.persistence.TransactionRunner;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 등록된 공공데이터 출처들의 수동 갱신 작업. 출처마다 동시에 1건만 돌고, 서로 다른 출처는 독립적으로 진행한다.
 * HTTP 중에는 트랜잭션을 열지 않으며, 반영은 단일 쓰기 실행기에서 차례로 커밋한다.
 */
public final class PublicDataSyncService {
    public enum Phase { IDLE, PREPARING, FETCHING, APPLYING, SUCCESS, FAILED, CANCELLED }

    /** 출처 하나의 진행 상태. {@code received}는 응답에서 받은 원본 항목 수(걸러 낸 항목 포함). */
    public record Progress(PublicDataSource source, Phase phase, long runId, int pages, int totalPages, int received,
                           int total, SyncRun.Counts counts, Optional<SyncIssue> issue) {
        public static Progress idle(PublicDataSource source) {
            return new Progress(source, Phase.IDLE, 0, 0, 0, 0, 0, SyncRun.Counts.EMPTY, Optional.empty());
        }

        public boolean running() {
            return phase == Phase.PREPARING || phase == Phase.FETCHING || phase == Phase.APPLYING;
        }
    }

    /** 모든 출처의 실행 이력과 출처별 마지막 성공 시각. */
    public record History(PageResult<SyncRun> runs, Map<PublicDataSource, Instant> lastSuccess) {
        public History {
            lastSuccess = Map.copyOf(lastSuccess);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(PublicDataSyncService.class);
    private static final Pattern ENCODED = Pattern.compile("%[0-9a-fA-F]{2}");
    private final Map<PublicDataSource, PublicDataProvider> providers;
    private final Function<PublicDataSource, String> tokenResolver;
    private final AccessGuard access;
    private final TransactionRunner tx;
    private final CatalogImportService importer;
    private final SyncRunRepository runs;
    private final ExecutorService http;
    private final ExecutorService writes;
    private final Clock clock;
    private final Consumer<Progress> updates;
    private final Map<PublicDataSource, Job> active = new EnumMap<>(PublicDataSource.class);
    private boolean closing;

    public PublicDataSyncService(List<PublicDataProvider> providers,
                                 Function<PublicDataSource, String> tokenResolver, AccessGuard access,
                                 TransactionRunner tx, CatalogImportService importer, SyncRunRepository runs,
                                 ExecutorService http, ExecutorService writes, Clock clock, Consumer<Progress> updates) {
        var bySource = new LinkedHashMap<PublicDataSource, PublicDataProvider>();
        for (PublicDataProvider provider : providers) {
            if (bySource.putIfAbsent(provider.source(), provider) != null) {
                throw new IllegalArgumentException("같은 출처가 두 번 등록되었습니다: " + provider.source());
            }
        }
        this.providers = java.util.Collections.unmodifiableMap(bySource);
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

    /** 등록 순서대로의 출처 목록. 화면은 이 목록으로 카드를 그린다. */
    public List<PublicDataSource> sources() {
        return List.copyOf(providers.keySet());
    }

    /** 앱 인스턴스 잠금을 획득한 뒤, 화면을 띄우기 전에 한 번 실행한다. */
    public void recoverInterruptedRuns() {
        tx.writeTx(() -> {
            runs.finishInterrupted(clock.instant());
            return null;
        });
    }

    public History history(PageRequest page) {
        return tx.readOnly(() -> {
            var last = new EnumMap<PublicDataSource, Instant>(PublicDataSource.class);
            for (PublicDataSource source : providers.keySet()) {
                runs.lastSuccess(source).ifPresent(time -> last.put(source, time));
            }
            return new History(runs.history(page), last);
        });
    }

    public synchronized boolean start(PublicDataSource source, Optional<UserSession> session) {
        PublicDataProvider provider = providers.get(source);
        if (provider == null || !AccessGuard.canManageSystem(session) || active.containsKey(source) || closing) {
            return false;
        }
        var job = new Job(provider, session);
        active.put(source, job);
        publish(job, Phase.PREPARING);
        try {
            writes.execute(() -> begin(job));
        } catch (RejectedExecutionException e) {
            done(job, Phase.FAILED, SyncRun.Counts.EMPTY, SyncIssue.STORAGE);
        }
        return true;
    }

    public synchronized void cancel(PublicDataSource source, Optional<UserSession> session) {
        Job job = active.get(source);
        if (AccessGuard.canManageSystem(session) && job != null) {
            job.cancel();
        }
    }

    public synchronized void stopAccepting() {
        closing = true;
        active.values().forEach(Job::cancel);
    }

    public synchronized void awaitIdle(long seconds) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        long remaining;
        while (!active.isEmpty() && (remaining = deadline - System.nanoTime()) > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }

    private void begin(Job job) {
        PublicDataSource source = job.provider.source();
        try {
            job.runId = tx.writeTx(() -> {
                access.requireSystemAdmin(job.session);
                return runs.start(source, job.provider.endpoint(), job.session.orElseThrow().userId(), clock.instant());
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

    /**
     * 첫 페이지의 {@code totalCount}·{@code numOfRows}로 페이지 수를 정하고 끝까지 받는다. 페이지마다 번호·건수·총계가
     * 첫 페이지와 맞는지 확인한다. 건수는 반영 대상과 파서가 걸러 낸 항목을 합쳐 센다.
     */
    private List<ImportedStoreRecord> collectPages(Job job, String token) {
        PublicDataSource source = job.provider.source();
        PublicDataProvider.PagingPolicy policy = job.provider.paging();
        var records = new ArrayList<ImportedStoreRecord>();
        var seen = new HashSet<String>();
        int size = policy.pageSize();
        int pages = 1;
        int total = 0;
        int consumed = 0;
        for (int number = 1; number <= pages; number++) {
            job.checkCancelled();
            var call = job.provider.page(token, number, size);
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
                if (total < 0 || total > policy.maxRecords() || size < 0 || size > policy.pageSize()
                        || (total > 0 && size == 0)) {
                    throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                }
                pages = Math.max(1, page.totalPages());
            }
            int expected = Math.min(size, total - consumed);
            if (page.pageNo() != number || page.numOfRows() != size || page.totalCount() != total
                    || page.itemCount() != expected) {
                throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
            }
            consumed += page.itemCount();
            for (ImportedStoreRecord record : page.records()) {
                if (record.source() != source) {
                    throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                }
                if (!seen.add(record.externalKey())) {
                    if (!policy.skipDuplicateKeys()) {
                        throw new FetchFailure(SyncIssue.INVALID_RESPONSE);
                    }
                    continue;
                }
                records.add(record);
            }
            job.pages = number;
            job.totalPages = pages;
            job.received = consumed;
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
                var result = importer.apply(job.provider.source(), records);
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
        log.info("{} 동기화 종료: 실행 ID={}, 상태={}, 오류={}", job.provider.source(), job.runId, phase, issue);
        active.remove(job.provider.source(), job);
        try {
            updates.accept(job.progress(phase, counts, issue));
        } finally {
            notifyAll();
        }
    }

    private static final class Job {
        private final PublicDataProvider provider;
        private final Optional<UserSession> session;
        private long runId;
        private int pages;
        private int totalPages;
        private int received;
        private int total;
        private boolean cancelled;
        private boolean applying;
        private PublicDataProvider.PageCall call;

        Job(PublicDataProvider provider, Optional<UserSession> session) {
            this.provider = provider;
            this.session = session;
        }

        synchronized void track(PublicDataProvider.PageCall call) {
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
            return new Progress(provider.source(), phase, runId, pages, totalPages, received, total, counts,
                    Optional.ofNullable(issue));
        }
    }
}
