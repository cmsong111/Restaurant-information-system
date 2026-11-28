package org.example.rsis.ui.screens.detail;

import org.example.rsis.application.port.media.ImageService;
import java.net.URI;
import org.example.rsis.application.store.StoreDetailService.StoreDetailView;
import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.common.PageResult;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.review.Review;
import org.example.rsis.domain.review.ReviewSort;
import org.example.rsis.domain.review.ReviewStats;
import org.example.rsis.domain.store.BusinessStatus;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.store.SourceLink;
import org.example.rsis.domain.store.StoreDetail;
import org.example.rsis.domain.store.StoreImages;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.TabBar;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.components.base.ToggleChip;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.KakaoMapPanel;
import org.example.rsis.ui.components.widget.MenuItemCard;
import org.example.rsis.ui.components.widget.RatingStars;
import org.example.rsis.ui.components.widget.ReviewCard;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.bookmark.BookmarkController;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.KeyStroke;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 04 음식점 상세(Figma 04 · 21 · 22): 상단 바(검색 목록으로 · 유지된 검색 조건), 머리 카드(사진 자리 · 인증 · 별점 · 기본 정보 · 출처),
 * 탭 3개 — 정보·카카오 지도(기본 정보 · 수정 보호 · 연결 출처 · 지도 폴백) / 메뉴(메뉴 카드 · 최근 리뷰) / 리뷰(요약 · 분포 · 정렬 · 페이지).
 * 로딩·없음·오류는 별도 창 없이 화면 안에 표시한다.
 */
public final class StoreDetailScreen implements ScreenLifecycle, ThemeAware {

    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", Locale.KOREA)
            .withZone(ZoneId.of("Asia/Seoul"));
    @FunctionalInterface
    public interface OnWriteReview {
        void open(java.awt.Window owner, AppTheme theme, long storeId, String storeName, Runnable onSaved);
    }
    /** Figma 22 리뷰 요약 열 폭. */
    static final int REVIEW_SUMMARY_WIDTH = 340;

    private final StateStore<StoreDetailState> store;
    private final StoreDetailController controller;
    private final Runnable onBack;
    private final Supplier<String> backContext;
    private final KakaoMapPanel mapPanel;
    private final ImageService images;
    private final BookmarkController bookmarks;
    private final OnWriteReview onWriteReview;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private AppTheme theme;

    private final ScrollableRoot root = new ScrollableRoot();
    private final JScrollPane scroll;
    private final RsisButton back;
    private final JLabel context = new JLabel();
    private final RsisButton bookmark;
    private final WrappedLabel bookmarkMessage = new WrappedLabel().followWidth();
    private final RsisButton writeReview;
    private final TabBar tabs;
    private final JPanel body = new JPanel(new BorderLayout());
    private final JPanel heroSlot = new JPanel(new BorderLayout());
    private final JPanel tabRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    private StoreDetailState rendered;
    private boolean active;
    private PhotoSlot photoSlot;
    private String returnLabel = "검색 목록으로";
    private BookmarkController.Phase bookmarkPhase = BookmarkController.Phase.GUEST;

