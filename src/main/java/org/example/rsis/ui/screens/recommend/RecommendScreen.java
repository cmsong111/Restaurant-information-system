package org.example.rsis.ui.screens.recommend;

import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.RecommendationCriteria;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisCheckBox;
import org.example.rsis.ui.components.base.ToggleChip;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.components.widget.RecommendationCard;
import org.example.rsis.ui.components.widget.RefreshBanner;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/** Figma 05의 오프라인 추천·즐겨찾기 화면. */
public final class RecommendScreen implements ScreenLifecycle, ThemeAware {
    private final StateStore<RecommendState> store;
    private final RecommendController controller;
    private final KakaoMapPanel map;
    private final ScrollableColumn root = new ScrollableColumn();
    private final JScrollPane scroll = new JScrollPane(root);
    private final JLabel title = new JLabel("오늘의 추천 · 즐겨찾기");
    private final WrappedLabel subtitle = new WrappedLabel().followWidth();
    private final JLabel filterTitle = new JLabel("추천 조건 필터");
    private final JLabel favoriteTitle = new JLabel("즐겨찾기한 음식점");
    private final WrappedLabel favoriteHint = new WrappedLabel().followWidth();
    private final JLabel infoTitle = new JLabel("로컬 H2 기반 즉시 추천");
    private final WrappedLabel infoHint = new WrappedLabel().followWidth();
    private final Map<RecommendationCriteria.Category, ToggleChip> categories = new EnumMap<>(RecommendationCriteria.Category.class);
    private final Map<Certification, RsisCheckBox> certifications = new EnumMap<>(Certification.class);
    private final CardPanel filters;
    private final CardPanel favorites;
    private final CardPanel mapCard;
    private final JPanel mapSlot = new JPanel(new BorderLayout());
    private final JPanel info = new InfoBanner();
    private final RecommendationCard recommendation;
    private final RefreshBanner refreshing;
    private final StatePanel resultState;
    private Subscription subscription = Subscription.NONE;
    private AppTheme theme;

