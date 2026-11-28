package org.example.rsis.dev;

import jakarta.persistence.EntityManagerFactory;
import org.example.rsis.application.port.media.ImageService;
import org.example.rsis.application.store.BookmarkService;
import org.example.rsis.application.store.StoreDetailService;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.bootstrap.DatabaseBootstrap;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.infrastructure.persistence.JpaTransactionRunner;
import org.example.rsis.infrastructure.persistence.PersistenceEntities;
import org.example.rsis.infrastructure.persistence.repository.JpaBookmarkRepository;
import org.example.rsis.infrastructure.persistence.repository.JpaStoreDetailRepository;
import org.example.rsis.infrastructure.map.LoopbackMapHttpServer;
import org.example.rsis.ui.components.widget.AppShellSidebar;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.navigation.CardLayoutRouter;
import org.example.rsis.ui.navigation.NavSection;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.PlaceholderScreen;
import org.example.rsis.ui.screens.bookmark.BookmarkController;
import org.example.rsis.ui.screens.detail.StoreDetailController;
import org.example.rsis.ui.screens.detail.StoreDetailScreen;
import org.example.rsis.ui.screens.detail.StoreDetailState;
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
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 개발용: V3 초기 데이터가 든 임시 H2로 상세 화면(메뉴·정보·리뷰 탭, 좌표 없음, 없음·오류)을 창 없이 PNG로 그린다.
 * 미리보기용으로 임시 DB에서 한 가게에 관리자 수정(영업시간) 1건, 리뷰 작성자 1명 탈퇴를 넣는다.
 *
 * <pre>.\gradlew.bat detailGallery   # build/screen-gallery/detail-*.png</pre>
 */
public final class StoreDetailScreenGallery {

    private StoreDetailScreenGallery() {
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/screen-gallery");
        outDir.mkdirs();
        AppTypography type = AppTypography.from(AppFonts.load());
        AppIcons.load();

        Path tmp = Files.createTempDirectory("rsis-detail-gallery");
        AppPaths paths = new AppPaths(tmp.resolve("db"), tmp.resolve("home"));
        ExecutorService dbRead = Executors.newSingleThreadExecutor();
        try (EntityManagerFactory emf = new DatabaseBootstrap(paths, PersistenceEntities.ALL).open()) {
            renderGallery(outDir, type, paths, emf, dbRead);
        } finally {
            dbRead.shutdown();
        }
    }

    private static void renderGallery(File outDir, AppTypography type, AppPaths paths, EntityManagerFactory emf,
                                      ExecutorService dbRead) throws Exception {
        long rich;
        long noCoords;
        try (Connection c = DriverManager.getConnection(paths.jdbcUrl(), "sa", ""); Statement st = c.createStatement()) {
            rich = single(st, "SELECT store_id FROM REVIEW GROUP BY store_id ORDER BY COUNT(*) DESC, store_id LIMIT 1");
            noCoords = single(st, "SELECT id FROM STORE WHERE id <> " + rich + " ORDER BY id LIMIT 1");
            st.executeUpdate("UPDATE STORE SET latitude = NULL, longitude = NULL WHERE id = " + noCoords);
            st.execute("INSERT INTO STORE_OVERRIDE (store_id, field_name, field_value, updated_by, updated_at)"
                    + " SELECT id, 'business_hours', business_hours, 1, CURRENT_TIMESTAMP FROM STORE WHERE id = " + rich);
            st.execute("UPDATE APP_USER SET status = 'WITHDRAWN' WHERE id = (SELECT author_id FROM REVIEW WHERE store_id = "
                    + rich + " ORDER BY created_at DESC, id DESC LIMIT 1 OFFSET 1)");
        }
        var tx = new JpaTransactionRunner(emf);
        var service = new StoreDetailService(tx, new JpaStoreDetailRepository(tx));
        var bookmarks = new BookmarkService(tx, new JpaBookmarkRepository(tx), Clock.systemUTC());

        AppTheme light = AppTheme.of(ResolvedTheme.LIGHT, type);
        AppTheme dark = AppTheme.of(ResolvedTheme.DARK, type);
        StoreDetailController.Loader loader = service::load;
        render(outDir, "detail-menu-light", light, 1440, 920, loader, service, bookmarks, dbRead, rich, c -> { });
        render(outDir, "detail-info-light", light, 1440, 920, loader, service, bookmarks, dbRead, rich, c -> c.selectTab(StoreDetailState.Tab.INFO));
        render(outDir, "detail-review-light", light, 1440, 920, loader, service, bookmarks, dbRead, rich, c -> c.selectTab(StoreDetailState.Tab.REVIEW));
        render(outDir, "detail-menu-dark", dark, 1440, 920, loader, service, bookmarks, dbRead, rich, c -> { });
        render(outDir, "detail-review-dark-p2", dark, 1440, 920, loader, service, bookmarks, dbRead, rich, c -> {
            c.selectTab(StoreDetailState.Tab.REVIEW);
            c.changeReviewSort(ReviewSort.RATING_ASC);
            c.goToReviewPage(2);
        });
        render(outDir, "detail-info-nocoords", light, 1440, 920, loader, service, bookmarks, dbRead, noCoords, c -> c.selectTab(StoreDetailState.Tab.INFO));
        render(outDir, "detail-compact-1024", light, 1024, 700, loader, service, bookmarks, dbRead, rich, c -> { });
        render(outDir, "detail-info-compact-1024", light, 1024, 700, loader, service, bookmarks, dbRead, rich,
                c -> c.selectTab(StoreDetailState.Tab.INFO));
        render(outDir, "detail-not-found", light, 1440, 920, loader, service, bookmarks, dbRead, 999_999, c -> { });
        render(outDir, "detail-error", dark, 1440, 920, id -> {
            throw new IllegalStateException("미리보기용 오류");
        }, service, bookmarks, dbRead, rich, c -> { });
    }

