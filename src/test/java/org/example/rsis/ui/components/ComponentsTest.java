package org.example.rsis.ui.components;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.DropdownMenu;
import org.example.rsis.ui.components.base.FilterChip;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.RsisComboBox;
import org.example.rsis.ui.components.widget.RestaurantList;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppThemeDefaults;
import org.example.rsis.ui.theme.RsisScrollBarUI;
import org.example.rsis.ui.theme.AppTypography;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.swing.JButton;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComponentsTest {

    private static AppTheme theme;

    @BeforeAll
    static void loadTheme() {
        theme = AppTheme.of(ResolvedTheme.LIGHT, AppTypography.from(AppFonts.load()));
        AppIcons.load();
    }

    @Test
    void everyIconRendersVisiblePixelsInRequestedColor() {
        for (AppIcons.Glyph glyph : AppIcons.Glyph.values()) {
            BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            AppIcons.icon(glyph, 24, Color.RED).paintIcon(null, g, 0, 0);
            g.dispose();
            int painted = 0;
            for (int y = 0; y < 24; y++) {
                for (int x = 0; x < 24; x++) {
                    int argb = image.getRGB(x, y);
                    if ((argb >>> 24) > 128 && ((argb >> 16) & 0xff) > 200 && (argb & 0xff) < 60) {
                        painted++;
                    }
                }
            }
            assertTrue(painted > 10, glyph + " 아이콘이 지정 색으로 그려져야 한다");
        }
    }

    @Test
    void buttonLabelFitsItsPreferredWidth() throws Exception {
        onEdt(() -> {
            RsisButton button = new RsisButton("필터 초기화", RsisButton.Tone.SECONDARY, theme);
            FontMetrics fm = button.getFontMetrics(button.getFont());
            int available = button.getPreferredSize().width - 2 * 3 - 2 * 16;
            assertTrue(fm.stringWidth("필터 초기화") <= available);
        });
    }

    @Test
    void filterChipNotifiesOnlyOnUserChoice() throws Exception {
        onEdt(() -> {
            FilterChip<BusanDistrict> chip = new FilterChip<>("전체 지역",
                    List.of(new FilterChip.Option<>("해운대구", BusanDistrict.HAEUNDAE),
                            new FilterChip.Option<>("수영구", BusanDistrict.SUYEONG)), theme);
            List<Optional<BusanDistrict>> events = new ArrayList<>();
            chip.onChange(events::add);

            chip.setSelected(Optional.of(BusanDistrict.SUYEONG)); // 상태 반영: 알리지 않음
            assertEquals("수영구", chip.getText());
            chip.choose(Optional.of(BusanDistrict.HAEUNDAE));    // 사용자 선택: 알림
            chip.choose(Optional.of(BusanDistrict.HAEUNDAE));    // 같은 값: 알리지 않음
            chip.choose(Optional.empty());

            assertEquals(List.of(Optional.of(BusanDistrict.HAEUNDAE), Optional.empty()), events);
            assertEquals("전체 지역", chip.getText());
            assertEquals("전체 지역 필터: 전체 지역", chip.getAccessibleContext().getAccessibleName());
        });
    }

    @Test
    void comboBoxKeepsItsPopupAndSelectionAcrossThemeChanges() throws Exception {
        onEdt(() -> {
            var combo = new RsisComboBox<>(new String[] {"구·군을 선택하세요", "중구"}, theme);
            combo.setSelectedIndex(1);
            var popupType = combo.getUI().getAccessibleChild(combo, 0).getClass();
            var dark = AppTheme.of(ResolvedTheme.DARK, theme.type());
            try {
                AppThemeDefaults.install(dark);
                SwingUtilities.updateComponentTreeUI(combo);
                combo.applyTheme(dark);

                assertEquals(popupType, combo.getUI().getAccessibleChild(combo, 0).getClass());
                assertEquals("중구", combo.getSelectedItem());
                assertFalse(Arrays.stream(combo.getComponents()).filter(JButton.class::isInstance)
                        .anyMatch(Component::isFocusable));
                combo.setSize(combo.getPreferredSize());
                var image = new BufferedImage(combo.getWidth(), combo.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = image.createGraphics();
                try {
                    combo.paint(graphics);
                } finally {
                    graphics.dispose();
                }
                assertEquals(dark.palette().surface().panel().getRGB(),
                        image.getRGB(combo.getWidth() / 2, AppMetrics.SPACE_SM));
            } finally {
                AppThemeDefaults.install(theme);
            }
        });
    }

    @Test
    void certificationBadgesUseFigmaTones() {
        assertEquals(Badge.Tone.SUCCESS, Badge.forCertification(Certification.EXEMPLARY, theme).tone());
        assertEquals(Badge.Tone.INFO, Badge.forCertification(Certification.GOOD_PRICE, theme).tone());
        assertEquals(Badge.Tone.WARNING, Badge.forCertification(Certification.KIDS_CARD, theme).tone());
        assertEquals(Badge.Tone.ACCENT, Badge.forCertification(Certification.BUSAN_FOOD, theme).tone());
        assertEquals("부산맛집정보", Badge.forCertification(Certification.BUSAN_FOOD, theme).getText());
    }

    @Test
    void restaurantListSelectsByIdAndOpensOnEnter() throws Exception {
        onEdt(() -> {
            RestaurantList list = new RestaurantList(theme);
            StoreSummary a = summary(1, "가");
            StoreSummary b = summary(2, "나");
            list.setItems(List.of(a, b));
            List<StoreSummary> opened = new ArrayList<>();
            list.onOpen(opened::add);

            list.selectStore(2L);
            assertEquals(b, list.getSelectedValue());
            list.getActionMap().get("open").actionPerformed(null);
            assertEquals(List.of(b), opened);

            list.selectStore(99L);
            assertEquals(-1, list.getSelectedIndex(), "목록에 없는 ID면 선택을 지운다");
        });
    }

    @Test
    void reapplyingTheSelectedRestaurantKeepsTheScrollPosition() throws Exception {
        onEdt(() -> {
            RestaurantList list = new RestaurantList(theme);
            list.setItems(List.of(summary(1, "가"), summary(2, "나"), summary(3, "다")));
            JViewport viewport = new JViewport();
            viewport.setView(list);
            viewport.setSize(400, list.getFixedCellHeight());
            viewport.doLayout();

            list.selectStore(1L);
            Point savedPosition = new Point(0, list.getFixedCellHeight());
            viewport.setViewPosition(savedPosition);
            list.selectStore(1L);

            assertEquals(1L, list.getSelectedValue().id());
            assertEquals(savedPosition, viewport.getViewPosition());
        });
    }

    @Test
    void statePanelReplacesActionWithoutAccumulatingComponents() throws Exception {
        onEdt(() -> {
            var panel = new org.example.rsis.ui.components.widget.StatePanel(theme);
            panel.show(org.example.rsis.ui.components.widget.StatePanel.Kind.ERROR, "오류", "설명", "다시 시도", () -> { });
            int count = panel.getComponentCount();
            for (int i = 0; i < 5; i++) {
                panel.show(org.example.rsis.ui.components.widget.StatePanel.Kind.ERROR, "오류", "설명", "다시 시도", () -> { });
            }
            assertEquals(count, panel.getComponentCount(), "상태를 바꿔도 컴포넌트가 쌓이지 않는다");
            panel.show(org.example.rsis.ui.components.widget.StatePanel.Kind.LOADING, "불러오는 중", "잠시만요", null, null);
            assertEquals(count - 2, panel.getComponentCount());
        });
    }

    @Test
    void dropdownMenuRunsChosenOptionAndMarksSelection() throws Exception {
        onEdt(() -> {
            List<String> chosen = new ArrayList<>();
            DropdownMenu menu = new DropdownMenu(theme, false);
            menu.addOption("한식", true, () -> chosen.add("한식"));
            var other = menu.addOption("중식", false, () -> chosen.add("중식"));
            other.doClick();
            assertEquals(List.of("중식"), chosen);
            assertEquals("선택됨", ((javax.swing.JMenuItem) menu.getComponent(0)).getAccessibleContext().getAccessibleDescription());
            assertEquals(AppMetrics.CONTROL_SMALL + AppMetrics.DROPDOWN_OPTION_GAP, other.getPreferredSize().height);
        });
    }

    @Test
    void themedScrollBarHasNoArrowButtons() throws Exception {
        onEdt(() -> {
            AppThemeDefaults.install(theme);
            var bar = new javax.swing.JScrollBar(javax.swing.JScrollBar.VERTICAL);
            assertTrue(bar.getUI() instanceof RsisScrollBarUI);
            assertEquals(AppMetrics.SCROLLBAR, bar.getPreferredSize().width);
        });
    }

    private static StoreSummary summary(long id, String name) {
        return new StoreSummary(id, name, Optional.of(BusanDistrict.JUNG), FoodType.KOREAN, "중구 광복로 1",
                Set.of(), Optional.empty(), Optional.empty());
    }

    private static void onEdt(Runnable body) throws Exception {
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Throwable t) {
                error[0] = t;
            }
        });
        if (error[0] instanceof Error e) throw e;
        if (error[0] instanceof Exception e) throw e;
    }
}
