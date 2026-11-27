package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LayoutManager;

/**
 * Figma 화면의 흰 카드 영역(검색·필터, 검색 결과, 선택 음식점): 채우기 {@code surface/panel},
 * 테두리 {@code border/subtle} 1, 모서리 lg, 안쪽 여백 기본 20(상하좌우).
 */
public class CardPanel extends JPanel implements ThemeAware {

    /** Figma 카드 안쪽 여백(목록·필터 카드 공통 19~21 → 20). */
    public static final int PADDING = AppMetrics.SPACE_LG + AppMetrics.SPACE_XS;

    private AppTheme theme;

    public CardPanel(LayoutManager layout, AppTheme theme) {
        super(layout);
        this.theme = theme;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(PADDING, PADDING, PADDING, PADDING));
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_LG,
                    p.surface().panel(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }
}
