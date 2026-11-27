package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JToggleButton;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;

/**
 * Figma 23 인증 필터 칩: 높이 28 알약, Caption 글꼴. 선택 시 {@code surface/selected} + {@code border/selected} + 앞쪽 ✓,
 * 아니면 {@code surface/panel} + {@code border/subtle}. 켜고 끄는 필터에 쓴다(Space로 전환).
 */
public final class ToggleChip extends JToggleButton implements ThemeAware {

    private static final int HEIGHT = 28;
    private static final int PAD_X = 10;
    private static final int CHECK = 10;

    private AppTheme theme;

    public ToggleChip(String label, AppTheme theme) {
        super(label);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setOpaque(false);
        int ring = AppMetrics.FOCUS_RING;
        setBorder(BorderFactory.createEmptyBorder(ring, ring, ring, ring));
        getAccessibleContext().setAccessibleName(label + " 필터");
        applyTheme(theme);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().caption().font());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int ring = AppMetrics.FOCUS_RING;
        int w = PAD_X * 2 + fm.stringWidth(getText()) + (isSelected() ? CHECK + AppMetrics.SPACE_XS : 0);
        return new Dimension(w + 2 * ring, HEIGHT + 2 * ring);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    public void setSelected(boolean b) {
        if (b != isSelected()) {
            super.setSelected(b);
            revalidate();
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            int ring = AppMetrics.FOCUS_RING;
            float w = getWidth() - 2f * ring;
            float h = getHeight() - 2f * ring;
            boolean on = isSelected();
            boolean focus = Painting.hasKeyboardFocus(this);
            var fill = on ? p.surface().selected() : getModel().isRollover() ? p.surface().subtle() : p.surface().panel();
            var stroke = focus ? p.border().focus() : on ? p.border().selected() : p.border().subtle();
            Painting.control(g2, ring, ring, w, h, AppMetrics.RADIUS_PILL, fill, stroke, focus ? 2f : 1f,
                    focus ? theme.focusRing() : null);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            float x = ring + PAD_X;
            float cy = ring + h / 2f;
            if (on) {
                g2.setColor(p.text().accent());
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D check = new Path2D.Float();
                check.moveTo(x, cy);
                check.lineTo(x + CHECK * 0.38f, cy + CHECK * 0.35f);
                check.lineTo(x + CHECK, cy - CHECK * 0.4f);
                g2.draw(check);
                x += CHECK + AppMetrics.SPACE_XS;
            }
            g2.setColor(on ? p.text().primary() : p.text().secondary());
            g2.drawString(getText(), x, ring + (h - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
