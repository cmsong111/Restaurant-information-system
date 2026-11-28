package org.example.rsis.application.sync;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okhttp3.OkHttpClient;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.PageRequest;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.domain.sync.SyncIssue;
import org.example.rsis.domain.sync.SyncRun;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.domain.sync.ImportedStorePage;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.SyncRecords;
import org.example.rsis.infrastructure.external.datago.DatagoProvider;
import org.example.rsis.infrastructure.external.datago.DatagoTransport;
import org.example.rsis.infrastructure.external.datago.QuerySpec;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaSyncRunRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublicDataSyncServiceIntegrationTest {
    private static final String TEST_KEY = "sample+/key=";
    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));
    private static final PageRequest HISTORY = new PageRequest(1, 20);
    private static final PublicDataSource SOURCE = PublicDataSource.BUSAN_FOOD;
    @TempDir Path temp;

    @Test
    void paginatesWithOneEncodingAndKeepsIdempotentHistory() throws Exception {
        try (var fixture = new Fixture()) {
            var user = Optional.of(new UserSession(2, "회원", UserSession.Role.USER));
            assertFalse(fixture.service.start(SOURCE, Optional.empty()));
            assertFalse(fixture.service.start(SOURCE, user));
            var forged = Optional.of(new UserSession(2, "회원", UserSession.Role.SYSTEM_ADMIN));
            assertTrue(fixture.service.start(SOURCE, forged));
            assertEquals(SyncIssue.PERMISSION, fixture.end().issue().orElseThrow());
            assertEquals(0, fixture.server.getRequestCount());
            assertTrue(fixture.service.history(HISTORY).runs().isEmpty());

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(response(2, 2, "901112"));
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            var complete = fixture.end();
            assertEquals(PublicDataSyncService.Phase.SUCCESS, complete.phase());
            assertEquals(new SyncRun.Counts(2, 0, 0, 0, 0, 0, 0), complete.counts());
            assertTrue(fixture.progress.stream().anyMatch(progress -> progress.pages() == 1 && progress.received() == 1));
            assertEquals(List.of("1", "2"), fixture.requested.stream()
                    .map(url -> url.queryParameter("pageNo")).toList());
            assertTrue(fixture.requested.stream().allMatch(url -> TEST_KEY.equals(url.queryParameter("serviceKey"))));
            assertEquals("json", fixture.requested.get(0).queryParameter("resultType"));
            assertEquals(fixture.baseline + 2, fixture.storeCount());

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(response(2, 2, "901112"));
            fixture.service.start(SOURCE, ADMIN);
            assertEquals(new SyncRun.Counts(0, 0, 2, 0, 0, 0, 0), fixture.end().counts());
            var history = fixture.service.history(HISTORY);
            assertEquals(2, history.runs().totalCount());
            assertTrue(history.lastSuccess().containsKey(SOURCE));
            assertTrue(history.runs().items().stream().allMatch(row ->
                    row.endpoint().equals("https://apis.data.go.kr/6260000/FoodService/getFoodKr")));
            assertEquals(fixture.baseline + 2, fixture.storeCount());
        }
    }

    @Test
    void recordsRemoteErrorsAndCancellationWithoutImportingPartialPages() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(new MockResponse.Builder().code(429).body("secret echo " + TEST_KEY).build());
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(SyncIssue.HTTP_429, fixture.end().issue().orElseThrow());
            var failed = fixture.service.history(HISTORY).runs().items().get(0);
            assertEquals(SyncRun.Status.FAILED, failed.status());
            assertEquals(SyncIssue.HTTP_429.message(), failed.error().orElseThrow());
            assertEquals(fixture.baseline, fixture.storeCount());
            assertNotNull(fixture.server.takeRequest(2, TimeUnit.SECONDS));
            assertNotNull(fixture.server.takeRequest(2, TimeUnit.SECONDS));

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(new MockResponse.Builder().headersDelay(5, TimeUnit.SECONDS)
                    .body("{\"example\":\"delayed\"}").build());
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertNotNull(fixture.server.takeRequest(2, TimeUnit.SECONDS));
            assertNotNull(fixture.server.takeRequest(2, TimeUnit.SECONDS));
            assertFalse(fixture.service.start(SOURCE, ADMIN), "중복 실행이 차단되어야 한다");
            assertEquals(SyncRun.Status.RUNNING, fixture.service.history(HISTORY).runs().items().get(0).status());
            fixture.service.cancel(SOURCE, ADMIN);
            assertEquals(PublicDataSyncService.Phase.CANCELLED, fixture.end().phase());
            assertEquals(SyncRun.Status.CANCELLED, fixture.service.history(HISTORY).runs().items().get(0).status());
            assertEquals(fixture.baseline, fixture.storeCount());

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(response(2, 2, "901111"));
            fixture.service.start(SOURCE, ADMIN);
            assertEquals(SyncIssue.INVALID_RESPONSE, fixture.end().issue().orElseThrow());
            assertEquals(fixture.baseline, fixture.storeCount());
            assertTrue(fixture.service.history(HISTORY).lastSuccess().isEmpty());
        }
    }

    @Test
    void logsMissingKeysAndRecoversInterruptedHistory() throws Exception {
        try (var fixture = new Fixture()) {
            var runs = new JpaSyncRunRepository(fixture.tx);
            fixture.tx.writeTx(() -> runs.start(SOURCE, SOURCE.apiBaseUrl() + "/" + SOURCE.operationPath(), 1,
                    Clock.systemUTC().instant()));
            fixture.service.recoverInterruptedRuns();
            var interrupted = fixture.service.history(HISTORY).runs().items().get(0);
            assertEquals(SyncRun.Status.CANCELLED, interrupted.status());
            assertEquals(SyncIssue.INTERRUPTED.message(), interrupted.error().orElseThrow());
            assertTrue(interrupted.finishedAt().isPresent());

            fixture.token.set(null);
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(SyncIssue.MISSING_KEY, fixture.end().issue().orElseThrow());
            assertEquals(SyncRun.Status.FAILED, fixture.service.history(HISTORY).runs().items().get(0).status());
            assertEquals(0, fixture.server.getRequestCount());
        }
    }

    @Test
    void sourcesRunIndependentlyButEachSourceRunsOnlyOnceAtATime() throws Exception {
        var release = new java.util.concurrent.CountDownLatch(1);
        var food = new FakeProvider(SOURCE, new PublicDataProvider.PagingPolicy(100, 10_000, false), release,
                page(1, 1, 1, 0, store(SOURCE, "F1", "느린 부산맛집", "051-700-0001")));
        var exemplary = new FakeProvider(PublicDataSource.BUSAN_EXEMPLARY, new PublicDataProvider.PagingPolicy(100, 10_000, false),
                null, page(1, 2, 2, 0, store(PublicDataSource.BUSAN_EXEMPLARY, "E1", "모범 식당 하나", "051-700-0002"),
                        store(PublicDataSource.BUSAN_EXEMPLARY, "E2", "모범 식당 둘", "051-700-0003")));
        try (var fixture = new Fixture(http -> List.of(food, exemplary))) {
            assertEquals(List.of(SOURCE, PublicDataSource.BUSAN_EXEMPLARY), fixture.service.sources());
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertTrue(food.started.await(5, TimeUnit.SECONDS));
            assertFalse(fixture.service.start(SOURCE, ADMIN), "같은 출처는 동시에 1건만");
            assertTrue(fixture.service.start(PublicDataSource.BUSAN_EXEMPLARY, ADMIN), "다른 출처는 따로 실행된다");

            var exemplaryDone = fixture.awaitFinal(PublicDataSource.BUSAN_EXEMPLARY);
            assertEquals(PublicDataSyncService.Phase.SUCCESS, exemplaryDone.phase());
            assertEquals(new SyncRun.Counts(2, 0, 0, 0, 0, 0, 0), exemplaryDone.counts());
            assertTrue(fixture.latest(SOURCE).running(), "느린 출처는 아직 진행 중");

            release.countDown();
            fixture.service.awaitIdle(8);
            assertEquals(PublicDataSyncService.Phase.SUCCESS, fixture.latest(SOURCE).phase());
            var history = fixture.service.history(HISTORY);
            assertEquals(2, history.runs().totalCount());
            assertEquals(java.util.Set.of(SOURCE, PublicDataSource.BUSAN_EXEMPLARY), history.lastSuccess().keySet());
            assertTrue(history.runs().items().stream().anyMatch(run -> run.sourceLabel().equals("구·군 모범음식점")));
            assertFalse(fixture.service.start(PublicDataSource.BUSAN_EXEMPLARY, Optional.empty()));
        }
    }

    @Test
    void filteredItemsCountTowardPagesAndDuplicateKeysAreSkippedWhenAllowed() throws Exception {
        var exemplary = new FakeProvider(PublicDataSource.BUSAN_EXEMPLARY, new PublicDataProvider.PagingPolicy(2, 100, true), null,
                page(1, 2, 4, 1, store(PublicDataSource.BUSAN_EXEMPLARY, "E1", "걸러진 뒤 남은 식당", "051-700-0011")),
                page(2, 2, 4, 0, store(PublicDataSource.BUSAN_EXEMPLARY, "E1", "걸러진 뒤 남은 식당", "051-700-0011"),
                        store(PublicDataSource.BUSAN_EXEMPLARY, "E2", "두 번째 페이지 식당", "051-700-0012")));
        try (var fixture = new Fixture(http -> List.of(exemplary))) {
            assertTrue(fixture.service.start(PublicDataSource.BUSAN_EXEMPLARY, ADMIN));
            var done = fixture.awaitFinal(PublicDataSource.BUSAN_EXEMPLARY);

            assertEquals(PublicDataSyncService.Phase.SUCCESS, done.phase());
            assertEquals(4, done.received(), "걸러 낸 항목과 중복 항목도 받은 건수에 포함한다");
            assertEquals(new SyncRun.Counts(2, 0, 0, 0, 0, 0, 2), done.counts());
            assertEquals(done.counts(), fixture.service.history(HISTORY).runs().items().get(0).counts());
            assertEquals(fixture.baseline + 2, fixture.storeCount());
        }
    }

    @Test
    void duplicateKeysFailWhenPolicyDoesNotAllowThem() throws Exception {
        var exemplary = new FakeProvider(PublicDataSource.BUSAN_EXEMPLARY, new PublicDataProvider.PagingPolicy(2, 100, false), null,
                page(1, 2, 2, 0, store(PublicDataSource.BUSAN_EXEMPLARY, "E1", "중복 식당", "051-700-0021"),
                        store(PublicDataSource.BUSAN_EXEMPLARY, "E1", "중복 식당", "051-700-0021")));
        try (var fixture = new Fixture(http -> List.of(exemplary))) {
            assertTrue(fixture.service.start(PublicDataSource.BUSAN_EXEMPLARY, ADMIN));

            assertEquals(SyncIssue.INVALID_RESPONSE, fixture.awaitFinal(PublicDataSource.BUSAN_EXEMPLARY).issue().orElseThrow());
            assertEquals(fixture.baseline, fixture.storeCount());
        }
    }

    @Test
    void onlyCompleteSnapshotsMarkMissingAndReappearingRecordsKeepTheirLink() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(response(2, 2, "901112"));
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(PublicDataSyncService.Phase.SUCCESS, fixture.end().phase());
            var found = fixture.source("901112");
            long otherSourceMissing = fixture.otherSourceMissing();

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(new MockResponse.Builder().code(429).build());
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(PublicDataSyncService.Phase.FAILED, fixture.end().phase());
            assertArrayEquals(found, fixture.source("901112"));

            fixture.server.enqueue(response(1, 1, "901111"));
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(PublicDataSyncService.Phase.SUCCESS, fixture.end().phase());
            var missing = fixture.source("901112");
            assertEquals("MISSING", missing[0]);
            assertEquals(found[1], missing[1], "최근 확인 시각을 보존한다");
            assertEquals(found[2], missing[2], "매장 연결을 유지한다");
            assertEquals(found[3], missing[3], "영업 상태를 바꾸지 않는다");
            assertEquals(otherSourceMissing, fixture.otherSourceMissing());
            assertEquals(fixture.baseline + 2, fixture.storeCount());

            fixture.server.enqueue(response(1, 2, "901111"));
            fixture.server.enqueue(response(2, 2, "901112"));
            assertTrue(fixture.service.start(SOURCE, ADMIN));
            assertEquals(2, fixture.end().counts().unchanged());
            var restored = fixture.source("901112");
            assertNull(restored[0]);
            assertEquals(found[2], restored[2]);
            assertEquals(fixture.baseline + 2, fixture.storeCount());
        }
    }

    @Test
    void linkAndReviewOutcomesAreRecordedSeparatelyInHistory() throws Exception {
        var exemplary = PublicDataSource.BUSAN_EXEMPLARY;
        var direct = store(SOURCE, "qa-direct", "출시검증연결식당", "051-700-0191");
        var ambiguous = store(SOURCE, "qa-ambiguous", "출시검증검토식당", "051-700-0192");
        var provider = new FakeProvider(exemplary, new PublicDataProvider.PagingPolicy(2, 100, false), null,
                page(1, 2, 2, 0, SyncRecords.asSource(direct, exemplary, "qa-link"),
                        SyncRecords.record(exemplary, "qa-review", ambiguous.name())));
        try (var fixture = new Fixture(http -> List.of(provider))) {
            var importer = new CatalogImportService(fixture.tx, new JpaStoreCatalogRepository(fixture.tx), Clock.systemUTC());
            importer.apply(SOURCE, List.of(direct, ambiguous));
            assertTrue(fixture.service.start(exemplary, ADMIN));
            var result = fixture.end();
            assertEquals(PublicDataSyncService.Phase.SUCCESS, result.phase());
            assertEquals(new SyncRun.Counts(0, 0, 0, 0, 1, 1, 0), result.counts());
            assertEquals(result.counts(), fixture.service.history(HISTORY).runs().items().get(0).counts());
        }
    }

    private static ImportedStoreRecord store(PublicDataSource source, String key, String name, String phone) {
        return SyncRecords.with(SyncRecords.record(source, key, name), phone, "부산광역시 테스트구 시험로 " + key.hashCode() % 900,
                Optional.empty());
    }

    private static ImportedStorePage page(int number, int rows, int total, int skipped, ImportedStoreRecord... records) {
        return new ImportedStorePage(number, rows, total, List.of(records), skipped);
    }

    /** HTTP 없이 고정 페이지를 돌려주는 출처. {@code gate}가 있으면 첫 요청에서 풀릴 때까지 기다린다. */
    private static final class FakeProvider implements PublicDataProvider {
        private final PublicDataSource source;
        private final PagingPolicy paging;
        private final java.util.concurrent.CountDownLatch gate;
        private final List<ImportedStorePage> pages;
        private final java.util.concurrent.CountDownLatch started = new java.util.concurrent.CountDownLatch(1);

        FakeProvider(PublicDataSource source, PagingPolicy paging, java.util.concurrent.CountDownLatch gate,
                     ImportedStorePage... pages) {
            this.source = source;
            this.paging = paging;
            this.gate = gate;
            this.pages = List.of(pages);
        }

        @Override public PublicDataSource source() { return source; }
        @Override public PagingPolicy paging() { return paging; }
        @Override public String endpoint() { return "https://apis.data.go.kr/test/" + source.name(); }

        @Override
        public PageCall page(String token, int page, int size) {
            return new PageCall() {
                @Override
                public ImportedStorePage execute() {
                    started.countDown();
                    try {
                        if (gate != null && !gate.await(5, TimeUnit.SECONDS)) {
                            throw new FetchFailure(SyncIssue.TIMEOUT);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new FetchFailure(SyncIssue.CANCELLED);
                    }
                    return pages.get(page - 1);
                }

                @Override public void cancel() { }
            };
        }

        @Override public ImportedStoreRecord decode(String payload) {
            throw new UnsupportedOperationException();
        }
    }

    private static MockResponse response(int page, int total, String key) {
        return new MockResponse.Builder().body("""
                {"getFoodKr":{"header":{"code":"00"},"pageNo":%d,"numOfRows":1,"totalCount":%d,
                "item":[{"UC_SEQ":"%s","PLACE":"테스트 부산맛집 %s","ADDR1":"부산광역시 중구"}]}}
                """.formatted(page, total, key, key)).build();
    }

    private final class Fixture implements AutoCloseable {
        private final MockWebServer server = new MockWebServer();
        private final jakarta.persistence.EntityManagerFactory emf = new DatabaseBootstrap(
                new AppPaths(temp.resolve("db"), temp.resolve("home")), PersistenceEntities.ALL).open();
        private final JpaTransactionRunner tx = new JpaTransactionRunner(emf);
        private final java.util.concurrent.ExecutorService reads = Executors.newFixedThreadPool(2);
        private final java.util.concurrent.ExecutorService writes = Executors.newSingleThreadExecutor();
        private final List<PublicDataSyncService.Progress> progress = new CopyOnWriteArrayList<>();
        private final List<okhttp3.HttpUrl> requested = new CopyOnWriteArrayList<>();
        private final java.util.concurrent.atomic.AtomicReference<String> token =
                new java.util.concurrent.atomic.AtomicReference<>(TEST_KEY);
        private final PublicDataSyncService service;
        /** 시드 매장 수. 동기화로 늘어난 매장만 비교한다. */
        private final long baseline;

        private Fixture() throws Exception {
            this(http -> List.of(new DatagoProvider(SOURCE, QuerySpec.DATAGO, new PublicDataProvider.PagingPolicy(100, 10_000, false),
                    new BusanFoodResponseParser(), new DatagoTransport(http))));
        }

        private Fixture(java.util.function.Function<OkHttpClient, List<PublicDataProvider>> providers) throws Exception {
            server.start();
            var gateway = server.url("/");
            var http = new OkHttpClient.Builder().callTimeout(Duration.ofSeconds(7)).addInterceptor(chain -> {
                var url = chain.request().url();
                assertEquals("apis.data.go.kr", url.host());
                assertTrue(url.isHttps());
                requested.add(url);
                var local = url.newBuilder().scheme(gateway.scheme()).host(gateway.host()).port(gateway.port()).build();
                return chain.proceed(chain.request().newBuilder().url(local).build());
            }).build();
            var accounts = new JpaLoginAccountRepository(tx);
            var clock = Clock.systemUTC();
            service = new PublicDataSyncService(providers.apply(http),
                    source -> token.get(), new AccessGuard(accounts::findActiveRole), tx,
                    new CatalogImportService(tx, new JpaStoreCatalogRepository(tx), clock), new JpaSyncRunRepository(tx),
                    reads, writes, clock, progress::add);
            baseline = storeCount();
        }

        private PublicDataSyncService.Progress end() throws InterruptedException {
            service.awaitIdle(8);
            var latest = progress.get(progress.size() - 1);
            assertFalse(latest.running(), "작업이 시간 안에 종료되어야 한다");
            return latest;
        }

        private PublicDataSyncService.Progress latest(PublicDataSource source) {
            for (int i = progress.size() - 1; i >= 0; i--) {
                if (progress.get(i).source() == source) {
                    return progress.get(i);
                }
            }
            return PublicDataSyncService.Progress.idle(source);
        }

        /** 해당 출처가 끝날 때까지(최대 8초) 기다린다. */
        private PublicDataSyncService.Progress awaitFinal(PublicDataSource source) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < deadline) {
                var latest = latest(source);
                if (latest.phase() != PublicDataSyncService.Phase.IDLE && !latest.running()) {
                    return latest;
                }
                Thread.sleep(20);
            }
            throw new AssertionError(source + " 동기화가 시간 안에 끝나지 않았습니다");
        }

        private long storeCount() {
            return tx.readOnly(() -> tx.currentEntityManager()
                    .createQuery("select count(s) from StoreEntity s", Long.class).getSingleResult());
        }

        private Object[] source(String externalKey) {
            return tx.readOnly(() -> (Object[]) tx.currentEntityManager().createNativeQuery("""
                    SELECT r.source_status, r.last_seen_at, r.store_id, s.business_status
                    FROM STORE_SOURCE_RECORD r JOIN STORE s ON r.store_id = s.id
                    WHERE r.source_code = :code AND r.external_key = :key
                    """).setParameter("code", SOURCE.sourceCode()).setParameter("key", externalKey).getSingleResult());
        }

        private long otherSourceMissing() {
            return tx.readOnly(() -> tx.currentEntityManager().createQuery("""
                    select count(r) from StoreSourceRecordEntity r
                    where r.sourceCode <> :code and r.sourceStatus = 'MISSING'
                    """, Long.class).setParameter("code", SOURCE.sourceCode()).getSingleResult());
        }

        @Override public void close() throws Exception {
            service.stopAccepting();
            service.awaitIdle(8);
            reads.shutdownNow();
            writes.shutdown();
            server.close();
            emf.close();
        }
    }
}
