package org.example.rsis.ui.screens.sync;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.application.sync.SourceMergeReviewService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.ui.state.EdtStateStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 컨트롤러를 실제 EDT·실행기·H2로 돌린다. 세션 상태({@link EdtStateStore})를 쓰기 스레드에서 읽으면 예외가 나므로,
 * 버튼을 누른 EDT에서 미리 읽어 넘기는지 확인한다.
 */
class MergeReviewControllerTest {

    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));

    @TempDir
    Path tempDir;
    private EntityManagerFactory emf;
    private ExecutorService reads;
    private ExecutorService writes;
    private EdtStateStore<MergeReviewController.State> store;
    private EdtStateStore<Optional<UserSession>> session;
    private MergeReviewController controller;
    private final AtomicInteger catalogChanges = new AtomicInteger();
    private int pendingBefore;

    @BeforeEach
    void setUp() throws Exception {
        emf = new DatabaseBootstrap(new AppPaths(tempDir.resolve("db"), tempDir.resolve("home")), PersistenceEntities.ALL).migrateOnlyUpTo("2").open();
        var tx = new JpaTransactionRunner(emf);
        var catalog = new JpaStoreCatalogRepository(tx);
        var importer = new CatalogImportService(tx, catalog, Clock.systemUTC());
        importer.apply(PublicDataSource.BUSAN_FOOD, org.example.rsis.dev.BusanFoodFixtures.loadAll());
        pendingBefore = importer.apply(PublicDataSource.BUSAN_EXEMPLARY, exemplary()).pending();
        var review = new SourceMergeReviewService(tx, new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole), catalog,
                (source, payload) -> (source == PublicDataSource.BUSAN_FOOD ? new BusanFoodResponseParser()
                        : new BusanExemplaryResponseParser()).parseItem(payload),
                new DefaultSourcePriority(), Clock.systemUTC());
        reads = Executors.newSingleThreadExecutor();
        writes = Executors.newSingleThreadExecutor();
        SwingUtilities.invokeAndWait(() -> {
            store = new EdtStateStore<>(MergeReviewController.State.INITIAL);
            session = new EdtStateStore<>(ADMIN);
            controller = new MergeReviewController(store, review, session::current, reads, writes,
                    SwingUtilities::invokeLater, catalogChanges::incrementAndGet);
            controller.refresh();
        });
        await(s -> !s.loading() && !s.items().isEmpty());
    }

    @AfterEach
    void tearDown() {
        reads.shutdownNow();
        writes.shutdownNow();
        emf.close();
    }

    @Test
    void linkAndUnlinkUpdateTheCardInPlace() throws Exception {
        var first = onEdt(() -> store.current().items().get(0));
        assertEquals(pendingBefore, onEdt(() -> store.current().total()));
        assertEquals(MergeReviewController.PAGE_SIZE, onEdt(() -> store.current().items().size()));

        SwingUtilities.invokeAndWait(() -> controller.link(first.candidate().recordId()));
        var linked = await(s -> s.items().get(0).status() == MergeReviewController.Status.LINKED);

        assertEquals(first.candidate().storeId(), linked.items().get(0).storeId());
        assertEquals(2, linked.items().get(0).linkedSources());
        assertEquals(pendingBefore - 1, linked.total());
        assertTrue(linked.message().isEmpty());
        assertEquals(1, catalogChanges.get(), "연결하면 탐색·추천 목록에 알린다");

        SwingUtilities.invokeAndWait(() -> controller.unlink(first.candidate().recordId()));
        await(s -> s.items().get(0).status() == MergeReviewController.Status.PENDING);
        assertEquals(2, catalogChanges.get());
    }

    @Test
    void keepingSeparateMarksTheCardAsSeparated() throws Exception {
        long id = onEdt(() -> store.current().items().get(1).candidate().recordId());

        SwingUtilities.invokeAndWait(() -> controller.keepSeparate(id));
        var done = await(s -> s.items().get(1).status() == MergeReviewController.Status.SEPARATED);

        assertTrue(done.items().get(1).storeId().isPresent());
        assertEquals(pendingBefore - 1, done.total());
    }

    @Test
    void permissionFailureRestoresTheCardWithAMessage() throws Exception {
        long id = onEdt(() -> store.current().items().get(0).candidate().recordId());
        SwingUtilities.invokeAndWait(() -> {
            session.update(old -> Optional.of(new UserSession(2, "회원", UserSession.Role.USER)));
            controller.link(id);
        });

        var failed = await(s -> s.message().isPresent());

        assertEquals(MergeReviewController.Status.PENDING, failed.items().get(0).status());
        assertTrue(failed.message().orElseThrow().contains("시스템 관리자"));
    }

    private MergeReviewController.State await(Predicate<MergeReviewController.State> condition) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (System.nanoTime() < deadline) {
            var current = onEdt(() -> store.current());
            if (condition.test(current)) {
                return current;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("상태가 시간 안에 바뀌지 않았습니다: " + onEdt(() -> store.current()));
    }

    private static <T> T onEdt(java.util.function.Supplier<T> read) throws Exception {
        var result = new AtomicReference<T>();
        SwingUtilities.invokeAndWait(() -> result.set(read.get()));
        return result.get();
    }

    private static List<ImportedStoreRecord> exemplary() throws Exception {
        var parser = new BusanExemplaryResponseParser();
        var byKey = new LinkedHashMap<String, ImportedStoreRecord>();
        for (int p = 1; p <= 3; p++) {
            try (InputStream in = MergeReviewControllerTest.class.getResourceAsStream("/datago/busan-exemplary/full/page-" + p + ".json")) {
                parser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).records()
                        .forEach(r -> byKey.putIfAbsent(r.externalKey(), r));
            }
        }
        return List.copyOf(byKey.values());
    }
}
