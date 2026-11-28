package org.example.rsis.ui.components.widget;

import org.example.rsis.application.port.media.ImageService;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.ListCellRenderer;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.event.ChangeListener;
import java.awt.Component;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.HierarchyEvent;
import java.awt.event.HierarchyListener;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Figma {@code Widget/RestaurantRow}을 그리는 고정 행 높이 {@link JList}.
 * 행은 높이 72(+행 간격 4), 모서리 md, 좌우 12, 간격 12로 [업종 타일 44 | 이름·주소 | 업종 | 꺾쇠]를 그린다.
 * 상태: Default(panel) · Hover(subtle) · Focus(테두리 focus 2) · Selected(selected, 테두리 selected).
 *
 * <p>렌더러는 {@link StoreSummary}의 준비된 값만 그리고 I/O를 하지 않는다. Enter·더블클릭은 {@code onOpen}으로 알린다.
 */
public final class RestaurantList extends JList<StoreSummary> implements ThemeAware {

    static final int ROW_GAP = AppMetrics.SPACE_XS;
    private static final int TILE = 44;
    private static final int IMAGE_PIXELS = TILE * 2;

    private final DefaultListModel<StoreSummary> model = new DefaultListModel<>();
    private final ImageService images;
    private final Map<String, Subscription> visibleImages = new HashMap<>();
    private final ChangeListener viewportListener = event -> scheduleImageRefresh();
    private final HierarchyListener visibilityListener = event -> {
        if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
            scheduleImageRefresh();
        }
    };
    private JViewport viewport;
    private boolean refreshScheduled;
    private Consumer<StoreSummary> onOpen = s -> { };
    private boolean openOnClick;
    private AppTheme theme;
    private int hoverIndex = -1;

    public RestaurantList(AppTheme theme) {
        this(theme, ImageService.NONE);
    }

    public RestaurantList(AppTheme theme, ImageService images) {
        this.theme = theme;
        this.images = images;
        setModel(model);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFixedCellHeight(AppMetrics.STORE_ROW + ROW_GAP);
        setCellRenderer(new RowRenderer());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder());
        getAccessibleContext().setAccessibleName("음식점 검색 결과");

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int index = locationToIndex(e.getPoint());
                int hit = index >= 0 && getCellBounds(index, index).contains(e.getPoint()) ? index : -1;
                if (hit != hoverIndex) {
                    hoverIndex = hit;
                    repaint();
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hoverIndex = -1;
                repaint();
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                int index = locationToIndex(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == (openOnClick ? 1 : 2)
                        && index >= 0 && getCellBounds(index, index).contains(e.getPoint())) {
                    onOpen.accept(model.get(index));
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (getSelectedValue() != null) {
                    onOpen.accept(getSelectedValue());
                }
            }
        });
    }

    public void onOpen(Consumer<StoreSummary> listener) {
        this.onOpen = listener;
    }

    /** 즐겨찾기처럼 선택보다 상세 열기가 주 동작인 목록에서 사용한다. */
    public void openOnClick() {
        openOnClick = true;
    }

    /** 행 목록을 한 번에 바꾼다(EDT). 같은 내용이면 아무것도 하지 않는다. */
    public void setItems(List<StoreSummary> items) {
        List<StoreSummary> current = java.util.Collections.list(model.elements());
        if (current.equals(items)) {
            return;
        }
        model.clear();
        model.addAll(items);
        hoverIndex = -1;
        scheduleImageRefresh();
    }

    /** 화면이 열려 있을 때만 뷰포트를 구독한다. 렌더러는 조회 요청을 만들지 않는다. */
    public void startImages(JViewport viewport) {
        this.viewport = viewport;
        viewport.addChangeListener(viewportListener);
        addHierarchyListener(visibilityListener);
        scheduleImageRefresh();
    }

    public void stopImages() {
        if (viewport != null) {
            viewport.removeChangeListener(viewportListener);
            viewport = null;
            removeHierarchyListener(visibilityListener);
        }
        visibleImages.values().forEach(Subscription::close);
        visibleImages.clear();
    }

    private void scheduleImageRefresh() {
        if (viewport == null || refreshScheduled) {
            return;
        }
        refreshScheduled = true;
        SwingUtilities.invokeLater(() -> {
            refreshScheduled = false;
            if (viewport != null) {
                refreshVisibleImages();
            }
        });
    }

    private void refreshVisibleImages() {
        Set<String> urls = new LinkedHashSet<>();
        int first = isShowing() ? getFirstVisibleIndex() : -1;
        int last = getLastVisibleIndex();
        for (int row = first; row >= 0 && row <= last; row++) {
            model.get(row).imageUrl().ifPresent(urls::add);
        }
        visibleImages.entrySet().removeIf(entry -> {
            if (urls.contains(entry.getKey())) {
                return false;
            }
            entry.getValue().close();
            return true;
        });
        urls.forEach(url -> visibleImages.computeIfAbsent(url,
                key -> images.loadAsync(key, IMAGE_PIXELS, IMAGE_PIXELS, ImageService.Priority.VISIBLE, result -> {
                    if (result.isPresent()) {
                        repaintImageRows(key);
                    }
                })));
    }

    private void repaintImageRows(String url) {
        int first = isShowing() && viewport != null ? getFirstVisibleIndex() : -1;
        int last = getLastVisibleIndex();
        for (int row = first; row >= 0 && row <= last; row++) {
            if (model.get(row).imageUrl().filter(url::equals).isPresent()) {
                repaint(getCellBounds(row, row));
            }
        }
    }

    /** 해당 ID의 행을 선택한다. 없으면 선택을 지운다. */
    public void selectStore(Long storeId) {
        for (int i = 0; i < model.size(); i++) {
            if (storeId != null && model.get(i).id() == storeId) {
                if (getSelectedIndex() != i) {
                    setSelectedIndex(i);
                    ensureIndexIsVisible(i);
                }
                return;
            }
        }
        clearSelection();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        repaint();
    }

    /** 행 한 장. 접근 이름은 "이름, 주소, 업종"으로 화면 낭독기에 전달된다. */
    private final class RowRenderer extends JLabel implements ListCellRenderer<StoreSummary> {
        private StoreSummary value;
        private boolean selected;
        private boolean focused;
        private boolean hovered;

        RowRenderer() {
            setOpaque(false);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends StoreSummary> list, StoreSummary value,
                                                      int index, boolean isSelected, boolean cellHasFocus) {
            this.value = value;
            this.selected = isSelected;
            this.focused = cellHasFocus && list.isFocusOwner();
            this.hovered = index == hoverIndex;
            setText(value.name());
            getAccessibleContext().setAccessibleName(
                    value.name() + ", " + value.addressLine() + ", " + value.category().label());
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                var t = theme.type();
                int w = getWidth();
                int h = AppMetrics.STORE_ROW;
                var fill = selected ? p.surface().selected() : hovered ? p.surface().subtle() : p.surface().panel();
                var stroke = focused ? p.border().focus() : selected ? p.border().selected() : p.border().subtle();
                Painting.control(g2, 0, 0, w, h, AppMetrics.RADIUS_MD, fill, stroke, focused ? 2f : 1f, null);

                int x = AppMetrics.SPACE_MD;
                int tileY = (h - TILE) / 2;
                Painting.control(g2, x, tileY, TILE, TILE, AppMetrics.RADIUS_MD, p.action().soft(), null, 0, null);
                var thumbnail = value.imageUrl().flatMap(url -> images.getCachedSync(url, IMAGE_PIXELS, IMAGE_PIXELS));
                if (thumbnail.isPresent()) {
                    var clip = g2.getClip();
                    g2.clip(new RoundRectangle2D.Double(x, tileY, TILE, TILE,
                            2.0 * AppMetrics.RADIUS_MD, 2.0 * AppMetrics.RADIUS_MD));
                    g2.drawImage(thumbnail.get(), x, tileY, TILE, TILE, null);
                    g2.setClip(clip);
                } else {
                    AppIcons.icon(AppIcons.Glyph.STORE, 22, p.text().secondary()).paintIcon(this, g2, x + 11, tileY + 11);
                }
                x += TILE + AppMetrics.SPACE_MD;

                int chevronX = w - AppMetrics.SPACE_MD - 16;
                AppIcons.icon(AppIcons.Glyph.CHEVRON_RIGHT, 16, p.text().secondary()).paintIcon(this, g2, chevronX, (h - 16) / 2);

                g2.setFont(t.caption().font());
                FontMetrics caption = g2.getFontMetrics();
                String category = value.category().label();
                int categoryX = chevronX - AppMetrics.SPACE_MD - caption.stringWidth(category);
                g2.setColor(p.text().secondary());
                g2.drawString(category, categoryX, (h - caption.getHeight()) / 2f + caption.getAscent());

                int textWidth = categoryX - AppMetrics.SPACE_MD - x;
                int blockHeight = t.subheading().lineHeight() + AppMetrics.SPACE_XS + t.caption().lineHeight();
                int top = (h - blockHeight) / 2;
                g2.setFont(t.subheading().font());
                FontMetrics name = g2.getFontMetrics();
                g2.setColor(p.text().primary());
                g2.drawString(Painting.ellipsize(value.name(), name, textWidth), x,
                        top + (t.subheading().lineHeight() - name.getHeight()) / 2f + name.getAscent());
                g2.setFont(t.caption().font());
                g2.setColor(p.text().secondary());
                int addressTop = top + t.subheading().lineHeight() + AppMetrics.SPACE_XS;
                g2.drawString(Painting.ellipsize(value.addressLine(), caption, textWidth), x,
                        addressTop + (t.caption().lineHeight() - caption.getHeight()) / 2f + caption.getAscent());
            } finally {
                g2.dispose();
            }
        }
    }
}
