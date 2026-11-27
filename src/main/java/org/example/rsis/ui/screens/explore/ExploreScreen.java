package org.example.rsis.ui.screens.explore;

import org.example.rsis.application.port.media.ImageService;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.StoreSearchCriteria;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.FilterChip;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisCheckBox;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.components.base.ToggleChip;
import org.example.rsis.ui.components.widget.RefreshBanner;
import org.example.rsis.ui.components.widget.RestaurantList;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.components.widget.SkeletonList;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicSplitPaneDivider;
import javax.swing.plaf.basic.BasicSplitPaneUI;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Figma 01 음식점 탐색 · 03 검색 결과 없음 · 14 Dark · 18 빈 카탈로그 · 23 인증 필터·갱신 중 · 29 최소 창 · 30 스켈레톤·오류.
 *
 * <pre>
 * 제목 · 설명
 * [필터 카드] 검색창 | 부산광역시(고정) 구·군 업종 | 필터 초기화
 *            인증 필터 ✓모범 ✓부산맛집 착한가격 아동급식            □ 영업 중만
 * [갱신 중 막대]
 * [목록 카드 | 선택 음식점 카드]  ← JSplitPane(목록 최소 360, 상세 최소 420)
 * </pre>
 */
public final class ExploreScreen implements ScreenLifecycle, ThemeAware {

    /** Figma 23: 검색어 입력은 180ms 디바운스, 필터·페이지는 즉시. */
    static final int DEBOUNCE_MS = 180;
    /** Figma 29: 목록 카드 최소 폭. */
    static final int LIST_MIN_WIDTH = 360;

    private final StateStore<ExploreState> store;
    private final ExploreController controller;
    private final Consumer<ScreenRoute> navigate;
    private final Consumer<StoreSummary> openKakao;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private final Timer debounce;
    private boolean syncingFromState;
    private boolean resumeQueryInput;
    private AppTheme theme;

    private final ScrollableRoot root = new ScrollableRoot();
    private final JScrollPane screenScroll;
    private final JComponent header;
    private final JLabel title = new JLabel("음식점 탐색");
    private final JLabel subtitle = new JLabel("공공데이터에서 수집한 음식점을 지역과 업종으로 찾아보세요.");
    private final SearchField search;
    private final FilterChip<String> region;
    private final FilterChip<BusanDistrict> district;
    private final FilterChip<FoodType> category;
    private final RsisButton reset;
    private final JLabel certLabel = new JLabel("인증 필터");
    /** Figma 23 순서: 모범음식점 · 부산맛집정보 · 착한가격업소 · 아동급식카드. */
    private final Map<Certification, ToggleChip> certChips = new LinkedHashMap<>();
    private final RsisCheckBox openOnly;
    private final RefreshBanner refreshBanner;
    private final Box.Filler refreshGap = new Box.Filler(new Dimension(), new Dimension(), new Dimension());
    private final CardPanel filters;

    private final CardPanel listCard;
    private final JLabel listTitle = new JLabel("검색 결과");
    private final JLabel count = new JLabel();
    private final FilterChip<StoreSearchCriteria.Sort> sort;
    private final CardLayout listCards = new CardLayout();
    private final JPanel listContent = new JPanel(listCards);
    private final RestaurantList list;
    private final JScrollPane listScroll;
    private final SkeletonList skeleton;
    private final StatePanel statePanel;
    private final Pagination pagination;
    private final SelectedStorePanel selectedPanel;
    private final JSplitPane split;

