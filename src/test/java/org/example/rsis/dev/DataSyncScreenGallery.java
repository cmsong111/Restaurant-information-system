package org.example.rsis.dev;

import jakarta.persistence.EntityManagerFactory;
import okhttp3.OkHttpClient;
import org.example.rsis.application.port.external.SourcePayloadDecoder;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.sync.CatalogImportService;
import org.example.rsis.application.sync.PublicDataSyncService;
import org.example.rsis.application.sync.SourceMergeReviewService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.sync.DefaultSourcePriority;
import org.example.rsis.domain.sync.ImportedStoreRecord;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.infrastructure.external.datago.BusanExemplaryResponseParser;
import org.example.rsis.infrastructure.external.datago.BusanFoodResponseParser;
import org.example.rsis.infrastructure.external.datago.DatagoProvider;
import org.example.rsis.infrastructure.external.datago.DatagoTransport;
import org.example.rsis.infrastructure.external.datago.QuerySpec;
import org.example.rsis.application.port.external.PublicDataProvider;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaLoginAccountRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreCatalogRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaSyncRunRepository;
import org.example.rsis.domain.sync.SyncRun;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.sync.DataSyncScreen;
import org.example.rsis.ui.screens.sync.MergeReviewController;
import org.example.rsis.ui.screens.sync.SyncBoard;
import org.example.rsis.ui.screens.sync.SyncHistoryController;
import org.example.rsis.ui.state.EdtStateStore;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppTypography;
import org.example.rsis.domain.settings.ResolvedTheme;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/**
 * 개발용: 모범음식점 실측을 반영한 임시 DB로 데이터 동기화 화면(출처 카드 2장 · 병합 검토 · 이력)을 PNG로 그린다.
 * 네트워크를 쓰지 않는다(동기화 실행 없음).
 *
 * <pre>.\gradlew.bat syncGallery   # build/screen-gallery/sync-*.png</pre>
 */
public final class DataSyncScreenGallery {

    private static final Optional<UserSession> ADMIN = Optional.of(new UserSession(1, "관리자", UserSession.Role.SYSTEM_ADMIN));