    public RecommendScreen(AppTheme theme, StateStore<RecommendState> store, RecommendController controller,
                           KakaoMapPanel map, Consumer<ScreenRoute> navigate) {
        this.store = store;
        this.controller = controller;
        this.map = map;
        subtitle.setText("업종과 공공 인증 조건을 골라 오늘의 음식점을 추천받을 수 있습니다.");
        favoriteHint.setText("계정 기능이 연결되면 저장한 음식점을 여기에서 볼 수 있습니다.");
        infoHint.setText("인터넷 연결 없이도 로컬에 저장된 부산 음식점에서 추천합니다.");

        filters = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_SM), theme);
        filters.add(filterTitle, BorderLayout.NORTH);
        filters.add(filterControls(theme), BorderLayout.CENTER);
        favorites = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        JPanel favoriteContent = new JPanel(new BorderLayout());
        favoriteContent.setOpaque(false);
        favoriteContent.add(favoriteHint, BorderLayout.NORTH);
        favorites.add(favoriteTitle, BorderLayout.NORTH);
        favorites.add(favoriteContent, BorderLayout.CENTER);
        mapCard = new CardPanel(new BorderLayout(), theme);
        mapSlot.setOpaque(false);
        mapCard.add(mapSlot, BorderLayout.CENTER);

        recommendation = new RecommendationCard(theme,
                storeId -> navigate.accept(new ScreenRoute.StoreDetail(storeId, true)), controller::reroll);
        refreshing = new RefreshBanner(theme);
        resultState = new StatePanel(theme);
        resultState.setPreferredWidth(AppMetrics.DIALOG_WIDTH - 2 * AppMetrics.SPACE_2XL);
        info.setLayout(new BorderLayout(0, AppMetrics.SPACE_XS));
        info.setOpaque(false);
        info.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD,
                AppMetrics.SPACE_LG + AppMetrics.INFO_DOT + AppMetrics.SPACE_MD,
                AppMetrics.SPACE_MD, AppMetrics.SPACE_LG));
        info.add(infoTitle, BorderLayout.NORTH);
        info.add(infoHint, BorderLayout.CENTER);

        JPanel left = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        left.setOpaque(false);
        JPanel blocks = column();
        addItem(blocks, refreshing);
        addItem(blocks, recommendation);
        addItem(blocks, resultState);
        blocks.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        addItem(blocks, info);
        blocks.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        addItem(blocks, mapCard);
        left.add(blocks, BorderLayout.NORTH);
        JPanel columns = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_XL, 0));
        columns.setOpaque(false);
        columns.add(left);
        columns.add(favorites);

        root.setLayout(new BorderLayout(0, AppMetrics.SPACE_XL));
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        JPanel top = column();
        addItem(top, title);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        addItem(top, subtitle);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_XL));
        addItem(top, filters);
        root.add(top, BorderLayout.NORTH);
        root.add(columns, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        applyTheme(theme);
    }

    private JComponent filterControls(AppTheme theme) {
        var categoryGroup = new ButtonGroup();
        JPanel categoryRow = row();
        for (var category : RecommendationCriteria.Category.values()) {
            var chip = new ToggleChip(category.label(), theme, ToggleChip.Style.CATEGORY);
            categories.put(category, chip);
            categoryGroup.add(chip);
            chip.addActionListener(event -> controller.selectCategory(category));
            categoryRow.add(chip);
        }
        JPanel certificationRow = row();
        for (Certification certification : Certification.values()) {
            String label = certification == Certification.BUSAN_FOOD ? "부산맛집정보 포함" : certification.label();
            var check = new RsisCheckBox(label, theme);
            certifications.put(certification, check);
            check.addActionListener(event -> controller.toggleCertification(certification));
            certificationRow.add(check);
            certificationRow.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
        }
        JPanel controls = column();
        addItem(controls, categoryRow);
        controls.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        addItem(controls, certificationRow);
        return controls;
    }

    @Override public JComponent component() { return scroll; }

    @Override
    public void onEnter(ScreenRoute route) {
        controller.enter();
        subscription = store.subscribe(state -> state, this::render);
    }

    @Override
    public void onLeave() {
        subscription.close();
        subscription = Subscription.NONE;
        refreshing.stop();
        clearMap();
        controller.leave();
    }

    private void render(RecommendState state) {
        var criteria = state.query().criteria();
        categories.get(criteria.category()).setSelected(true);
        certifications.forEach((cert, check) -> check.setSelected(criteria.certifications().contains(cert)));
        boolean hasResult = state.recommendation().isPresent();
        recommendation.setVisible(hasResult);
        refreshing.setMessage(state.phase() == RecommendState.Phase.LOADING && hasResult ? "새 추천을 불러오는 중" : null);
        resultState.setVisible(!hasResult || state.phase() == RecommendState.Phase.ERROR);
        if (resultState.isVisible()) {
            switch (state.phase()) {
                case EMPTY -> resultState.show(StatePanel.Kind.EMPTY, "추천할 음식점이 없습니다",
                        "추천 조건을 바꾸거나 로컬 음식점 데이터가 있는지 확인해 주세요.",
                        criteria.equals(RecommendationCriteria.ALL) ? null : "필터 초기화", controller::clearFilters);
                case ERROR -> resultState.show(StatePanel.Kind.ERROR, "추천을 불러오지 못했습니다",
                        "로컬 데이터 조회를 다시 시도해 주세요.", "다시 시도", controller::retry);
                default -> resultState.show(StatePanel.Kind.LOADING, "추천을 불러오는 중",
                        "로컬 음식점에서 오늘의 추천을 찾고 있습니다.", null, null);
            }
        }
        mapCard.setVisible(hasResult);
        if (hasResult) {
            var result = state.recommendation().orElseThrow();
            recommendation.showRecommendation(result, state.phase() == RecommendState.Phase.READY);
            var place = result.store();
            if (map.getParent() != mapSlot) {
                mapSlot.add(map, BorderLayout.CENTER);
            }
            map.showLocation(new KakaoMapPanel.Location(place.name(), place.roadAddress() == null ? "" : place.roadAddress(),
                    place.coordinates()));
        } else {
            clearMap();
        }
        root.revalidate();
        root.repaint();
    }

    private void clearMap() {
        if (map.getParent() == mapSlot) {
            map.clear();
            mapSlot.remove(map);
        }
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        root.setBackground(p.surface().canvas());
        scroll.getViewport().setBackground(p.surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(p.text().primary());
        filterTitle.setFont(theme.type().label().font());
        filterTitle.setForeground(p.text().primary());
        favoriteTitle.setFont(theme.type().heading().font());
        favoriteTitle.setForeground(p.text().primary());
        infoTitle.setFont(theme.type().label().font());
        infoTitle.setForeground(p.status().infoText());
        for (WrappedLabel label : new WrappedLabel[]{subtitle, favoriteHint}) {
            label.setFont(theme.type().body().font());
            label.setLineHeight(theme.type().body().lineHeight());
            label.setForeground(p.text().secondary());
        }
        infoHint.setFont(theme.type().caption().font());
        infoHint.setLineHeight(theme.type().caption().lineHeight());
        infoHint.setForeground(p.text().secondary());
        categories.values().forEach(chip -> chip.applyTheme(theme));
        certifications.values().forEach(check -> check.applyTheme(theme));
        filters.applyTheme(theme);
        favorites.applyTheme(theme);
        mapCard.applyTheme(theme);
        map.applyTheme(theme);
        recommendation.applyTheme(theme);
        refreshing.applyTheme(theme);
        resultState.applyTheme(theme);
        info.repaint();
    }

    private static JPanel row() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.X_AXIS));
        return panel;
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static void addItem(JPanel parent, JComponent child) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        parent.add(child);
    }

    private final class InfoBanner extends JPanel {
        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Painting.smooth(graphics);
            try {
                var p = theme.palette();
                Painting.control(g, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                        p.status().infoBg(), p.status().infoText(), 1f, null);
                int dot = AppMetrics.INFO_DOT;
                g.setColor(p.status().infoText());
                g.fillOval(AppMetrics.SPACE_LG, (getHeight() - dot) / 2, dot, dot);
            } finally {
                g.dispose();
            }
        }
    }

    private static final class ScrollableColumn extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle rect, int orientation, int direction) { return AppMetrics.SPACE_LG; }
        @Override public int getScrollableBlockIncrement(Rectangle rect, int orientation, int direction) {
            return Math.max(AppMetrics.SPACE_LG, rect.height - AppMetrics.SPACE_LG);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
        }
    }
}
