package org.example.rsis.ui.components.widget;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.ui.navigation.CardLayoutRouter;
import org.example.rsis.ui.navigation.NavSection;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppTypography;
import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppShellSidebarTest {

    @Test
    void highlightsSectionOfCurrentRouteAndNavigatesOnClick() throws Exception {
        AppTheme theme = AppTheme.of(ResolvedTheme.LIGHT, AppTypography.from(AppFonts.load()));
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                CardLayoutRouter.Builder builder = CardLayoutRouter.builder();
                for (NavSection section : NavSection.values()) {
                    builder.screen(section.root().getClass(), AppShellSidebarTest::blank);
                }
                CardLayoutRouter router = builder.screen(ScreenRoute.StoreDetail.class, AppShellSidebarTest::blank).build();
                AppShellSidebar sidebar = new AppShellSidebar(theme, router);

                router.navigateRoot(new ScreenRoute.Explore());
                router.navigate(new ScreenRoute.StoreDetail(5, false));
                assertTrue(sidebar.item(NavSection.EXPLORE).isSelectedItem(), "상세 화면에서도 탐색 메뉴가 선택되어야 한다");

                sidebar.item(NavSection.DATA_SYNC).doClick(0);
                assertEquals(new ScreenRoute.DataSync(false), router.currentRoute().orElseThrow());
                assertTrue(sidebar.item(NavSection.DATA_SYNC).isSelectedItem());
                assertFalse(sidebar.item(NavSection.EXPLORE).isSelectedItem());
                assertFalse(router.back(), "사이드바 이동은 뒤로 가기 기록을 비운다");
                assertEquals("데이터 동기화", sidebar.item(NavSection.DATA_SYNC).getAccessibleContext().getAccessibleName());
            } catch (Throwable t) {
                error[0] = t;
            }
        });
        if (error[0] instanceof Error e) throw e;
        if (error[0] instanceof Exception e) throw e;
    }

    private static ScreenLifecycle blank() {
        JPanel panel = new JPanel();
        return new ScreenLifecycle() {
            @Override public JComponent component() { return panel; }
            @Override public void onEnter(ScreenRoute route) { }
            @Override public void onLeave() { }
        };
    }
}