    public ExploreScreen(AppTheme theme, StateStore<ExploreState> store, ExploreController controller,
                         Consumer<ScreenRoute> navigate, Consumer<StoreSummary> openKakao, KakaoMapPanel mapPanel,
                         ImageService images) {
        this.theme = theme;
        this.store = store;
        this.controller = controller;
        this.navigate = navigate;
        this.openKakao = openKakao;

        search = new SearchField("음식점 이름, 주소 검색", theme);
        region = new FilterChip<>("부산광역시", List.of(), theme);
        region.lockTo("부산광역시");
        district = new FilterChip<>("전체 구·군", Arrays.stream(BusanDistrict.values())
                .map(d -> new FilterChip.Option<>(d.label(), d)).toList(), theme);
        category = new FilterChip<>("전체 업종", Arrays.stream(FoodType.values())
                .map(f -> new FilterChip.Option<>(f.label(), f)).toList(), theme);
        reset = new RsisButton("필터 초기화", RsisButton.Tone.SECONDARY, theme);
        for (Certification c : List.of(Certification.EXEMPLARY, Certification.BUSAN_FOOD, Certification.GOOD_PRICE, Certification.KIDS_CARD)) {
            certChips.put(c, new ToggleChip(c == Certification.BUSAN_FOOD ? "부산맛집정보" : c.label(), theme));
        }
        refreshBanner = new RefreshBanner(theme);
        filters = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        openOnly = new RsisCheckBox("영업 중 매장만 보기", theme);
        sort = new FilterChip<>(StoreSearchCriteria.Sort.NAME_ASC.label(),
                List.of(new FilterChip.Option<>(StoreSearchCriteria.Sort.UPDATED_DESC.label(), StoreSearchCriteria.Sort.UPDATED_DESC)), theme);
        list = new RestaurantList(theme, images);
        skeleton = new SkeletonList(theme);
        statePanel = new StatePanel(theme);
        pagination = new Pagination(theme);
        listCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        selectedPanel = new SelectedStorePanel(theme,
                s -> navigate.accept(new ScreenRoute.StoreDetail(s.id(), false)), openKakao, mapPanel);

        listScroll = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        listScroll.setBorder(BorderFactory.createEmptyBorder());
        listScroll.setOpaque(false);
        listScroll.getViewport().setOpaque(false);
        listScroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.STORE_ROW / 3);

