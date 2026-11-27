package org.example.rsis.dev;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.DropdownMenu;
import org.example.rsis.ui.components.base.FilterChip;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.components.widget.RestaurantList;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.AppThemeDefaults;
import org.example.rsis.ui.theme.AppTypography;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 개발용 컴포넌트 미리보기: Figma 02·03의 상태(기본·선택·비활성·오류 등)를 한 장에 모아 Light/Dark PNG로 그린다.
 * 창을 띄우지 않으므로 헤드리스에서도 동작한다.
 *
 * <pre>.\gradlew.bat componentGallery   # build/component-gallery/{light,dark}.png</pre>
 */
public final class ComponentGallery {

    private ComponentGallery() {
    }

    public static void main(String[] args) throws Exception {
        File outDir = new File(args.length > 0 ? args[0] : "build/component-gallery");
        outDir.mkdirs();
        AppTypography type = AppTypography.from(AppFonts.load());
        AppIcons.load();
        for (ResolvedTheme mode : ResolvedTheme.values()) {
            AppTheme theme = AppTheme.of(mode, type);
            File out = new File(outDir, mode.name().toLowerCase() + ".png");
            SwingUtilities.invokeAndWait(() -> render(theme, out));
            System.out.println("wrote " + out.getAbsolutePath());
        }
        System.exit(0);
    }

