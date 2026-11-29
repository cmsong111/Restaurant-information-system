package org.example.rsis.dev;

import org.example.rsis.RsisApplication;
import org.example.rsis.bootstrap.AppPaths;
import org.example.rsis.ui.components.base.TabBar;
import org.example.rsis.ui.navigation.MainFrame;
import org.example.rsis.ui.navigation.ScreenRoute;

import javax.imageio.ImageIO;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.image.BufferedImage;
import java.awt.image.MultiResolutionImage;
import java.awt.image.RenderedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 개발용: 시드 데이터로 시작한 실제 앱에서 README 화면을 캡처한다.
 * 카카오 지도는 키 미설정 상태로 표시한다. 창이 다른 창에 가려지지 않게 한다.
 *
 * <pre>.\gradlew.bat readmeScreenshots   # img/v2/*.png (Light, Dark 두 번 실행)</pre>
 *
 * 인자: {@code <출력 폴더> <LIGHT|DARK> [상세 storeId]}
 */
public final class ReadmeScreenshots {

    private static final int WIDTH = 1440;
    private static final int HEIGHT = 920;

    private ReadmeScreenshots() {
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "img/v2");
        String theme = args.length > 1 ? args[1] : "LIGHT";
        long storeId = args.length > 2 ? Long.parseLong(args[2]) : 132L;
        outDir.mkdirs();
        var screenshotHome = Files.createTempDirectory("rsis-readme-");
        System.setProperty(AppPaths.APP_HOME_PROPERTY, screenshotHome.resolve("app").toString());
        System.setProperty(AppPaths.DB_PATH_PROPERTY, screenshotHome.resolve("db").toString());
        System.setProperty(RsisApplication.THEME_PROPERTY, theme);
        String suffix = theme.toLowerCase(Locale.ROOT);

        RsisApplication.main(new String[0]);
        MainFrame frame = awaitFrame();
        Robot robot = new Robot();
        onEdt(() -> {
            frame.setAlwaysOnTop(true);
            frame.setSize(WIDTH, HEIGHT);
            frame.setLocationRelativeTo(null);
            frame.setTopBannerVisible(false);
            frame.toFront();
        });
        Thread.sleep(6000); // 첫 검색·사진·지도 초기화

        capture(robot, frame, outDir, "explore-" + suffix);

        onEdt(() -> frame.router().navigate(new ScreenRoute.StoreDetail(storeId, false)));
        Thread.sleep(5000);
        capture(robot, frame, outDir, "detail-menu-" + suffix); // 상세는 메뉴 탭으로 열린다

        chooseTab(frame, 0);
        Thread.sleep(5000);
        capture(robot, frame, outDir, "detail-info-" + suffix);
        chooseTab(frame, 2);
        Thread.sleep(2500);
        capture(robot, frame, outDir, "detail-review-" + suffix);
        onEdt(() -> frame.router().navigateRoot(new ScreenRoute.Recommend()));
        Thread.sleep(5000);
        capture(robot, frame, outDir, "recommend-" + suffix);

        captureRoute(robot, frame, outDir, new ScreenRoute.DataSync(false), "sync-" + suffix);
        captureRoute(robot, frame, outDir, new ScreenRoute.AdminStores(storeId), "admin-stores-" + suffix);
        captureRoute(robot, frame, outDir, new ScreenRoute.AdminStoreDetail(storeId), "admin-store-detail-" + suffix);
        captureRoute(robot, frame, outDir, new ScreenRoute.AdminUsers(), "admin-members-" + suffix);
        captureRoute(robot, frame, outDir, new ScreenRoute.Settings(), "settings-" + suffix);
        onEdt(() -> frame.router().navigate(new ScreenRoute.Licenses()));
        Thread.sleep(1500);
        capture(robot, frame, outDir, "licenses-" + suffix);

        onEdt(() -> {
            frame.router().navigateRoot(new ScreenRoute.Explore());
            frame.setSize(1024, 700);
            frame.setLocationRelativeTo(null);
        });
        Thread.sleep(4000);
        capture(robot, frame, outDir, "explore-compact-1024-" + suffix);
        System.exit(0);
    }

    private static void captureRoute(Robot robot, MainFrame frame, File outDir, ScreenRoute route,
                                     String name) throws Exception {
        onEdt(() -> frame.router().navigateRoot(route));
        Thread.sleep(1500);
        capture(robot, frame, outDir, name);
    }

    private static MainFrame awaitFrame() throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            for (Frame f : Frame.getFrames()) {
                if (f instanceof MainFrame main && main.isShowing()) {
                    return main;
                }
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("메인 창이 30초 안에 열리지 않았습니다");
    }

    private static void chooseTab(MainFrame frame, int index) throws Exception {
        onEdt(() -> find(frame, TabBar.class).filter(Component::isShowing)
                .orElseThrow(() -> new IllegalStateException("TabBar 없음"))
                .choose(index));
    }

    private static <T> Optional<T> find(Component c, Class<T> type) {
        if (type.isInstance(c) && c.isShowing()) {
            return Optional.of(type.cast(c));
        }
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                Optional<T> found = find(child, type);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }

    /** 제목 표시줄과 Windows의 보이지 않는 창 테두리를 빼고 내용 영역만 찍는다. 고DPI면 실제 픽셀 해상도로 저장한다. */
    private static void capture(Robot robot, MainFrame frame, File outDir, String name) throws Exception {
        AtomicReference<Rectangle> area = new AtomicReference<>();
        onEdt(() -> {
            frame.toFront();
            // 시작 시 첫 사이드바 항목에 남은 키보드 포커스 링이 찍히지 않게 한다.
            KeyboardFocusManager.getCurrentKeyboardFocusManager().clearFocusOwner();
            JRootPane root = frame.getRootPane();
            Point p = root.getLocationOnScreen();
            Dimension d = root.getSize();
            // 가장자리 1px 창 테두리를 뺀다.
            area.set(new Rectangle(p.x + 1, p.y, d.width - 2, d.height - 1));
        });
        robot.waitForIdle();
        Thread.sleep(300);
        MultiResolutionImage shot = robot.createMultiResolutionScreenCapture(area.get());
        Image best = shot.getResolutionVariants().stream()
                .max((a, b) -> Integer.compare(a.getWidth(null), b.getWidth(null)))
                .orElseThrow();
        File out = new File(outDir, name + ".png");
        ImageIO.write(toRendered(best), "png", out);
        System.out.println("captured " + out.getAbsolutePath());
    }

    private static RenderedImage toRendered(Image image) {
        if (image instanceof RenderedImage rendered) {
            return rendered;
        }
        BufferedImage copy = new BufferedImage(image.getWidth(null), image.getHeight(null), BufferedImage.TYPE_INT_RGB);
        copy.getGraphics().drawImage(image, 0, 0, null);
        return copy;
    }

    private static void onEdt(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }
}
