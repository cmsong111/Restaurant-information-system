package org.example.rsis.ui.theme;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.UIManager;
import javax.swing.plaf.ComponentUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/**
 * 앱 전체 스크롤바: 화살표 버튼 없이 투명 트랙 위에 알약 모양 썸만 그린다.
 * Figma에 스크롤바 스펙이 없어 기존 토큰을 쓴다 — 평소 {@code border/control}, 마우스를 올리거나 끄는 중 {@code text/muted}.
 * 색은 그릴 때마다 {@link UIManager}에서 읽으므로 테마를 바꾸면 다시 그리기만으로 반영된다.
 */
public final class RsisScrollBarUI extends BasicScrollBarUI {

    static final String THUMB_KEY = "ScrollBar.thumb";
    static final String THUMB_ACTIVE_KEY = "ScrollBar.thumbDarkShadow";

    /** {@link UIManager}가 스크롤바마다 호출한다. */
    public static ComponentUI createUI(JComponent c) {
        return new RsisScrollBarUI();
    }

    @Override
    protected void installDefaults() {
        super.installDefaults();
        scrollbar.setOpaque(false);
        scrollBarWidth = AppMetrics.SCROLLBAR;
        minimumThumbSize = new Dimension(AppMetrics.SCROLLBAR, AppMetrics.SPACE_2XL);
    }

    @Override
    protected JButton createDecreaseButton(int orientation) {
        return noButton();
    }

    @Override
    protected JButton createIncreaseButton(int orientation) {
        return noButton();
    }

    private static JButton noButton() {
        JButton b = new JButton();
        b.setPreferredSize(new Dimension(0, 0));
        b.setMinimumSize(new Dimension(0, 0));
        b.setMaximumSize(new Dimension(0, 0));
        b.setFocusable(false);
        return b;
    }

    @Override
    protected void paintTrack(Graphics g, JComponent c, Rectangle trackBounds) {
        // 투명 트랙: 뒤 패널 색이 그대로 보인다.
    }

    @Override
    protected void paintThumb(Graphics g, JComponent c, Rectangle r) {
        if (r.isEmpty() || !scrollbar.isEnabled()) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int inset = AppMetrics.SCROLLBAR_INSET;
            float x = r.x + inset;
            float y = r.y + inset;
            float w = r.width - 2f * inset;
            float h = r.height - 2f * inset;
            float arc = Math.min(w, h);
            boolean active = isDragging || isThumbRollover();
            Color color = UIManager.getColor(active ? THUMB_ACTIVE_KEY : THUMB_KEY);
            g2.setColor(color != null ? color : Color.GRAY);
            g2.fill(new RoundRectangle2D.Float(x, y, w, h, arc, arc));
        } finally {
            g2.dispose();
        }
    }
}