    static void render(AppTheme theme, File out) {
        AppThemeDefaults.install(theme);
        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(theme.palette().surface().canvas());
        root.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));

        root.add(section("Swing/Button — Default · Disabled", theme, buttons(theme)));
        root.add(section("Swing/SearchField — Default · Filled · Disabled", theme, searchFields(theme)));
        root.add(section("Swing/FilterChip — Rest · Selected", theme, chips(theme)));
        root.add(section("Swing/ComboBox PopupMenu — Selected · Hover / ScrollBar", theme, dropdownAndScroll(theme)));
        root.add(section("Badge — Status · Certification", theme, badges(theme)));
        root.add(section("Swing/Pagination — First · Middle · Last", theme, paginations(theme)));
        root.add(section("Widget/RestaurantRow — Default · Selected", theme, list(theme)));
        root.add(section("Widget/StatePanel — Empty · Loading · Error", theme, states(theme)));

        Dimension size = new Dimension(1100, root.getPreferredSize().height);
        root.setSize(size);
        layoutTree(root);
        BufferedImage image = new BufferedImage(size.width, size.height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        root.printAll(g);
        g.dispose();
        try {
            ImageIO.write(image, "png", out);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static JComponent buttons(AppTheme theme) {
        JPanel row = flow();
        for (RsisButton.Tone tone : RsisButton.Tone.values()) {
            row.add(new RsisButton(tone.name().charAt(0) + tone.name().substring(1).toLowerCase(), tone, theme));
        }
        RsisButton disabled = new RsisButton("Disabled", RsisButton.Tone.PRIMARY, theme);
        disabled.setEnabled(false);
        row.add(disabled);
        return row;
    }

    private static JComponent searchFields(AppTheme theme) {
        JPanel row = flow();
        row.add(new SearchField("음식점 이름, 주소 검색", theme));
        SearchField filled = new SearchField("음식점 이름, 주소 검색", theme);
        filled.field().setText("해운대 국밥");
        row.add(filled);
        SearchField disabled = new SearchField("음식점 이름, 주소 검색", theme);
        disabled.setEnabled(false);
        row.add(disabled);
        return row;
    }

    private static JComponent chips(AppTheme theme) {
        JPanel row = flow();
        List<FilterChip.Option<BusanDistrict>> districts = java.util.Arrays.stream(BusanDistrict.values())
                .map(d -> new FilterChip.Option<>(d.label(), d)).toList();
        row.add(new FilterChip<>("전체 지역", districts, theme));
        FilterChip<BusanDistrict> selected = new FilterChip<>("전체 지역", districts, theme);
        selected.setSelected(Optional.of(BusanDistrict.HAEUNDAE));
        row.add(selected);
        FilterChip<BusanDistrict> disabled = new FilterChip<>("부산광역시", List.of(), theme);
        disabled.setEnabled(false);
        row.add(disabled);
        return row;
    }

    private static JComponent dropdownAndScroll(AppTheme theme) {
        JPanel row = flow();
        DropdownMenu menu = new DropdownMenu(theme, true);
        menu.addOption("한식", true, () -> { });
        menu.addOption("중식", false, () -> { }).setArmed(true);
        menu.addOption("일식", false, () -> { });
        menu.addOption("아주 긴 업종 이름이 들어가는 경우", false, () -> { });
        Dimension menuSize = new Dimension(260, menu.getPreferredSize().height);
        menu.setSize(menuSize);
        layoutTree(menu);
        // 팝업은 화면에 띄우지 않으면 그려지지 않으므로, 같은 크기의 자리에 직접 그린다.
        JComponent holder = new JComponent() {
            @Override
            protected void paintComponent(java.awt.Graphics g) {
                menu.printAll(g);
            }
        };
        holder.setPreferredSize(menuSize);
        row.add(holder);

        JPanel lines = new JPanel();
        lines.setLayout(new BoxLayout(lines, BoxLayout.Y_AXIS));
        lines.setBackground(theme.palette().surface().panel());
        for (int i = 1; i <= 30; i++) {
            lines.add(new JLabel("스크롤 내용 " + i + "줄"));
        }
        JScrollPane scroll = new JScrollPane(lines);
        scroll.setBorder(BorderFactory.createLineBorder(theme.palette().border().subtle()));
        scroll.setPreferredSize(new Dimension(260, 150));
        scroll.getViewport().setViewPosition(new java.awt.Point(0, 120));
        row.add(scroll);
        return row;
    }

    private static JComponent badges(AppTheme theme) {
        JPanel row = flow();
        for (Badge.Tone tone : Badge.Tone.values()) {
            row.add(new Badge(tone.name(), tone, theme));
        }
        for (Certification c : Certification.values()) {
            row.add(Badge.forCertification(c, theme));
        }
        return row;
    }

    private static JComponent paginations(AppTheme theme) {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        int[][] cases = {{1, 22, 128}, {3, 22, 128}, {22, 22, 128}};
        for (int[] c : cases) {
            Pagination p = new Pagination(theme);
            p.setPage(c[0], c[1], c[2]);
            p.setAlignmentX(Component.LEFT_ALIGNMENT);
            col.add(p);
            col.add(Box.createVerticalStrut(8));
        }
        return col;
    }

    private static JComponent list(AppTheme theme) {
        RestaurantList list = new RestaurantList(theme);
        list.setItems(List.of(
                new StoreSummary(1, "만드리곤드레밥", Optional.of(BusanDistrict.GANGSEO), FoodType.KOREAN,
                        "강서구 공항앞길 85번길 13", Set.of(Certification.BUSAN_FOOD), Optional.empty(), Optional.empty()),
                new StoreSummary(2, "아주 긴 이름을 가진 음식점 해운대 바다 전망 본점 2층 테라스", Optional.of(BusanDistrict.HAEUNDAE),
                        FoodType.JAPANESE, "해운대구 해운대해변로 45 아주 긴 주소가 이어지는 경우", Set.of(), Optional.empty(), Optional.empty()),
                new StoreSummary(3, "온기 베이커리", Optional.of(BusanDistrict.HAEUNDAE), FoodType.DESSERT,
                        "해운대구 우동1로 28", Set.of(), Optional.empty(), Optional.empty())));
        list.setSelectedIndex(0);
        CardPanel card = new CardPanel(new BorderLayout(), theme);
        card.add(list, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(490, 3 * (AppMetrics.STORE_ROW + AppMetrics.SPACE_XS) + 2 * CardPanel.PADDING));
        JPanel wrap = flow();
        wrap.add(card);
        return wrap;
    }

    private static JComponent states(AppTheme theme) {
        JPanel row = flow();
        StatePanel empty = new StatePanel(theme);
        empty.show(StatePanel.Kind.EMPTY, "검색 결과가 없습니다", "검색어를 바꾸거나 필터를 초기화해 주세요.", "필터 초기화", () -> { });
        StatePanel loading = new StatePanel(theme);
        loading.show(StatePanel.Kind.LOADING, "불러오는 중", "로컬 DB에서 음식점을 찾고 있습니다.", null, null);
        StatePanel error = new StatePanel(theme);
        error.show(StatePanel.Kind.ERROR, "검색하지 못했습니다", "DB를 읽는 중 오류가 발생했습니다. 다시 시도해 주세요.", "다시 시도", () -> { });
        for (StatePanel p : List.of(empty, loading, error)) {
            p.setPreferredWidth(320);
            row.add(p);
        }
        return row;
    }

    private static JComponent section(String title, AppTheme theme, JComponent content) {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 20, 0));
        JLabel label = new JLabel(title);
        label.setFont(theme.type().label().font());
        label.setForeground(theme.palette().text().secondary());
        panel.add(label, BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private static JPanel flow() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        row.setOpaque(false);
        return row;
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