    private DataSyncScreenGallery() {
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/screen-gallery");
        outDir.mkdirs();
        AppTypography type = AppTypography.from(AppFonts.load());
        AppIcons.load();
        Path tmp = Files.createTempDirectory("rsis-sync-gallery");
        ExecutorService reads = Executors.newSingleThreadExecutor();
        ExecutorService writes = Executors.newSingleThreadExecutor();
        try (EntityManagerFactory emf = new DatabaseBootstrap(new AppPaths(tmp.resolve("db"), tmp.resolve("home")),
                PersistenceEntities.ALL).open()) {
            var tx = new JpaTransactionRunner(emf);
            var catalog = new JpaStoreCatalogRepository(tx);
            // 임시 갤러리 DB에서 최신 스키마를 사용하고, 병합 전 카탈로그는 원본 데이터로 구성한다.
            tx.writeTxVoid(() -> {
                for (String entity : List.of("ReviewEntity", "MenuItemEntity", "StoreSourceRecordEntity", "StoreEntity")) {
                    tx.currentEntityManager().createQuery("delete from " + entity).executeUpdate();
                }
            });
            // 시드에는 검토 대기가 없으므로 부산맛집 원본(병합 전)에 모범음식점을 반영해 검토 대기를 만든다.
            var seedImporter = new CatalogImportService(tx, catalog, Clock.systemUTC());
            seedImporter.apply(PublicDataSource.BUSAN_FOOD, BusanFoodFixtures.loadAll());
            seedImporter.apply(PublicDataSource.BUSAN_EXEMPLARY, exemplary());
            var access = new AccessGuard(new JpaLoginAccountRepository(tx)::findActiveRole);
            var transport = new DatagoTransport(new OkHttpClient());
            List<PublicDataProvider> providers = List.of(
                    new DatagoProvider(PublicDataSource.BUSAN_FOOD, QuerySpec.DATAGO,
                            new PublicDataProvider.PagingPolicy(100, 10_000, false), new BusanFoodResponseParser(), transport),
                    new DatagoProvider(PublicDataSource.BUSAN_EXEMPLARY, QuerySpec.DATAGO,
                            new PublicDataProvider.PagingPolicy(100, 10_000, true), new BusanExemplaryResponseParser(), transport));
            var runs = new JpaSyncRunRepository(tx);
            tx.writeTxVoid(() -> {
                var now = Clock.systemUTC().instant();
                var source = providers.get(0);
                long id = runs.start(source.source(), source.endpoint(), 1, now);
                runs.finish(id, SyncRun.Status.SUCCESS, new SyncRun.Counts(14, 8, 500, 0, 7, 3, 2),
                        Optional.empty(), now);
            });
            var sync = new PublicDataSyncService(providers, source -> null, access, tx,
                    new CatalogImportService(tx, catalog, Clock.systemUTC()), runs,
                    reads, writes, Clock.systemUTC(), update -> { });
            var review = new SourceMergeReviewService(tx, access, catalog, SourcePayloadDecoder.of(providers),
                    new DefaultSourcePriority(), Clock.systemUTC());

            for (ResolvedTheme mode : ResolvedTheme.values()) {
                AppTheme theme = AppTheme.of(mode, type);
                String suffix = mode.name().toLowerCase();
                var session = new EdtStateStore<Optional<UserSession>>(ADMIN);
                var board = new EdtStateStore<>(SyncBoard.initial(sync.sources()));
                var mergeStore = new EdtStateStore<>(MergeReviewController.State.INITIAL);
                var merge = new MergeReviewController(mergeStore, review, session::current, reads, writes,
                        SwingUtilities::invokeLater, () -> { });
                var historyStore = new EdtStateStore<>(SyncHistoryController.State.INITIAL);
                var history = new SyncHistoryController(historyStore, sync, reads);
                DataSyncScreen[] screen = new DataSyncScreen[1];
                SwingUtilities.invokeAndWait(() -> {
                    screen[0] = new DataSyncScreen(theme, session, board, sync, history, merge, () -> { });
                    screen[0].onEnter(new ScreenRoute.DataSync(true));
                });
                await(() -> !mergeStore.current().loading() && !mergeStore.current().items().isEmpty());
                write(outDir, "sync-review-" + suffix, screen[0].component(), 1440, 1400);

                long[] first = new long[1];
                SwingUtilities.invokeAndWait(() -> {
                    first[0] = mergeStore.current().items().get(0).candidate().recordId();
                    merge.link(first[0]);
                });
                await(() -> mergeStore.current().items().get(0).status() == MergeReviewController.Status.LINKED);
                write(outDir, "sync-review-linked-" + suffix, screen[0].component(), 1440, 1400);
                SwingUtilities.invokeAndWait(() -> merge.unlink(first[0]));
                await(() -> mergeStore.current().items().get(0).status() == MergeReviewController.Status.PENDING);
                await(() -> historyStore.current().history().isPresent());
                SwingUtilities.invokeAndWait(() -> session.update(ignored -> Optional.empty()));
                write(outDir, "sync-history-" + suffix, screen[0].component(), 1024, 700);
                SwingUtilities.invokeAndWait(() -> screen[0].onLeave());
            }
        } finally {
            reads.shutdown();
            writes.shutdown();
        }
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (System.nanoTime() < deadline) {
            boolean[] done = new boolean[1];
            SwingUtilities.invokeAndWait(() -> done[0] = condition.getAsBoolean());
            if (done[0]) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("미리보기 상태가 준비되지 않았습니다");
    }

    private static void write(File outDir, String name, JComponent root, int width, int height) throws Exception {
        SwingUtilities.invokeAndWait(() -> root.setSize(width, height));
        for (int i = 0; i < 3; i++) {
            SwingUtilities.invokeAndWait(() -> layoutTree(root));
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        SwingUtilities.invokeAndWait(() -> {
            Graphics2D g = image.createGraphics();
            try {
                root.printAll(g);
            } finally {
                g.dispose();
            }
        });
        File out = new File(outDir, name + ".png");
        ImageIO.write(image, "png", out);
        System.out.println("wrote " + out.getAbsolutePath());
    }

    private static void layoutTree(Component c) {
        if (c instanceof Container container) {
            container.invalidate();
            container.doLayout();
            for (Component child : container.getComponents()) {
                layoutTree(child);
            }
        }
    }

    private static List<ImportedStoreRecord> exemplary() throws Exception {
        var parser = new BusanExemplaryResponseParser();
        var byKey = new LinkedHashMap<String, ImportedStoreRecord>();
        for (int p = 1; p <= 3; p++) {
            try (InputStream in = DataSyncScreenGallery.class.getResourceAsStream("/datago/busan-exemplary/full/page-" + p + ".json")) {
                parser.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)).records()
                        .forEach(r -> byKey.putIfAbsent(r.externalKey(), r));
            }
        }
        return List.copyOf(byKey.values());
    }
}
