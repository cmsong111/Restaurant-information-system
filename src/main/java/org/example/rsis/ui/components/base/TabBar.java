package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntConsumer;

/**
 * Figma {@code Swing/TabBar}: 바탕 {@code surface/canvas}·테두리 {@code border/subtle}·반경 10·여백 4·간격 4,
 * 탭 높이 34·반경 6. 선택 탭은 {@code surface/panel} + 테두리 + {@code Elevation/Card}, 글자 {@code text/accent}.
 * ←·→·Home·End로 탭을 옮기고, 마우스로 누르면 바로 선택한다.
 */
public final class TabBar extends JComponent implements ThemeAware {

    /** Figma 탭 한 칸 최소 폭. */
    static final int TAB_MIN_WIDTH = 120;
    static final int TAB_HEIGHT = 34;
    static final int PADDING = 4;

    private final List<String> labels = new ArrayList<>();
    private int selected;
    private int hover = -1;
    private IntConsumer onSelect = i -> { };
    private AppTheme theme;

    public TabBar(List<String> labels, AppTheme theme) {
        this.labels.addAll(labels);
        setFocusable(true);
        setOpaque(false);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int i = indexAt(e.getX());
                if (i >= 0) {
                    requestFocusInWindow();
                    choose(i);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                setHover(indexAt(e.getX()));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                setHover(-1);
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        bind(KeyEvent.VK_LEFT, "prev", () -> choose(Math.max(0, selected - 1)));
        bind(KeyEvent.VK_RIGHT, "next", () -> choose(Math.min(this.labels.size() - 1, selected + 1)));
        bind(KeyEvent.VK_HOME, "first", () -> choose(0));
        bind(KeyEvent.VK_END, "last", () -> choose(this.labels.size() - 1));
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });
        applyTheme(theme);
        updateAccessibleName();
    }

    private void bind(int key, String name, Runnable action) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key, 0), name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    public void onSelect(IntConsumer listener) {
        this.onSelect = Objects.requireNonNull(listener);
    }

    public int selectedIndex() {
        return selected;
    }

    /** 프로그램에서 선택을 바꾼다. {@code onSelect}는 호출하지 않는다(상태 → 화면 반영 시 재진입 방지). */
    public void setSelectedIndex(int index) {
        if (index != selected && index >= 0 && index < labels.size()) {
            selected = index;
            updateAccessibleName();
            repaint();
        }
    }

    /** 탭 글자를 바꾼다(예: "리뷰 (28)"의 건수). */
    public void setLabel(int index, String label) {
        if (!labels.get(index).equals(label)) {
            labels.set(index, label);
            updateAccessibleName();
            revalidate();
            repaint();
        }
    }

    public List<String> labels() {
        return List.copyOf(labels);
    }

    /** 사용자가 고른 것처럼 선택하고 알린다. */
    public void choose(int index) {
        if (isEnabled() && index != selected && index >= 0 && index < labels.size()) {
            setSelectedIndex(index);
            onSelect.accept(index);
        }
    }

    private void setHover(int index) {
        if (hover != index) {
            hover = index;
            repaint();
        }
    }

    private int tabWidth() {
        int inner = getWidth() - 2 * AppMetrics.FOCUS_RING - 2 * PADDING - (labels.size() - 1) * PADDING;
        return Math.max(1, inner / Math.max(1, labels.size()));
    }

    private int indexAt(int x) {
        int start = AppMetrics.FOCUS_RING + PADDING;
        int w = tabWidth();
        for (int i = 0; i < labels.size(); i++) {
            int left = start + i * (w + PADDING);
            if (x >= left && x < left + w) {
                return i;
            }
        }
        return -1;
    }

    private void updateAccessibleName() {
        AccessibleContext ctx = getAccessibleContext();
        if (ctx != null) {
            ctx.setAccessibleName("탭: " + labels.get(selected) + " (" + (selected + 1) + "/" + labels.size() + ")");
        }
    }

    @Override
    public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override
                public AccessibleRole getAccessibleRole() {
                    return AccessibleRole.PAGE_TAB_LIST;
                }
            };
        }
        return accessibleContext;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().label().font());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int tab = TAB_MIN_WIDTH;
        for (String label : labels) {
            tab = Math.max(tab, fm.stringWidth(label) + 2 * AppMetrics.SPACE_LG);
        }
        int w = labels.size() * tab + (labels.size() - 1) * PADDING + 2 * PADDING;
        return new Dimension(w + 2 * AppMetrics.FOCUS_RING, TAB_HEIGHT + 2 * PADDING + 2 * AppMetrics.FOCUS_RING);
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            int ring = AppMetrics.FOCUS_RING;
            boolean focus = isFocusOwner();
            float w = getWidth() - 2f * ring;
            float h = getHeight() - 2f * ring;
            Painting.control(g2, ring, ring, w, h, AppMetrics.RADIUS_MD, p.surface().canvas(), p.border().subtle(), 1f, null);
            int tw = tabWidth();
            FontMetrics fm = g2.getFontMetrics(getFont());
            g2.setFont(getFont());
            for (int i = 0; i < labels.size(); i++) {
                int x = ring + PADDING + i * (tw + PADDING);
                int y = ring + PADDING;
                boolean on = i == selected;
                if (on) {
                    var shadow = theme.elevation().card();
                    g2.setColor(shadow.color());
                    g2.fill(new java.awt.geom.RoundRectangle2D.Float(x, y + shadow.offsetY(), tw, TAB_HEIGHT,
                            AppMetrics.RADIUS_SM * 2f, AppMetrics.RADIUS_SM * 2f));
                    Painting.control(g2, x, y, tw, TAB_HEIGHT, AppMetrics.RADIUS_SM, p.surface().panel(),
                            focus ? p.border().focus() : p.border().subtle(), focus ? 2f : 1f, focus ? theme.focusRing() : null);
                } else if (i == hover) {
                    Painting.control(g2, x, y, tw, TAB_HEIGHT, AppMetrics.RADIUS_SM, p.surface().subtle(), null, 0, null);
                }
                g2.setColor(on ? p.text().accent() : p.text().secondary());
                String text = Painting.ellipsize(labels.get(i), fm, tw - 2 * AppMetrics.SPACE_SM);
                g2.drawString(text, x + (tw - fm.stringWidth(text)) / 2f, y + (TAB_HEIGHT - fm.getHeight()) / 2f + fm.getAscent());
            }
        } finally {
            g2.dispose();
        }
    }
}