    public StoreDetailScreen(AppTheme theme, StateStore<StoreDetailState> store, StoreDetailController controller,
                             Runnable onBack, Supplier<String> backContext, KakaoMapPanel mapPanel, ImageService images,
                             BookmarkController bookmarks, Runnable onLogin, OnWriteReview onWriteReview) {
        this.theme = theme;
        this.store = store;
        this.controller = controller;
        this.onBack = onBack;
        this.backContext = backContext;
        this.mapPanel = mapPanel;
        this.images = images;
        this.bookmarks = bookmarks;
        this.onWriteReview = onWriteReview;

        back = new RsisButton("← 검색 목록으로", RsisButton.Tone.SECONDARY, theme);
        back.addActionListener(e -> onBack.run());
        back.getAccessibleContext().setAccessibleName("검색 목록으로 돌아가기");
        bookmark = new RsisButton("즐겨찾기 ☆", RsisButton.Tone.SECONDARY, theme);
        bookmark.addActionListener(e -> {
            switch (bookmarkPhase) {
                case GUEST -> onLogin.run();
                case ERROR -> bookmarks.refresh();
                case READY -> bookmarks.toggle();
                default -> { }
            }
        });
        writeReview = new RsisButton("리뷰 작성하기", RsisButton.Tone.PRIMARY, theme);
        writeReview.addActionListener(e -> openReviewForm());
        tabs = new TabBar(List.of("정보 · 카카오 지도", "메뉴", "리뷰"), theme);
        tabs.onSelect(i -> controller.selectTab(StoreDetailState.Tab.values()[i]));

        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.add(aligned(topBar()));
        bookmarkMessage.setVisible(false);
        root.add(aligned(bookmarkMessage));
        root.add(Box.createVerticalStrut(AppMetrics.SPACE_XL - AppMetrics.FOCUS_RING));
        heroSlot.setOpaque(false);
        root.add(aligned(heroSlot));
        root.add(Box.createVerticalStrut(AppMetrics.SPACE_XL - AppMetrics.FOCUS_RING));
        tabRow.setOpaque(false);
        tabRow.setBorder(BorderFactory.createEmptyBorder(0, -AppMetrics.FOCUS_RING, 0, 0));
        tabRow.add(tabs);
        root.add(aligned(tabRow));
        root.add(Box.createVerticalStrut(AppMetrics.SPACE_XL - AppMetrics.FOCUS_RING));
        body.setOpaque(false);
        root.add(aligned(body));

        scroll = new JScrollPane(root, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        // Alt+← : 검색 목록으로(브라우저와 같은 뒤로 가기 단축키).
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.ALT_DOWN_MASK), "back");
        root.getActionMap().put("back", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                onBack.run();
            }
        });
        applyTheme(theme);
    }

    @Override
    public JComponent component() {
        return scroll;
    }

    @Override
    public void onEnter(ScreenRoute route) {
        if (!(route instanceof ScreenRoute.StoreDetail detail)) {
            return;
        }
        active = true;
        returnLabel = switch (detail.origin()) {
            case EXPLORE -> "검색 목록으로";
            case RECOMMEND -> "추천으로";
            case BOOKMARKS -> "즐겨찾기 목록으로";
        };
        back.setText("← " + returnLabel);
        back.getAccessibleContext().setAccessibleName(returnLabel + " 돌아가기");
        context.setText(switch (detail.origin()) {
            case EXPLORE -> backContext.get();
            case RECOMMEND -> "오늘의 추천";
            case BOOKMARKS -> "즐겨찾기한 음식점";
        });
        boolean otherStore = store.current().storeId() != detail.storeId();
        controller.open(detail.storeId());
        bookmarks.openDetail(detail.storeId());
        subscriptions.add(store.subscribe(s -> s, this::render));
        subscriptions.add(bookmarks.subscribe(this::renderBookmark));
        if (otherStore) {
            scroll.getViewport().setViewPosition(new java.awt.Point(0, 0));
        }
    }

    @Override
    public void onLeave() {
        active = false;
        subscriptions.close();
        bookmarks.leave();
        mapPanel.clear();
        if (photoSlot != null) {
            photoSlot.release();
        }
        controller.leave();
    }

    // ---- 상단 바 ----

    private JComponent topBar() {
        JPanel bar = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        bar.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_MD, 0));
        left.setOpaque(false);
        left.setBorder(BorderFactory.createEmptyBorder(0, -AppMetrics.SPACE_MD - AppMetrics.FOCUS_RING, 0, 0));
        left.add(back);
        left.add(context);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        right.setOpaque(false);
        right.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, -AppMetrics.SPACE_SM - AppMetrics.FOCUS_RING));
        right.add(bookmark);
        right.add(writeReview);
        bar.add(left, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    // ---- 상태 → 화면 ----

    private void renderBookmark(BookmarkController.State state) {
        bookmarkPhase = state.phase();
        String label = switch (bookmarkPhase) {
            case GUEST -> "로그인 후 즐겨찾기";
            case LOADING -> "즐겨찾기 확인 중";
            case SAVING -> "즐겨찾기 변경 중";
            case ERROR -> "즐겨찾기 다시 확인";
            case READY -> state.saved() ? "즐겨찾기 해제 ★" : "즐겨찾기 추가 ☆";
        };
        bookmark.setText(label);
        bookmark.getAccessibleContext().setAccessibleName(label);
        bookmark.setEnabled(bookmarkPhase != BookmarkController.Phase.LOADING
                && bookmarkPhase != BookmarkController.Phase.SAVING);
        bookmarkMessage.setText(state.message());
        bookmarkMessage.setVisible(bookmark.isVisible() && !state.message().isEmpty());
        root.revalidate();
        root.repaint();
    }

    private void render(StoreDetailState s) {
        StoreDetailState previous = rendered;
        rendered = s;
        boolean ready = s.view().isPresent();
        if (!ready || s.tab() == StoreDetailState.Tab.REVIEW) {
            mapPanel.clear();
        }
        heroSlot.setVisible(ready);
        tabRow.setVisible(ready);
        writeReview.setVisible(ready);
        bookmark.setVisible(ready);
        bookmarkMessage.setVisible(ready && bookmarkMessage.getText() != null && !bookmarkMessage.getText().isEmpty());
        tabs.setSelectedIndex(s.tab().ordinal());

        if (!ready) {
            discardPhoto();
            heroSlot.removeAll();
            showBodyState(s);
            refresh();
            return;
        }
        StoreDetailView view = s.view().get();
        boolean viewChanged = previous == null || !previous.view().equals(s.view());
        if (viewChanged) {
            discardPhoto();
            heroSlot.removeAll();
            heroSlot.add(hero(view), BorderLayout.CENTER);
            tabs.setLabel(1, "메뉴 (" + view.menus().size() + ")");
            tabs.setLabel(2, "리뷰 (" + view.reviewStats().count() + ")");
        }
        photoSlot.load();
        body.removeAll();
        body.add(switch (s.tab()) {
            case INFO -> infoTab(view.store());
            case MENU -> menuTab(view);
            case REVIEW -> reviewTab(s, view.reviewStats());
        }, BorderLayout.CENTER);
        refresh();
    }

    private void showBodyState(StoreDetailState s) {
        body.removeAll();
        StatePanel panel = new StatePanel(theme);
        switch (s.phase()) {
            case NOT_FOUND -> panel.show(StatePanel.Kind.EMPTY, "음식점을 찾을 수 없습니다",
                    "삭제되었거나 더 이상 제공되지 않는 음식점입니다.",
                    List.of(new StatePanel.Action(returnLabel, RsisButton.Tone.PRIMARY, onBack)));
            case ERROR -> panel.show(StatePanel.Kind.ERROR, "상세 정보를 불러오지 못했습니다",
                    "로컬 DB를 읽는 중 오류가 발생했습니다. 잠시 후 다시 시도해 주세요. (" + s.errorCode().orElse("UNKNOWN") + ")",
                    List.of(new StatePanel.Action("다시 시도", RsisButton.Tone.PRIMARY, controller::retry),
                            new StatePanel.Action(returnLabel, RsisButton.Tone.SECONDARY, onBack)));
            default -> panel.show(StatePanel.Kind.LOADING, "불러오는 중", "로컬 DB에서 음식점 상세 정보를 읽고 있습니다.", null, null);
        }
        panel.setPreferredWidth(480);
        JPanel wrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        wrap.setOpaque(false);
        wrap.add(panel);
        body.add(wrap, BorderLayout.NORTH);
    }

    private void refresh() {
        root.revalidate();
        root.repaint();
    }

    // ---- 머리 카드 ----

    private JComponent hero(StoreDetailView view) {
        StoreDetail d = view.store();
        var p = theme.palette();
        var t = theme.type();
        CardPanel card = new CardPanel(new BorderLayout(AppMetrics.SPACE_XL, 0), theme);
        photoSlot = new PhotoSlot(d.imageUrl());
        card.add(photoSlot, BorderLayout.WEST);

        JPanel info = column();
        JPanel badges = row();
        List<Certification> certs = new ArrayList<>(d.certifications());
        certs.sort(null);
        for (Certification c : certs) {
            badges.add(Badge.forCertification(c, theme));
            badges.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
        }
        ReviewStats stats = view.reviewStats();
        if (stats.count() > 0) {
            RatingStars rating = new RatingStars(RatingStars.Style.PILL, 16, 4, theme);
            rating.setRating(stats.average(), stats.averageLabel() + " (" + stats.count() + "개 리뷰)");
            badges.add(rating);
        }
        info.add(aligned(badges));
        info.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        JLabel name = label(d.name(), t.title().font(), p.text().primary());
        name.setToolTipText(d.name());
        info.add(aligned(name));
        info.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));

        List<String> meta = new ArrayList<>();
        meta.add(d.category().label());
        meta.add(fullAddress(d).isEmpty() ? "주소 정보 없음" : fullAddress(d));
        d.phone().ifPresent(meta::add);
        d.businessHours().ifPresent(h -> meta.add("영업시간 " + h + (d.isOverridden(OverrideField.BUSINESS_HOURS) ? " (관리자 수정 반영)" : "")));
        WrappedLabel metaLabel = new WrappedLabel().followWidth();
        metaLabel.setText(String.join("  ·  ", meta));
        metaLabel.setFont(t.body().font());
        metaLabel.setLineHeight(t.body().lineHeight());
        metaLabel.setForeground(p.text().secondary());
        info.add(aligned(metaLabel));
        info.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        JLabel source = label(sourceLine(d), t.caption().font(), p.text().muted());
        source.setToolTipText(source.getText());
        info.add(aligned(source));
        card.add(info, BorderLayout.CENTER);
        card.getAccessibleContext().setAccessibleName(d.name() + " 상세 정보");
        return card;
    }

    static String fullAddress(StoreDetail d) {
        String address = d.address();
        if (address.isEmpty() || address.startsWith("부산")) {
            return address;
        }
        return "부산광역시 " + address;
    }

    static String sourceLine(StoreDetail d) {
        if (d.sources().isEmpty()) {
            return "데이터 출처: 관리자 직접 등록 · 최근 갱신 " + DATE_TIME.format(d.updatedAt());
        }
        // 출처별로 한 번만 쓴다(병합한 중복 레코드가 같은 출처로 여럿 붙을 수 있다). 사람이 읽을 수 있는 키(UC_SEQ)만 보이고,
        // 이름·주소로 만든 해시 키는 상세 "연결된 공공데이터 출처" 카드에서만 보인다.
        var keysBySource = new java.util.LinkedHashMap<String, List<String>>();
        for (SourceLink s : d.sources()) {
            String name = s.source().map(PublicDataSource::displayName).orElse(s.sourceCode());
            var keys = keysBySource.computeIfAbsent(name, k -> new ArrayList<>());
            if (s.source().filter(src -> src == PublicDataSource.BUSAN_FOOD).isPresent()) {
                keys.add(s.externalKey());
            }
        }
        List<String> parts = new ArrayList<>();
        keysBySource.forEach((name, keys) -> parts.add(keys.isEmpty() ? name : name + "(UC_SEQ " + String.join("·", keys) + ")"));
        var lastSeen = d.sources().stream().map(SourceLink::lastSeenAt).max(java.util.Comparator.naturalOrder()).orElseThrow();
        return "데이터 출처: " + String.join(" · ", parts) + "  ·  최근 확인 " + DATE_TIME.format(lastSeen);
    }

    static String externalKeyName(SourceLink s) {
        return s.source().filter(src -> src == PublicDataSource.BUSAN_FOOD).map(src -> "UC_SEQ").orElse("외부 키");
    }

    private void discardPhoto() {
        if (photoSlot != null) {
            photoSlot.release();
            photoSlot = null;
        }
    }

    /** Figma 머리 카드 대표 사진. 화면에 남아 있는 동안에만 요청을 유지한다. */
    private final class PhotoSlot extends JLabel {
        private static final int SIZE = 112;
        private static final int IMAGE_PIXELS = SIZE * 2;
        private final Optional<String> url;
        private final boolean placeholder;
        private final String caption;
        private BufferedImage image;
        private Subscription request;

        PhotoSlot(Optional<String> imageUrl) {
            setPreferredSize(new Dimension(SIZE, SIZE));
            url = imageUrl;
            placeholder = imageUrl.filter(StoreImages::isPlaceholder).isPresent();
            caption = imageUrl.map(url -> StoreImages.isPlaceholder(url) ? "대체 이미지" : hostOf(url)).orElse("사진 없음");
            getAccessibleContext().setAccessibleName("대표 사진: " + caption);
        }

        void load() {
            if (request != null || url.isEmpty()) {
                return;
            }
            String source = url.get();
            request = images.loadAsync(source, IMAGE_PIXELS, IMAGE_PIXELS, ImageService.Priority.DETAIL, result -> {
                image = result.orElse(null);
                repaint();
            });
        }

        void release() {
            if (request != null) {
                request.close();
                request = null;
            }
            image = null;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                int y = (getHeight() - SIZE) / 2;
                Painting.control(g2, 0, y, SIZE, SIZE, AppMetrics.RADIUS_MD, p.surface().selected(), null, 0, null);
                if (image != null) {
                    g2.clip(new RoundRectangle2D.Double(0, y, SIZE, SIZE,
                            2.0 * AppMetrics.RADIUS_MD, 2.0 * AppMetrics.RADIUS_MD));
                    g2.drawImage(image, 0, y, SIZE, SIZE, null);
                    if (placeholder) {
                        int labelHeight = theme.type().caption().lineHeight() + AppMetrics.SPACE_XS;
                        g2.setColor(p.surface().panel());
                        g2.fillRect(0, y + SIZE - labelHeight, SIZE, labelHeight);
                        g2.setFont(theme.type().caption().font());
                        g2.setColor(p.text().secondary());
                        drawCentered(g2, "대체 이미지", y + SIZE - g2.getFontMetrics().getDescent());
                    }
                    return;
                }
                g2.setFont(theme.type().label().font());
                g2.setColor(p.text().accent());
                drawCentered(g2, "대표 사진", y + SIZE / 2 - 4);
                g2.setFont(theme.type().caption().font());
                g2.setColor(p.text().secondary());
                drawCentered(g2, Painting.ellipsize(caption, g2.getFontMetrics(), SIZE - 12), y + SIZE / 2 + 16);
            } finally {
                g2.dispose();
            }
        }

        private void drawCentered(Graphics2D g2, String text, int baseline) {
            g2.drawString(text, (SIZE - g2.getFontMetrics().stringWidth(text)) / 2f, baseline);
        }
    }

    static String hostOf(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? "외부 사진" : host.replaceFirst("^www\\.", "");
        } catch (IllegalArgumentException e) {
            return "외부 사진";
        }
    }

    // ---- 정보 · 카카오 지도 탭 (Figma 21) ----

    private JComponent infoTab(StoreDetail d) {
        JPanel left = column();
        left.add(aligned(basicInfoCard(d)));
        left.add(Box.createVerticalStrut(AppMetrics.SPACE_XL));
        left.add(aligned(sourcesCard(d)));
        return twoColumns(left, mapCard(d), 0.47);
    }

    private JComponent basicInfoCard(StoreDetail d) {
        CardPanel card = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        Tag overrides = d.overridden().isEmpty() ? null
                : new Tag("STORE_OVERRIDE " + d.overridden().size() + "건 적용", Tag.Tone.WARNING, theme);
        card.add(cardHeader("매장 기본 정보 · 수정 보호 상태", overrides), BorderLayout.NORTH);
        JPanel rows = column();
        addInfoRow(rows, "영업 상태", statusText(d.status()), protectionTag(d, null));
        addInfoRow(rows, "영업시간", d.businessHours().orElse("정보 없음"), protectionTag(d, OverrideField.BUSINESS_HOURS));
        addInfoRow(rows, "전화번호", d.phone().orElse("정보 없음"), protectionTag(d, OverrideField.PHONE));
        String address = fullAddress(d).isEmpty() ? "주소 정보 없음" : fullAddress(d);
        if (d.roadAddress().isPresent() && d.jibunAddress().isPresent()) {
            address += " (지번: " + d.jibunAddress().get() + ")";
        }
        addInfoRow(rows, "도로명 주소", address, null);
        addInfoRow(rows, "대표 메뉴", d.representativeMenu().orElse("정보 없음"), protectionTag(d, OverrideField.REPRESENTATIVE_MENU));
        d.description().ifPresent(desc -> addInfoRow(rows, "소개", desc, protectionTag(d, OverrideField.DESCRIPTION)));
        card.add(rows, BorderLayout.CENTER);
        return card;
    }

    private Tag protectionTag(StoreDetail d, OverrideField field) {
        if (field != null && d.isOverridden(field)) {
            return new Tag("관리자 수정 보호", Tag.Tone.WARNING, theme);
        }
        if (d.sources().isEmpty()) {
            return new Tag("관리자 등록", Tag.Tone.NEUTRAL, theme);
        }
        return new Tag("공공 출처 우선", Tag.Tone.SUCCESS, theme);
    }

    static String statusText(BusinessStatus status) {
        return switch (status) {
            case OPEN -> "영업 중";
            case CLOSED -> "폐업 · 휴업";
            case UNKNOWN -> "확인 필요";
        };
    }

    private void addInfoRow(JPanel rows, String name, String value, Tag tag) {
        var p = theme.palette();
        var t = theme.type();
        JPanel row = new SubtleRow(new BorderLayout(AppMetrics.SPACE_LG, 0));
        row.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD));
        JLabel n = label(name, t.caption().font(), p.text().secondary());
        n.setPreferredSize(new Dimension(64, n.getPreferredSize().height));
        row.add(n, BorderLayout.WEST);
        WrappedLabel v = new WrappedLabel().followWidth();
        v.setText(value);
        v.setFont(t.body().font());
        v.setLineHeight(t.body().lineHeight());
        v.setForeground(p.text().primary());
        row.add(v, BorderLayout.CENTER);
        if (tag != null) {
            JPanel tagWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            tagWrap.setOpaque(false);
            tagWrap.add(tag);
            row.add(tagWrap, BorderLayout.EAST);
        }
        rows.add(aligned(row));
        rows.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
    }

    private JComponent sourcesCard(StoreDetail d) {
        CardPanel card = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        Tag count = d.sources().isEmpty() ? null : new Tag(d.sources().size() + "개 출처 연결", Tag.Tone.ACCENT, theme);
        card.add(cardHeader("연결된 공공데이터 출처", count), BorderLayout.NORTH);
        JPanel list = column();
        if (d.sources().isEmpty()) {
            list.add(aligned(label("관리자가 직접 등록한 음식점이라 연결된 공공데이터 출처가 없습니다.",
                    theme.type().body().font(), theme.palette().text().secondary())));
        }
        var p = theme.palette();
        var t = theme.type();
        for (int i = 0; i < d.sources().size(); i++) {
            SourceLink s = d.sources().get(i);
            JPanel item = new BorderedBox();
            item.setLayout(new BoxLayout(item, BoxLayout.Y_AXIS));
            item.setBorder(BorderFactory.createEmptyBorder(14, AppMetrics.SPACE_LG, 14, AppMetrics.SPACE_LG));
            JPanel head = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
            head.setOpaque(false);
            head.add(label(s.label(), t.label().font(), p.text().primary()), BorderLayout.CENTER);
            String status = s.matchStatus() + (i == 0 ? " · 대표 출처" : "")
                    + s.matchConfidence().map(c -> " · 유사도 " + c.stripTrailingZeros().toPlainString() + "%").orElse("");
            JPanel tagWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            tagWrap.setOpaque(false);
            if (s.missing()) {
                var missing = new Tag("최근 수집에서 누락", Tag.Tone.WARNING, theme);
                missing.setToolTipText("MISSING · 마지막으로 확인한 출처 데이터를 표시합니다.");
                tagWrap.add(missing);
            } else {
                tagWrap.add(new Tag(status, "LINKED".equals(s.matchStatus()) ? Tag.Tone.INFO : Tag.Tone.WARNING, theme));
            }
            head.add(tagWrap, BorderLayout.EAST);
            item.add(aligned(head));
            item.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
            String coords = d.coordinates().map(StoreDetailScreen::coordinateText).orElse("좌표 없음");
            item.add(aligned(label("외부 키: " + externalKeyName(s) + " = " + s.externalKey() + "  ·  좌표: " + coords,
                    t.caption().font(), p.text().secondary())));
            item.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
            item.add(aligned(label("앱 최근 수집(last_seen_at): " + DATE_TIME.format(s.lastSeenAt()),
                    t.caption().font(), p.text().secondary())));
            list.add(aligned(item));
            list.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        }
        card.add(list, BorderLayout.CENTER);
        return card;
    }

    static String coordinateText(GeoPoint p) {
        return p.latitude().stripTrailingZeros().toPlainString() + ", " + p.longitude().stripTrailingZeros().toPlainString();
    }

    private JComponent mapCard(StoreDetail d) {
        CardPanel card = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        card.add(cardHeader("카카오 지도", null), BorderLayout.NORTH);
        mapPanel.showLocation(new KakaoMapPanel.Location(d.name(), fullAddress(d), d.coordinates()));
        card.add(mapPanel, BorderLayout.CENTER);
        return card;
    }

    // ---- 메뉴 탭 (Figma 04) ----

    private JComponent menuTab(StoreDetailView view) {
        var p = theme.palette();
        var t = theme.type();
        CardPanel menus = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        menus.add(cardHeader("대표 메뉴 · 가격", label("총 " + view.menus().size() + "개 메뉴", t.caption().font(), p.text().secondary())),
                BorderLayout.NORTH);
        JPanel list = column();
        if (view.menus().isEmpty()) {
            list.add(aligned(emptyState("등록된 메뉴가 없습니다", "공공데이터에 메뉴 정보가 없고 관리자가 아직 메뉴를 등록하지 않았습니다.")));
        }
        for (MenuItem item : view.menus()) {
            list.add(aligned(new MenuItemCard(item, theme)));
            list.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        }
        menus.add(list, BorderLayout.CENTER);

        JPanel right = column();
        CardPanel recent = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        long total = view.reviewStats().count();
        RsisButton all = new RsisButton("리뷰 탭에서 전체 " + total + "건 보기 →", RsisButton.Tone.GHOST, theme);
        all.addActionListener(e -> controller.selectTab(StoreDetailState.Tab.REVIEW));
        all.setVisible(total > 0);
        recent.add(cardHeader("최근 방문 리뷰", all), BorderLayout.NORTH);
        JPanel reviews = column();
        List<Review> latest = view.latestReviews().items();
        if (latest.isEmpty()) {
            reviews.add(aligned(emptyState("아직 리뷰가 없습니다", "이 음식점의 첫 방문 리뷰를 기다리고 있습니다.")));
        }
        for (Review r : latest.subList(0, Math.min(2, latest.size()))) {
            reviews.add(aligned(new ReviewCard(r, theme)));
            reviews.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        }
        recent.add(reviews, BorderLayout.CENTER);
        right.add(aligned(recent));
        right.add(Box.createVerticalStrut(AppMetrics.SPACE_XL));
        right.add(aligned(mapCard(view.store())));
        return twoColumns(menus, right, 0.5);
    }

    // ---- 리뷰 탭 (Figma 22) ----

    private void openReviewForm() {
        var current = store.current();
        current.view().ifPresent(view -> {
            var owner = SwingUtilities.getWindowAncestor(root);
            if (owner != null) {
                onWriteReview.open(owner, theme, current.storeId(), view.store().name(), () -> {
                    controller.reviewCreated(current.storeId());
                    SwingUtilities.invokeLater(() -> {
                        if (root.isShowing() && store.current().storeId() == current.storeId()
                                && store.current().tab() == StoreDetailState.Tab.REVIEW) {
                            var viewport = scroll.getViewport();
                            int bottom = Math.max(0, root.getHeight() - viewport.getHeight());
                            viewport.setViewPosition(new java.awt.Point(0, Math.min(bottom, body.getY())));
                        }
                    });
                });
            }
        });
    }

    private JComponent reviewTab(StoreDetailState s, ReviewStats stats) {
        JPanel layout = new JPanel(new BorderLayout(AppMetrics.SPACE_XL, 0));
        layout.setOpaque(false);
        JPanel summaryWrap = new JPanel(new BorderLayout());
        summaryWrap.setOpaque(false);
        summaryWrap.add(reviewSummary(stats), BorderLayout.NORTH);
        layout.add(summaryWrap, BorderLayout.WEST);
        JPanel listWrap = new JPanel(new BorderLayout());
        listWrap.setOpaque(false);
        listWrap.add(reviewList(s), BorderLayout.NORTH);
        layout.add(listWrap, BorderLayout.CENTER);
        return layout;
    }

    private JComponent reviewSummary(ReviewStats stats) {
        var p = theme.palette();
        var t = theme.type();
        CardPanel card = new CardPanel(new BorderLayout(), theme);
        JPanel col = column();
        JPanel box = new SubtleRow(null);
        box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG, AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        JLabel avg = label(stats.count() == 0 ? "-" : stats.averageLabel(), t.display().font(), p.text().primary());
        avg.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(avg);
        RatingStars stars = new RatingStars(RatingStars.Style.PLAIN, 20, 2, theme);
        stars.setRating(stats.average(), null);
        stars.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        box.add(stars);
        box.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        JLabel caption = label(stats.count() == 0 ? "아직 방문 리뷰가 없습니다" : "총 " + stats.count() + "개 방문 리뷰 평균",
                t.caption().font(), p.text().secondary());
        caption.setAlignmentX(Component.CENTER_ALIGNMENT);
        box.add(caption);
        col.add(aligned(box));
        col.add(Box.createVerticalStrut(AppMetrics.SPACE_XL));
        col.add(aligned(label("별점 분포", t.label().font(), p.text().primary())));
        col.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        long max = 1;
        for (int r = 1; r <= 5; r++) {
            max = Math.max(max, stats.countOf(r));
        }
        for (int r = 5; r >= 1; r--) {
            col.add(aligned(new DistributionRow(r, stats.countOf(r), max)));
            col.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        }
        col.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        RsisButton write = new RsisButton("이 매장에 리뷰 작성하기", RsisButton.Tone.PRIMARY, theme);
        write.addActionListener(e -> openReviewForm());
        JPanel writeWrap = new JPanel(new BorderLayout());
        writeWrap.setOpaque(false);
        writeWrap.add(write, BorderLayout.CENTER);
        col.add(aligned(writeWrap));
        col.add(Box.createVerticalStrut(AppMetrics.SPACE_XL));
        JPanel note = new InfoNote();
        note.setLayout(new BoxLayout(note, BoxLayout.Y_AXIS));
        note.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, 14, AppMetrics.SPACE_MD, 14));
        note.add(aligned(label("탈퇴 회원 리뷰 보존 정책", t.caption().font(), p.status().infoText())));
        note.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        WrappedLabel noteBody = new WrappedLabel().followWidth();
        noteBody.setText("작성자가 탈퇴해도 방문 기록은 지우지 않고 '탈퇴한 사용자'로 표시합니다.");
        noteBody.setFont(t.caption().font());
        noteBody.setLineHeight(t.caption().lineHeight() + 2);
        noteBody.setForeground(p.status().infoText());
        note.add(aligned(noteBody));
        col.add(aligned(note));
        card.add(col, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(REVIEW_SUMMARY_WIDTH, card.getPreferredSize().height));
        return card;
    }

    private JComponent reviewList(StoreDetailState s) {
        var p = theme.palette();
        var t = theme.type();
        CardPanel card = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        PageResult<Review> page = s.reviews().orElse(null);
        long total = page == null ? 0 : page.totalCount();

        JPanel head = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        head.setOpaque(false);
        JPanel title = row();
        title.add(label("방문 리뷰", t.heading().font(), p.text().primary()));
        title.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
        title.add(label(total + "건", t.label().font(), p.text().accent()));
        head.add(title, BorderLayout.WEST);
        JPanel sorts = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
        sorts.setOpaque(false);
        for (ReviewSort sort : ReviewSort.values()) {
            ToggleChip chip = new ToggleChip(sort.label(), theme);
            chip.setSelected(sort == s.reviewSort());
            chip.setEnabled(total > 0 && !s.reviewsBusy());
            chip.addActionListener(e -> {
                chip.setSelected(true);
                controller.changeReviewSort(sort);
            });
            sorts.add(chip);
        }
        head.add(sorts, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel list = column();
        if (page == null || page.items().isEmpty()) {
            list.add(aligned(emptyState("아직 리뷰가 없습니다", "로그인하면 이 음식점의 첫 방문 리뷰를 남길 수 있습니다.")));
        } else {
            for (Review r : page.items()) {
                list.add(aligned(new ReviewCard(r, theme)));
                list.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
            }
        }
        card.add(list, BorderLayout.CENTER);

        JPanel foot = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        foot.setOpaque(false);
        String status;
        if (s.reviewsBusy()) {
            status = "리뷰를 불러오는 중…";
        } else if (s.errorCode().isPresent()) {
            status = "리뷰를 불러오지 못했습니다. 다시 시도해 주세요.";
        } else if (page == null || page.isEmpty()) {
            status = "숨긴 리뷰는 목록과 평균에서 제외됩니다";
        } else {
            status = page.firstIndex() + "–" + page.lastIndex() + " / " + total + "건 표시 (숨긴 리뷰 제외)";
        }
        JLabel statusLabel = label(status, t.caption().font(),
                s.errorCode().isPresent() ? p.status().errorText() : p.text().secondary());
        foot.add(statusLabel, BorderLayout.WEST);
        if (s.errorCode().isPresent()) {
            var retry = new RsisButton("다시 시도", RsisButton.Tone.GHOST, theme);
            retry.addActionListener(event -> controller.retryReviews());
            foot.add(retry, BorderLayout.EAST);
        } else if (!s.reviewsBusy() && page != null && page.totalPages() > 1) {
            Pagination pagination = new Pagination(theme);
            pagination.setPage(page.request().page(), page.totalPages(), total);
            pagination.onPageSelected(controller::goToReviewPage);
            foot.add(pagination, BorderLayout.EAST);
        }
        card.add(foot, BorderLayout.SOUTH);
        return card;
    }

    // ---- 공통 조각 ----

    private JComponent emptyState(String title, String body) {
        StatePanel panel = new StatePanel(theme);
        panel.show(StatePanel.Kind.EMPTY, title, body, null, null);
        return panel;
    }

    private JComponent cardHeader(String title, JComponent trailing) {
        JPanel head = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        head.setOpaque(false);
        head.add(label(title, theme.type().heading().font(), theme.palette().text().primary()), BorderLayout.CENTER);
        if (trailing != null) {
            JPanel wrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            wrap.setOpaque(false);
            wrap.add(trailing);
            head.add(wrap, BorderLayout.EAST);
        }
        return head;
    }

    /** 두 열: 각 열은 위로 붙이고 남는 높이는 비워 둔다. */
    private static JComponent twoColumns(JComponent left, JComponent right, double leftWeight) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.NORTH;
        c.weighty = 1;
        c.gridx = 0;
        c.weightx = leftWeight;
        c.insets = new Insets(0, 0, 0, AppMetrics.SPACE_XL / 2);
        panel.add(new WeightedColumn(left), c);
        c.gridx = 1;
        c.weightx = 1 - leftWeight;
        c.insets = new Insets(0, AppMetrics.SPACE_XL / 2, 0, 0);
        panel.add(new WeightedColumn(right), c);
        return panel;
    }

    private static JPanel column() {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        return col;
    }

    /** 선호 폭을 0으로 알려 GridBag 열 폭이 무게(weightx)로만 나뉘게 하는 열 감싸개. */
    private static final class WeightedColumn extends JPanel {
        WeightedColumn(JComponent content) {
            super(new BorderLayout());
            setOpaque(false);
            add(content, BorderLayout.NORTH);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(0, super.getPreferredSize().height);
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, super.getPreferredSize().height);
        }
    }

    private static JPanel row() {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.X_AXIS));
        return row;
    }

    private static JLabel label(String text, java.awt.Font font, java.awt.Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font);
        l.setForeground(color);
        return l;
    }

    private static <T extends JComponent> T aligned(T c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        mapPanel.applyTheme(theme);
        var p = theme.palette();
        root.setBackground(p.surface().canvas());
        scroll.getViewport().setBackground(p.surface().canvas());
        context.setFont(theme.type().caption().font());
        context.setForeground(p.text().secondary());
        for (RsisButton b : List.of(back, bookmark, writeReview)) {
            b.applyTheme(theme);
        }
        bookmarkMessage.setFont(theme.type().caption().font());
        bookmarkMessage.setLineHeight(theme.type().caption().lineHeight());
        bookmarkMessage.setForeground(theme.palette().status().errorText());
        tabs.applyTheme(theme);
        if (rendered != null) {
            StoreDetailState s = rendered;
            rendered = null;
            if (active) {
                render(s);
            }
        }
    }

    /** 정보 행·요약 상자: {@code surface/subtle} 바탕, 반경 6. */
    private final class SubtleRow extends JPanel {
        SubtleRow(java.awt.LayoutManager layout) {
            super(layout);
            setOpaque(false);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_SM, theme.palette().surface().subtle(), null, 0, null);
            } finally {
                g2.dispose();
            }
        }
    }

    /** 출처 한 건: {@code surface/panel} + {@code border/subtle}, 반경 10. */
    private final class BorderedBox extends JPanel {
        BorderedBox() {
            setOpaque(false);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.surface().panel(), p.border().subtle(), 1f, null);
            } finally {
                g2.dispose();
            }
        }
    }

    /** 정책 안내 상자: {@code status/info-bg}, 반경 10. */
    private final class InfoNote extends JPanel {
        InfoNote() {
            setOpaque(false);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, theme.palette().status().infoBg(), null, 0, null);
            } finally {
                g2.dispose();
            }
        }
    }

    /** 별점 분포 한 줄: "5점" · 막대(바탕 {@code surface/subtle}, 채움 {@code rating/star}) · "20건". */
    private final class DistributionRow extends JLabel {
        private final int rating;
        private final long count;
        private final long max;

        DistributionRow(int rating, long count, long max) {
            this.rating = rating;
            this.count = count;
            this.max = max;
            getAccessibleContext().setAccessibleName(rating + "점 " + count + "건");
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(200, theme.type().caption().lineHeight() + AppMetrics.SPACE_XS);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                g2.setFont(theme.type().caption().font());
                var fm = g2.getFontMetrics();
                int baseline = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
                g2.setColor(p.text().secondary());
                g2.drawString(rating + "점", 0, baseline);
                String countText = count + "건";
                int countW = fm.stringWidth("000건");
                g2.drawString(countText, getWidth() - fm.stringWidth(countText), baseline);
                int barX = 36;
                int barW = getWidth() - barX - countW - AppMetrics.SPACE_SM;
                int barH = 8;
                int barY = (getHeight() - barH) / 2;
                Painting.control(g2, barX, barY, barW, barH, AppMetrics.RADIUS_PILL, p.surface().subtle(), null, 0, null);
                if (count > 0) {
                    float w = Math.max(barH, barW * (float) count / max);
                    Painting.control(g2, barX, barY, w, barH, AppMetrics.RADIUS_PILL, p.rating().star(), null, 0, null);
                }
            } finally {
                g2.dispose();
            }
        }
    }

    /** 뷰포트 폭을 따라가고 세로로만 스크롤되는 화면 루트. */
    private static final class ScrollableRoot extends JPanel implements Scrollable {
        ScrollableRoot() {
            setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
            return AppMetrics.SPACE_LG;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
            return Math.max(AppMetrics.SPACE_LG, visibleRect.height - AppMetrics.SPACE_3XL);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
