package org.example.rsis.dev;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.port.media.ImageService;
import org.example.rsis.application.store.StoreSearchService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.infrastructure.map.LoopbackMapHttpServer;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreQueryRepository;
import org.example.rsis.ui.components.widget.AppShellSidebar;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.navigation.CardLayoutRouter;
import org.example.rsis.ui.navigation.NavSection;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.PlaceholderScreen;
import org.example.rsis.ui.screens.explore.ExploreController;
import org.example.rsis.ui.screens.explore.ExploreScreen;
import org.example.rsis.ui.screens.explore.ExploreState;
import org.example.rsis.ui.state.EdtStateStore;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppThemeDefaults;
import org.example.rsis.ui.theme.AppTypography;

import javax.imageio.ImageIO;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * 개발용: V3 초기 데이터(실측 539건)가 든 임시 H2로 탐색 화면을 창 없이 그려 PNG로 저장한다(헤드리스 가능).
 *
 * <pre>.\gradlew.bat exploreGallery   # build/screen-gallery/explore-*.png</pre>
 */
public final class ExploreScreenGallery {

    private ExploreScreenGallery() {
    }

    /** 제출 즉시 같은 스레드(EDT)에서 실행하는 실행기 — 미리보기를 결정적으로 그리기 위함. */
    static final class InlineExecutor extends AbstractExecutorService {
        @Override public void execute(Runnable command) { command.run(); }
        @Override public void shutdown() { }
        @Override public List<Runnable> shutdownNow() { return List.of(); }
        @Override public boolean isShutdown() { return false; }
        @Override public boolean isTerminated() { return false; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return true; }
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/screen-gallery");
        outDir.mkdirs();
        AppTypography type = AppTypography.from(AppFonts.load());
        AppIcons.load();

        Path tmp = Files.createTempDirectory("rsis-gallery");
        EntityManagerFactory seeded = open(tmp.resolve("seeded"), null); // V3 초기 데이터(실측 539건) 포함
        var tx = new JpaTransactionRunner(seeded);
        var seededSearch = new StoreSearchService(tx, new JpaStoreQueryRepository(tx));

        EntityManagerFactory empty = open(tmp.resolve("empty"), "2");
        var emptyTx = new JpaTransactionRunner(empty);
        var emptySearch = new StoreSearchService(emptyTx, new JpaStoreQueryRepository(emptyTx));

        AppTheme light = AppTheme.of(ResolvedTheme.LIGHT, type);
        AppTheme dark = AppTheme.of(ResolvedTheme.DARK, type);
        render(outDir, "explore-light", light, 1440, 920, seededSearch::search, c -> { });
        render(outDir, "explore-dark", dark, 1440, 920, seededSearch::search, c -> { });
        render(outDir, "explore-compact-1024", light, 1024, 680, seededSearch::search,
                c -> c.changeDistrict(Optional.of(BusanDistrict.HAEUNDAE)));
        render(outDir, "explore-no-results", light, 1440, 920, seededSearch::search, c -> c.changeQuery("존재하지않는가게"));
        render(outDir, "explore-empty-catalog", light, 1440, 920, emptySearch::search, c -> { });
        render(outDir, "explore-error", dark, 1440, 920, (c, p) -> {
            throw new IllegalStateException("미리보기용 오류");
        }, c -> { });
        seeded.close();
        empty.close();
        System.exit(0);
    }

    private static EntityManagerFactory open(Path dir, String upToVersion) {
        var bootstrap = new DatabaseBootstrap(new AppPaths(dir.resolve("db"), dir.resolve("home")), PersistenceEntities.ALL);
        return (upToVersion == null ? bootstrap : bootstrap.migrateOnlyUpTo(upToVersion)).open();
    }

    private static void render(File outDir, String name, AppTheme theme, int width, int height,
                               ExploreController.Searcher searcher, Consumer<ExploreController> scenario) throws Exception {
        JPanel root = new JPanel(new BorderLayout());
        SwingUtilities.invokeAndWait(() -> {
            AppThemeDefaults.install(theme);
            var store = new EdtStateStore<>(ExploreState.INITIAL);
            var executor = new InlineExecutor();
            var controller = new ExploreController(store, searcher, executor, Runnable::run, StoreSearchService.DEFAULT_PAGE_SIZE);
            var mapPanel = new KakaoMapPanel(theme, new LoopbackMapHttpServer(""), 18765, executor, uri -> { }, text -> { });
            CardLayoutRouter.Builder builder = CardLayoutRouter.builder();
            for (NavSection s : NavSection.values()) {
                builder.screen(s.root().getClass(), () -> new PlaceholderScreen(s.label(), theme));
            }
            builder.screen(ScreenRoute.Explore.class, () -> new ExploreScreen(theme, store, controller, r -> { }, s -> { },
                    mapPanel, ImageService.NONE));
            CardLayoutRouter router = builder.build();
            root.add(new AppShellSidebar(theme, router), BorderLayout.WEST);
            root.add(router.container(), BorderLayout.CENTER);
            router.navigateRoot(new ScreenRoute.Explore());
            scenario.accept(controller);

            root.setSize(width, height);
        });
        // 키가 없는 지도 상태가 EDT에 반영된 뒤 그린다.
        SwingUtilities.invokeAndWait(() -> {
            layoutTree(root);
            layoutTree(root); // 줄바꿈·분할 창 폭이 정해진 뒤 한 번 더 배치
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = image.createGraphics();
            root.printAll(g);
            g.dispose();
            try {
                File out = new File(outDir, name + ".png");
                ImageIO.write(image, "png", out);
                System.out.println("wrote " + out.getAbsolutePath());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void layoutTree(Component c) {
        if (c instanceof Container container) {
            container.doLayout();
            for (Component child : container.getComponents()) {
                layoutTree(child);
            }
        }
    }
}