    private static long single(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            if (!rs.next()) {
                throw new IllegalStateException("상세 미리보기 데이터를 찾을 수 없습니다: " + sql);
            }
            return rs.getLong(1);
        }
    }

    private static void render(File outDir, String name, AppTheme theme, int width, int height,
                               StoreDetailController.Loader loader, StoreDetailService service, BookmarkService bookmarks,
                               ExecutorService dbRead, long storeId,
                               Consumer<StoreDetailController> scenario) throws Exception {
        Preview[] previewRef = new Preview[1];
        var renderFailure = new AtomicReference<RuntimeException>();
        SwingUtilities.invokeAndWait(() -> {
            AppThemeDefaults.install(theme);
            var store = new EdtStateStore<>(StoreDetailState.INITIAL);
            var controller = new StoreDetailController(store, loader, service::reviews,
                    dbRead, task -> SwingUtilities.invokeLater(() -> {
                        try {
                            task.run();
                        } catch (RuntimeException e) {
                            renderFailure.compareAndSet(null, e);
                        }
                    }));
            CardLayoutRouter.Builder builder = CardLayoutRouter.builder();
            for (NavSection s : NavSection.values()) {
                builder.screen(s.root().getClass(), () -> new PlaceholderScreen(s.label(), theme));
            }
            var mapPanel = new KakaoMapPanel(theme, new LoopbackMapHttpServer(""), 18765, dbRead, uri -> { }, text -> { });
            var bookmarkController = new BookmarkController(new EdtStateStore<>(Optional.empty()),
                    new EdtStateStore<>(BookmarkController.State.GUEST), bookmarks, dbRead, dbRead);
            builder.screen(ScreenRoute.StoreDetail.class, () -> new StoreDetailScreen(theme, store, controller, () -> { },
                    () -> "검색 상태 유지됨 · 해운대구 · 한식", mapPanel, ImageService.NONE,
                    bookmarkController, () -> { }, (owner, appTheme, id, storeName, onSaved) -> { }));
            CardLayoutRouter router = builder.build();
            AppShellSidebar sidebar = new AppShellSidebar(theme, router);
            JPanel root = new JPanel(new BorderLayout());
            root.add(sidebar, BorderLayout.WEST);
            root.add(router.container(), BorderLayout.CENTER);
            router.navigateRoot(new ScreenRoute.Explore());
            router.navigate(new ScreenRoute.StoreDetail(storeId, false));
            root.setSize(width, height);
            previewRef[0] = new Preview(root, sidebar, router, controller);
        });
        Preview preview = previewRef[0];
        try {
            // 단일 DB 실행기에서 앞선 작업이 EDT에 결과를 전달할 때까지 기다린다.
            dbRead.submit(() -> { }).get();
            SwingUtilities.invokeAndWait(() -> {
                checkRenderFailure(name, renderFailure.get());
                scenario.accept(preview.controller());
            });
            dbRead.submit(() -> { }).get();
            SwingUtilities.invokeAndWait(() -> checkRenderFailure(name, renderFailure.get()));
            writePreview(outDir, name, width, height, preview.root());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                preview.sidebar().dispose();
                preview.router().dispose();
            });
        }
    }

    private record Preview(JPanel root, AppShellSidebar sidebar, CardLayoutRouter router, StoreDetailController controller) { }

    private static void checkRenderFailure(String name, RuntimeException failure) {
        if (failure != null) {
            throw new IllegalStateException("상세 미리보기를 그리지 못했습니다: " + name, failure);
        }
    }

    private static void writePreview(File outDir, String name, int width, int height, JPanel root) throws Exception {
        // 줄바꿈 폭이 정해진 뒤 높이가 바뀌므로 몇 번 배치한다.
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
}
