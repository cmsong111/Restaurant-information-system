package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JComponent;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Figma 30 초기 로딩 스켈레톤: 음식점 행과 같은 고정 높이 자리 표시 행. 첫 조회에만 쓰고, 재조회는 이전 목록을 유지한다.
 * 자리 표시 블록은 {@code surface/disabled}, 행 테두리는 {@code border/subtle}.
 */
public final class SkeletonList extends JComponent implements ThemeAware {

    private static final int ROWS = 4;
    private AppTheme theme;

    public SkeletonList(AppTheme theme) {
        this.theme = theme;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(360, ROWS * (AppMetrics.STORE_ROW + RestaurantList.ROW_GAP));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            var block = p.surface().disabled();
            int w = getWidth();
            for (int i = 0; i < ROWS; i++) {
                int y = i * (AppMetrics.STORE_ROW + RestaurantList.ROW_GAP);
                Painting.control(g2, 0, y, w, AppMetrics.STORE_ROW, AppMetrics.RADIUS_MD, p.surface().subtle(), p.border().subtle(), 1f, null);
                int x = AppMetrics.SPACE_MD;
                Painting.control(g2, x, y + 14, 44, 44, AppMetrics.RADIUS_MD, block, null, 0, null);
                int textX = x + 44 + AppMetrics.SPACE_MD;
                int textW = Math.max(40, w - textX - 120);
                Painting.control(g2, textX, y + 20, textW * 0.55f, 12, AppMetrics.RADIUS_SM, block, null, 0, null);
                Painting.control(g2, textX, y + 42, textW * (i % 2 == 0 ? 0.85f : 0.7f), 10, AppMetrics.RADIUS_SM, block, null, 0, null);
                Painting.control(g2, w - 80, y + 28, 54, 16, AppMetrics.RADIUS_PILL, block, null, 0, null);
            }
        } finally {
            g2.dispose();
        }
    }
}
