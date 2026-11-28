package org.example.rsis.ui.navigation;

import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.components.widget.AppShellSidebar;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppThemeDefaults;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.GraphicsConfiguration;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * 앱의 유일한 {@link JFrame}. 왼쪽 사이드바와 오른쪽 {@link CardLayoutRouter} 화면 영역으로 구성한다.
 * 화면 전환은 라우터가, 삭제 확인 같은 짧은 작업은 이 창을 소유자로 한 {@code JDialog}가 맡는다.
 */
public final class MainFrame extends JFrame implements ThemeAware {

    private final AppShellSidebar sidebar;
    private final CardLayoutRouter router;
    private final Subscription authRoute;
    private final JPanel content = new JPanel(new BorderLayout());
    private JComponent banner;
    private boolean bannerWanted;
    private boolean authScreen;

    public MainFrame(AppTheme theme, CardLayoutRouter router, Runnable onCloseRequested) {
        super("음식점 정보 시스템");
        this.router = router;
        this.sidebar = new AppShellSidebar(theme, router);

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar, BorderLayout.WEST);
        content.setOpaque(false);
        content.add(router.container(), BorderLayout.CENTER);
        root.add(content, BorderLayout.CENTER);
        setContentPane(root);
        authRoute = router.onRouteChanged(route -> {
            authScreen = route instanceof ScreenRoute.Login || route instanceof ScreenRoute.SignUp;
            sidebar.setVisible(!authScreen);
            updateBanner();
        });

        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onCloseRequested.run();
            }
        });
        setMinimumSize(AppMetrics.WINDOW_MINIMUM);
        setSize(initialSize());
        setLocationRelativeTo(null);
        applyTheme(theme);
    }

    /** 기본 창은 제목 표시줄을 포함하며 화면 작업 영역에 맞춘다. */
    private Dimension initialSize() {
        GraphicsConfiguration gc = getGraphicsConfiguration();
        Rectangle bounds = gc.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        int availableWidth = bounds.width - insets.left - insets.right;
        int availableHeight = bounds.height - insets.top - insets.bottom;
        Dimension preferred = AppMetrics.WINDOW_PREFERRED;
        return new Dimension(
                Math.min(preferred.width, availableWidth),
                Math.min(preferred.height, availableHeight));
    }

    public CardLayoutRouter router() {
        return router;
    }

    /** 화면 영역 맨 위에 붙는 안내 배너(첫 실행 안내 등). 로그인·회원가입 화면에서는 숨긴다. EDT에서 호출한다. */
    public void setTopBanner(JComponent banner) {
        if (this.banner != null) {
            content.remove(this.banner);
        }
        this.banner = banner;
        if (banner != null) {
            content.add(banner, BorderLayout.NORTH);
        }
        updateBanner();
    }

    /** 배너를 보일지. 로그인·회원가입 화면에서는 이 값과 관계없이 숨긴다. EDT에서 호출한다. */
    public void setTopBannerVisible(boolean visible) {
        bannerWanted = visible;
        updateBanner();
    }

    private void updateBanner() {
        if (banner != null) {
            banner.setVisible(bannerWanted && !authScreen);
            content.revalidate();
            content.repaint();
        }
    }

    public AppShellSidebar sidebar() {
        return sidebar;
    }

    /** 테마를 바꾼다: Swing 기본값 갱신 → 기본 위젯 다시 그리기 → 커스텀 위젯에 전파. */
    @Override
    public void applyTheme(AppTheme theme) {
        AppThemeDefaults.install(theme);
        SwingUtilities.updateComponentTreeUI(this);
        getContentPane().setBackground(theme.palette().surface().canvas());
        router.applyTheme(theme);
        propagate(getContentPane(), theme);
    }

    /** 화면·사이드바 정리. EDT에서 호출한다. */
    public void disposeScreens() {
        authRoute.close();
        router.dispose();
        sidebar.dispose();
    }

    private static void propagate(Component component, AppTheme theme) {
        if (component instanceof ThemeAware aware) {
            aware.applyTheme(theme);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                propagate(child, theme);
            }
        }
    }
}
