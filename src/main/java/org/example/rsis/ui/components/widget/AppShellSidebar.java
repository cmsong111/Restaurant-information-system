package org.example.rsis.ui.components.widget;

import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.navigation.NavSection;
import org.example.rsis.ui.navigation.NavigationRouter;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Figma {@code Widget/AppShellSidebar}: 너비 224, {@code surface/inverse} 배경, 상하 24·좌우 16 여백.
 * 위쪽은 앱 표시·"작업 메뉴"·메뉴 목록(간격 6), 아래쪽은 구분선·사용자 요약·데이터 상태.
 *
 * <p>현재 라우트를 구독해 선택 항목을 표시하고, 항목을 누르면 {@link NavigationRouter#navigateRoot}로 이동한다.
 */
public final class AppShellSidebar extends JPanel implements ThemeAware {

    private final Map<NavSection, SidebarItem> items = new EnumMap<>(NavSection.class);
    private final Map<NavSection, Component> itemGaps = new EnumMap<>(NavSection.class);
    private final JLabel brandTitle = new JLabel("RSIS");
    private final JLabel brandCaption = new JLabel("음식점 정보 시스템");
    private final JLabel menuCaption = new JLabel("작업 메뉴");
    private final SidebarItem footerPrimary;
    private final JLabel footerSecondary = new JLabel();
    private final AppMark appMark = new AppMark();
    private final FooterLine footerLine = new FooterLine();
    private final Subscription routeSubscription;
    private boolean signedIn;
    private AppTheme theme;

    public AppShellSidebar(AppTheme theme, NavigationRouter router) {
        super(new BorderLayout());
        this.theme = theme;
        footerPrimary = new SidebarItem("게스트 · 로그인", theme, () ->
                router.navigate(signedIn ? new ScreenRoute.Account() : new ScreenRoute.Login()));
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_LG, AppMetrics.SPACE_XL, AppMetrics.SPACE_LG));
        getAccessibleContext().setAccessibleName("주 메뉴");

        JPanel top = column();
        top.add(brandRow());
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        top.add(left(menuCaption));
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        for (NavSection section : NavSection.values()) {
            SidebarItem item = new SidebarItem(section.label(), theme, () -> router.navigateRoot(section.root()));
            items.put(section, item);
            top.add(item);
            var gap = Box.createVerticalStrut(AppMetrics.NAV_GAP);
            itemGaps.put(section, gap);
            top.add(gap);
        }

        JPanel footer = column();
        footer.add(footerLine);
        footer.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        footer.add(left(footerPrimary));
        footer.add(left(footerSecondary));

        add(top, BorderLayout.NORTH);
        add(footer, BorderLayout.SOUTH);
        showSession(Optional.empty());
        applyTheme(theme);

        routeSubscription = router.onRouteChanged(route -> {
            var active = NavSection.of(route);
            items.forEach((section, item) -> item.setSelectedItem(active.filter(section::equals).isPresent()));
        });
    }

    public void showSession(Optional<UserSession> session) {
        signedIn = session.isPresent();
        items.forEach((section, item) -> {
            boolean visible = section.visibleTo(session);
            item.setVisible(visible);
            itemGaps.get(section).setVisible(visible);
        });
        String primary = session.map(UserSession::displayName).orElse("게스트 · 로그인");
        footerPrimary.setText(primary);
        footerPrimary.setToolTipText(primary);
        footerPrimary.getAccessibleContext().setAccessibleName(signedIn ? primary + " · 내 계정" : "로그인");
        footerSecondary.setText(session.map(user -> user.role().label()).orElse("로컬 H2 · 오프라인 둘러보기"));
        revalidate();
        repaint();
    }

    SidebarItem item(NavSection section) {
        return items.get(section);
    }

    /** 앱 종료 시 라우터 구독을 해제한다. */
    public void dispose() {
        routeSubscription.close();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        var t = theme.type();
        setBackground(p.surface().inverse());
        brandTitle.setFont(t.heading().font());
        brandTitle.setForeground(p.text().inverse());
        brandCaption.setFont(t.caption().font());
        brandCaption.setForeground(p.text().onInverseMuted());
        menuCaption.setFont(t.caption().font());
        menuCaption.setForeground(p.text().onInverseMuted());
        footerPrimary.applyTheme(theme);
        footerSecondary.setFont(t.caption().font());
        footerSecondary.setForeground(p.text().onInverseMuted());
        items.values().forEach(item -> item.applyTheme(theme));
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        // Figma 29: 창 폭이 1280 미만이면 사이드바를 184로 줄인다.
        boolean compact = getParent() != null && getParent().getWidth() > 0
                && getParent().getWidth() < AppMetrics.COMPACT_BREAKPOINT;
        return new Dimension(compact ? AppMetrics.SIDEBAR_COMPACT_WIDTH : AppMetrics.SIDEBAR_WIDTH, size.height);
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(theme.palette().surface().inverse());
        g.fillRect(0, 0, getWidth(), getHeight());
        // Figma 14 · 탐색(Dark): 사이드바 오른쪽 1px border/subtle. 다크 모드에서 본문과의 경계를 만든다.
        g.setColor(theme.palette().border().subtle());
        g.fillRect(getWidth() - 1, 0, 1, getHeight());
    }

    private JComponent brandRow() {
        JPanel titles = column();
        titles.add(left(brandTitle));
        titles.add(left(brandCaption));

        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(appMark);
        row.add(Box.createHorizontalStrut(AppMetrics.BRAND_GAP));
        row.add(titles);
        row.add(Box.createHorizontalGlue());
        return row;
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return panel;
    }

    private static JComponent left(JComponent component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        return component;
    }

    /** Figma {@code AppMark}: 36px {@code surface/panel} 사각형(모서리 md)에 accent색 "R". */
    private final class AppMark extends JComponent {
        AppMark() {
            Dimension size = new Dimension(AppMetrics.APP_MARK, AppMetrics.APP_MARK);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
            // 장식 요소다. 접근 가능한 이름은 옆의 "RSIS" 레이블이 제공한다.
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                int arc = AppMetrics.RADIUS_MD * 2;
                g2.setColor(p.surface().panel());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                g2.setFont(theme.type().heading().font());
                g2.setColor(p.text().accent());
                var fm = g2.getFontMetrics();
                String mark = "R";
                int x = (getWidth() - fm.stringWidth(mark)) / 2;
                int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.drawString(mark, x, y);
            } finally {
                g2.dispose();
            }
        }
    }

    /** Figma 사이드바 하단 구분선: 1px {@code text/on-inverse-muted} 25%. */
    private final class FooterLine extends JComponent {
        FooterLine() {
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(1, 1));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Painting.withAlpha(theme.palette().text().onInverseMuted(), 0x40));
            g.fillRect(0, 0, getWidth(), 1);
        }
    }
}