        split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, buildListCard(), selectedPanel) {
            @Override
            public void doLayout() {
                super.doLayout();
                if (!selectedPanel.isVisible()) {
                    return;
                }
                int minimum = listCard.getMinimumSize().width;
                int maximum = getWidth() - getDividerSize() - selectedPanel.getMinimumSize().width;
                int location = listCard.getWidth();
                // 큰 창의 구분선 위치가 작은 창에 그대로 남으면 오른쪽 카드가 최소 폭보다 좁아진다.
                if (maximum >= minimum && (location < minimum || location > maximum)) {
                    setDividerLocation(Math.max(minimum, Math.min(maximum, location)));
                    super.doLayout();
                }
            }
        };
        header = buildHeader();
        root.add(header, BorderLayout.NORTH);
        root.add(split, BorderLayout.CENTER);
        configureSplit();
        applyDensity(false);
        // 창이 낮으면 콘텐츠 영역만 세로 스크롤(가로 스크롤 금지, Figma 29).
        screenScroll = new JScrollPane(root, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override
            public void doLayout() {
                applyDensity(isCompact(getWidth(), getHeight()));
                super.doLayout();
            }
        };
        screenScroll.setBorder(BorderFactory.createEmptyBorder());
        screenScroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        wireInputs();

        debounce = new Timer(DEBOUNCE_MS, e -> controller.changeQuery(search.text()));
        debounce.setRepeats(false);
        applyTheme(theme);
    }

    @Override
    public JComponent component() {
        return screenScroll;
    }

    /** 폭 또는 높이가 작으면 콘텐츠를 컴팩트하게 배치한다. */
    private static boolean isCompact(int width, int height) {
        return (width > 0 && width < AppMetrics.COMPACT_BREAKPOINT - AppMetrics.SIDEBAR_WIDTH)
                || (height > 0 && height < AppMetrics.WINDOW_MINIMUM.height + 2 * AppMetrics.SPACE_2XL);
    }

    private boolean compactApplied;

    /** 작은 작업 영역에서는 탐색 조작부와 지도 카드의 수직 간격을 줄인다. */
    private void applyDensity(boolean compact) {
        if (compact == compactApplied && root.getBorder() != null) {
            return;
        }
        compactApplied = compact;
        int pad = compact ? AppMetrics.SPACE_LG : AppMetrics.SPACE_2XL;
        int verticalPad = compact ? AppMetrics.SPACE_MD : pad;
        root.setBorder(BorderFactory.createEmptyBorder(verticalPad, pad, verticalPad, pad));
        ((BorderLayout) root.getLayout()).setVgap(compact ? AppMetrics.SPACE_LG : AppMetrics.SPACE_XL);
        subtitle.setBorder(BorderFactory.createEmptyBorder(0, 0, compact ? AppMetrics.SPACE_MD : AppMetrics.SPACE_XL, 0));
        int cardPad = compact ? AppMetrics.SPACE_MD : CardPanel.PADDING;
        int cardSidePad = compact ? AppMetrics.SPACE_LG : CardPanel.PADDING;
        filters.setBorder(BorderFactory.createEmptyBorder(cardPad, cardSidePad, cardPad, cardSidePad));
        listCard.setBorder(BorderFactory.createEmptyBorder(cardPad, cardSidePad, cardPad, cardSidePad));
        ((BorderLayout) filters.getLayout()).setVgap(compact ? AppMetrics.SPACE_SM : AppMetrics.SPACE_MD);
        ((BorderLayout) listCard.getLayout()).setVgap(compact ? AppMetrics.SPACE_SM : AppMetrics.SPACE_MD);
        selectedPanel.setCompact(compact);
        split.setDividerSize(compact ? AppMetrics.SPACE_MD : AppMetrics.SPACE_XL);
        root.revalidate();
    }

    /** 뷰포트 폭을 따라가고, 높이가 모자랄 때만 세로 스크롤하는 화면 루트. */
    private final class ScrollableRoot extends JPanel implements javax.swing.Scrollable {
        /** 목록 3행 이상과 페이지 이동, 선택 매장의 기본 정보와 지도 조작부가 들어가는 높이. */
        private static final int BODY_MIN_HEIGHT = 460;
        private static final int COMPACT_BODY_MIN_HEIGHT = 400;

        ScrollableRoot() {
            super(new BorderLayout(0, AppMetrics.SPACE_XL));
        }

        int minContentHeight() {
            java.awt.Insets in = getInsets();
            int head = header == null ? 0 : header.getPreferredSize().height;
            return in.top + in.bottom + head + ((BorderLayout) getLayout()).getVgap()
                    + (compactApplied ? COMPACT_BODY_MIN_HEIGHT : BODY_MIN_HEIGHT);
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width, minContentHeight());
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle r, int o, int d) { return AppMetrics.SPACE_LG; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle r, int o, int d) { return r.height - AppMetrics.SPACE_LG; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof javax.swing.JViewport v && v.getHeight() >= minContentHeight();
        }
    }

    @Override
    public void onEnter(ScreenRoute route) {
        list.startImages(listScroll.getViewport());
        if (resumeQueryInput) {
            resumeQueryInput = false;
            debounce.restart();
        }
        subscriptions.add(store.subscribe(ExploreState::criteria, this::showCriteria));
        subscriptions.add(store.subscribe(ContentView::of, this::showContent));
        subscriptions.add(store.subscribe(s -> s.result().map(PageResult::items).orElse(List.of()), list::setItems));
        subscriptions.add(store.subscribe(ExploreState::selected, this::showSelected));
        controller.enter();
    }

    @Override
    public void onLeave() {
        resumeQueryInput = debounce.isRunning();
        debounce.stop();
        refreshBanner.stop();
        subscriptions.close();
        list.stopImages();
        selectedPanel.clearMap();
        controller.leave();
    }

    @Override
    public void dispose() {
        debounce.stop();
        refreshBanner.stop();
        subscriptions.close();
        list.stopImages();
    }

    // ---- 화면 구성 ----

    private JComponent buildHeader() {
        JPanel header = column();
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(title);
        header.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        header.add(subtitle);

        filters.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel chips = flow(FlowLayout.RIGHT);
        chips.add(region);
        chips.add(district);
        chips.add(category);
        chips.add(reset);
        JPanel row1 = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        row1.setOpaque(false);
        row1.add(search, BorderLayout.CENTER);
        row1.add(chips, BorderLayout.EAST);

        JPanel certRow = flow(FlowLayout.LEFT);
        certRow.add(certLabel);
        certChips.values().forEach(certRow::add);
        JPanel row2 = new JPanel(new BorderLayout());
        row2.setOpaque(false);
        row2.add(certRow, BorderLayout.CENTER);
        openOnly.setOpaque(false);
        row2.add(openOnly, BorderLayout.EAST);

        filters.add(row1, BorderLayout.NORTH);
        filters.add(row2, BorderLayout.CENTER);
        header.add(filters);
        header.add(refreshGap);
        refreshBanner.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(refreshBanner);
        return header;
    }

    private JComponent buildListCard() {
        JPanel head = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        head.setOpaque(false);
        JPanel titleRow = flow(FlowLayout.LEFT);
        titleRow.add(listTitle);
        titleRow.add(count);
        head.add(titleRow, BorderLayout.WEST);
        head.add(sort, BorderLayout.EAST);

        JPanel stateWrap = new JPanel(new BorderLayout());
        stateWrap.setOpaque(false);
        stateWrap.add(statePanel, BorderLayout.NORTH);
        JPanel skeletonWrap = new JPanel(new BorderLayout());
        skeletonWrap.setOpaque(false);
        skeletonWrap.add(skeleton, BorderLayout.NORTH);
        listContent.setOpaque(false);
        listContent.add(listScroll, "list");
        listContent.add(skeletonWrap, "skeleton");
        listContent.add(stateWrap, "state");

        listCard.add(head, BorderLayout.NORTH);
        listCard.add(listContent, BorderLayout.CENTER);
        listCard.add(pagination, BorderLayout.SOUTH);
        listCard.setMinimumSize(new Dimension(LIST_MIN_WIDTH, 0));
        listCard.setPreferredSize(new Dimension(520, 0)); // Figma 29 표준 목록 폭
        return listCard;
    }

    private void configureSplit() {
        split.setOpaque(false);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setContinuousLayout(true);
        split.setResizeWeight(0.45);
        split.setDividerSize(AppMetrics.SPACE_XL);
        split.setUI(new BasicSplitPaneUI() {
            @Override
            public BasicSplitPaneDivider createDefaultDivider() {
                // 카드 사이 간격만 남기는 투명한 분할선(끌어서 폭 조절은 그대로 가능)
                return new BasicSplitPaneDivider(this) {
                    @Override
                    public void paint(Graphics g) {
                    }
                };
            }
        });
        split.getAccessibleContext().setAccessibleName("검색 결과와 선택한 음식점");
    }

    private void wireInputs() {
        search.field().getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { typed(); }
            @Override public void removeUpdate(DocumentEvent e) { typed(); }
            @Override public void changedUpdate(DocumentEvent e) { typed(); }
        });
        district.onChange(controller::changeDistrict);
        category.onChange(controller::changeCategory);
        sort.onChange(v -> controller.changeSort(v.orElse(StoreSearchCriteria.Sort.NAME_ASC)));
        reset.addActionListener(e -> controller.resetFilters());
        certChips.forEach((cert, chip) -> chip.addActionListener(e -> {
            if (!syncingFromState) {
                controller.toggleCertification(cert);
            }
        }));
        openOnly.addActionListener(e -> {
            if (!syncingFromState) {
                controller.setOpenOnly(openOnly.isSelected());
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && !syncingFromState && list.getSelectedValue() != null) {
                controller.select(list.getSelectedValue());
            }
        });
        list.onOpen(s -> navigate.accept(new ScreenRoute.StoreDetail(s.id(), false)));
        pagination.onPageSelected(controller::goToPage);
    }

    private void typed() {
        if (!syncingFromState) {
            debounce.restart();
        }
    }

    // ---- 상태 → 화면 ----

    private void showCriteria(StoreSearchCriteria c) {
        syncingFromState = true;
        try {
            // 입력 후 디바운스가 기다리는 중이면 아직 반영 안 된 입력을 지우지 않는다.
            if (!debounce.isRunning() && !search.text().equals(c.query())) {
                search.field().setText(c.query());
            }
            district.setSelected(c.district());
            category.setSelected(c.category());
            sort.setSelected(c.sort() == StoreSearchCriteria.Sort.NAME_ASC ? Optional.empty() : Optional.of(c.sort()));
            certChips.forEach((cert, chip) -> chip.setSelected(c.certifications().contains(cert)));
            openOnly.setSelected(c.openOnly());
            reset.setEnabled(!c.isUnfiltered());
        } finally {
            syncingFromState = false;
        }
    }

    /** 목록 영역에 무엇을 보일지 정하는 데 필요한 값만 모은 선택 값(같으면 다시 그리지 않는다). */
    record ContentView(ExploreState.Phase phase, boolean hasResult, long total, int page, int totalPages,
                       long first, long last, boolean catalogEmpty, Optional<String> errorCode, long requestNo) {
        static ContentView of(ExploreState s) {
            var r = s.result();
            return new ContentView(s.phase(), r.isPresent(), r.map(PageResult::totalCount).orElse(0L),
                    r.map(x -> x.request().page()).orElse(s.page()), r.map(PageResult::totalPages).orElse(1),
                    r.map(PageResult::firstIndex).orElse(0L), r.map(PageResult::lastIndex).orElse(0L),
                    s.catalogEmpty(), s.errorCode(), s.requestNo());
        }
    }

    private void showContent(ContentView v) {
        boolean disabledByEmptyCatalog = v.catalogEmpty();
        search.setEnabled(!disabledByEmptyCatalog);
        district.setEnabled(!disabledByEmptyCatalog);
        category.setEnabled(!disabledByEmptyCatalog);
        certChips.values().forEach(c -> c.setEnabled(!disabledByEmptyCatalog));
        openOnly.setEnabled(!disabledByEmptyCatalog);
        // Figma 18: 빈 카탈로그에서는 안내만 보인다.
        if (selectedPanel.isVisible() == disabledByEmptyCatalog) {
            selectedPanel.setVisible(!disabledByEmptyCatalog);
            split.revalidate();
        }

        boolean refreshing = v.phase() == ExploreState.Phase.REFRESHING;
        var bannerGap = new Dimension(0, refreshing ? AppMetrics.SPACE_MD : 0);
        refreshGap.changeShape(bannerGap, bannerGap, bannerGap);
        refreshBanner.setMessage(refreshing
                ? "새 조건으로 조회 중 (요청 #" + v.requestNo() + ") · 깜빡임 방지를 위해 기존 결과 " + v.total() + "건을 유지합니다"
                : null);

        count.setText(v.hasResult() ? String.format("%,d건", v.total()) : "");
        pagination.setVisible(v.hasResult() && v.total() > 0 && v.phase() != ExploreState.Phase.FAILED);
        pagination.setPage(v.page(), v.totalPages(), v.total());

        if (v.phase() == ExploreState.Phase.LOADING || (v.phase() == ExploreState.Phase.NOT_LOADED && !v.hasResult())) {
            listCards.show(listContent, "skeleton");
        } else if (v.phase() == ExploreState.Phase.FAILED) {
            statePanel.show(StatePanel.Kind.ERROR, "음식점 목록을 불러오지 못했습니다",
                    "로컬 DB 조회에 실패했거나 요청 대기열이 가득 찼습니다. 입력한 검색어와 필터 조건은 그대로 유지됩니다. (오류 코드: "
                            + v.errorCode().orElse("UNKNOWN") + " · 요청 #" + v.requestNo() + ")",
                    List.of(new StatePanel.Action("다시 시도", RsisButton.Tone.PRIMARY, controller::retry),
                            new StatePanel.Action("필터 초기화", RsisButton.Tone.SECONDARY, controller::resetFilters)));
            listCards.show(listContent, "state");
        } else if (v.catalogEmpty()) {
            statePanel.show(StatePanel.Kind.EMPTY, "아직 수집된 음식점 데이터가 없습니다",
                    "공공데이터를 한 번 동기화하면 이후 인터넷이 없어도 모든 음식점을 바로 검색할 수 있습니다.",
                    List.of(new StatePanel.Action("데이터 동기화로 이동", RsisButton.Tone.PRIMARY,
                            () -> navigate.accept(new ScreenRoute.DataSync(false)))));
            listCards.show(listContent, "state");
        } else if (v.hasResult() && v.total() == 0) {
            statePanel.show(StatePanel.Kind.EMPTY, "검색 결과가 없습니다", "검색어를 바꾸거나 필터를 초기화해 주세요.",
                    List.of(new StatePanel.Action("필터 초기화", RsisButton.Tone.SECONDARY, controller::resetFilters)));
            listCards.show(listContent, "state");
        } else {
            listCards.show(listContent, "list");
        }
        listContent.revalidate();
        listContent.repaint();
    }

    private void showSelected(Optional<StoreSummary> selected) {
        syncingFromState = true;
        try {
            list.selectStore(selected.map(StoreSummary::id).orElse(null));
        } finally {
            syncingFromState = false;
        }
        selectedPanel.show(selected);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        var t = theme.type();
        root.setBackground(p.surface().canvas());
        screenScroll.getViewport().setBackground(p.surface().canvas());
        title.setFont(t.title().font());
        title.setForeground(p.text().primary());
        subtitle.setFont(t.body().font());
        subtitle.setForeground(p.text().secondary());
        certLabel.setFont(t.caption().font());
        certLabel.setForeground(p.text().secondary());
        openOnly.applyTheme(theme);
        listTitle.setFont(t.heading().font());
        listTitle.setForeground(p.text().primary());
        count.setFont(t.label().font());
        count.setForeground(p.text().accent());
        root.repaint();
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static JPanel flow(int align) {
        JPanel panel = new JPanel(new FlowLayout(align, AppMetrics.SPACE_SM, 0));
        panel.setOpaque(false);
        return panel;
    }

    // 테스트·미리보기용 접근자
    SearchField searchField() { return search; }
    RestaurantList list() { return list; }
    StatePanel statePanel() { return statePanel; }
    RefreshBanner refreshBanner() { return refreshBanner; }
    Pagination pagination() { return pagination; }
}
