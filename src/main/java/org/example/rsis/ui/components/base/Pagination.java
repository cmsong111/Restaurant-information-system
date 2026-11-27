package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Figma {@code Swing/Pagination}: [이전] [번호 최대 5개] [다음] + "총 N건 · p/P 페이지".
 * 버튼 높이 32, 모서리 sm, 좌우 10, 간격 6. 현재 페이지는 {@code action/primary}, 갈 수 없는 이전/다음은 disabled.
 */
public final class Pagination extends JPanel implements ThemeAware {

    static final int WINDOW = 5;

    private final JLabel summary = new JLabel();
    private IntConsumer onPage = p -> { };
    private AppTheme theme;
    private int page = 1;
    private int totalPages = 1;
    private long totalCount;

    public Pagination(AppTheme theme) {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.X_AXIS));
        this.theme = theme;
        rebuild();
    }

    public void onPageSelected(IntConsumer listener) {
        this.onPage = listener;
    }

    public void setPage(int page, int totalPages, long totalCount) {
        this.page = Math.max(1, Math.min(page, Math.max(1, totalPages)));
        this.totalPages = Math.max(1, totalPages);
        this.totalCount = totalCount;
        rebuild();
    }

    /** 현재 페이지를 가운데 두는 최대 5개 번호(1부터). */
    static List<Integer> window(int page, int totalPages) {
        int start = Math.max(1, Math.min(page - WINDOW / 2, totalPages - WINDOW + 1));
        int end = Math.min(totalPages, start + WINDOW - 1);
        List<Integer> pages = new ArrayList<>();
        for (int i = start; i <= end; i++) {
            pages.add(i);
        }
        return pages;
    }

    private void rebuild() {
        removeAll();
        add(pageButton("이전", page - 1, page > 1, false));
        for (int n : window(page, totalPages)) {
            add(Box.createHorizontalStrut(6));
            add(pageButton(String.valueOf(n), n, true, n == page));
        }
        add(Box.createHorizontalStrut(6));
        add(pageButton("다음", page + 1, page < totalPages, false));
        add(Box.createHorizontalStrut(AppMetrics.SPACE_MD));
        summary.setText("총 " + String.format("%,d", totalCount) + "건 · " + page + "/" + totalPages + " 페이지");
        summary.setFont(theme.type().caption().font());
        summary.setForeground(theme.palette().text().muted());
        add(summary);
        revalidate();
        repaint();
    }

    private JButton pageButton(String label, int target, boolean enabled, boolean current) {
        PageButton b = new PageButton(label, current);
        b.setEnabled(enabled && !current);
        b.getAccessibleContext().setAccessibleName(label + " 페이지" + (current ? " (현재)" : ""));
        b.addActionListener(e -> onPage.accept(target));
        return b;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        rebuild();
    }

    private final class PageButton extends JButton {
        private static final int PAD = 10;
        private final boolean current;

        PageButton(String label, boolean current) {
            super(label);
            this.current = current;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder());
            setFont(theme.type().label().font());
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(Math.max(fm.stringWidth(getText()) + 2 * PAD, 28), AppMetrics.CONTROL_SMALL);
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
                boolean focus = Painting.hasKeyboardFocus(this);
                var fill = current ? p.action().primary()
                        : !isEnabled() ? p.surface().disabled()
                        : getModel().isRollover() ? p.surface().selected() : p.surface().panel();
                var stroke = focus ? p.border().focus() : current ? p.action().primary() : p.border().subtle();
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_SM, fill, stroke, focus ? 2f : 1f, null);
                g2.setFont(getFont());
                g2.setColor(current ? p.text().inverse() : isEnabled() ? p.text().primary() : p.text().muted());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2f,
                        (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
            } finally {
                g2.dispose();
            }
        }
    }
}
