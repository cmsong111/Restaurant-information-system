package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppPalette;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.KeyStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;

/**
 * Figma {@code Swing/Button}: 높이 40, 모서리 md, 좌우 16, Label 글꼴.
 * Primary·Secondary·Danger·Ghost 톤 × Default·Hover·Focus·Disabled 상태. 포커스 링이 보이도록 바깥 3px 여백을 둔다.
 */
public final class RsisButton extends JButton implements ThemeAware {

    public enum Tone { PRIMARY, SECONDARY, DANGER, DANGER_SOFT, GHOST }

    private final Tone tone;
    private final boolean compact;
    private AppTheme theme;

    public RsisButton(String label, Tone tone, AppTheme theme) {
        this(label, tone, theme, false);
    }

    public RsisButton(String label, Tone tone, AppTheme theme, boolean compact) {
        super(label);
        this.tone = tone;
        this.compact = compact;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setOpaque(false);
        int ring = AppMetrics.FOCUS_RING;
        setBorder(BorderFactory.createEmptyBorder(ring, ring, ring, ring));
        getAccessibleContext().setAccessibleName(label);
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "activate");
        getActionMap().put("activate", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isEnabled()) {
                    doClick();
                }
            }
        });
        applyTheme(theme);
    }

    public Tone tone() {
        return tone;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(compact ? theme.type().caption().font() : theme.type().label().font());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int ring = AppMetrics.FOCUS_RING;
        int width = fm.stringWidth(getText()) + 2 * horizontalPadding();
        int height = compact ? AppMetrics.CONTROL_SMALL : AppMetrics.CONTROL;
        return new Dimension(width + 2 * ring, height + 2 * ring);
    }

    private int horizontalPadding() {
        return compact ? AppMetrics.SPACE_SM : AppMetrics.SPACE_LG;
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    /** 현재 상태에 맞는 채우기·테두리·글자색. 테스트에서 상태별 토큰을 확인할 때도 쓴다. */
    Style style() {
        AppPalette p = theme.palette();
        boolean hover = getModel().isRollover() || getModel().isPressed();
        boolean focus = Painting.hasKeyboardFocus(this);
        if (!isEnabled()) {
            return new Style(p.surface().disabled(), p.border().subtle(), 1f, p.text().muted(), null);
        }
        Color ring = focus ? theme.focusRing() : null;
        return switch (tone) {
            case PRIMARY -> new Style(hover ? p.action().hover() : p.action().primary(),
                    focus ? p.border().focus() : null, focus ? 2f : 0f, p.text().inverse(), ring);
            case SECONDARY -> new Style(hover ? p.surface().selected() : p.surface().panel(),
                    focus ? p.border().focus() : p.border().control(), focus ? 2f : 1f, p.text().primary(), ring);
            case DANGER -> new Style(hover ? p.action().dangerHover() : p.action().danger(),
                    focus ? p.border().error() : null, focus ? 2f : 0f, p.text().inverse(), ring);
            case DANGER_SOFT -> new Style(hover ? p.action().danger() : p.status().errorBg(),
                    p.border().error(), focus ? 2f : 1f, hover ? p.text().inverse() : p.status().errorText(), ring);
            case GHOST -> new Style(hover ? p.surface().selected() : null,
                    focus ? p.border().focus() : null, focus ? 2f : 0f, p.text().accent(), ring);
        };
    }

    record Style(Color fill, Color stroke, float strokeWidth, Color text, Color ring) { }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            int ring = AppMetrics.FOCUS_RING;
            float w = getWidth() - 2f * ring;
            float h = getHeight() - 2f * ring;
            Style s = style();
            Painting.control(g2, ring, ring, w, h, AppMetrics.RADIUS_MD, s.fill(), s.stroke(), s.strokeWidth(), s.ring());
            g2.setFont(getFont());
            g2.setColor(s.text());
            FontMetrics fm = g2.getFontMetrics();
            FontMetrics layout = getFontMetrics(getFont());
            String text = Painting.ellipsize(getText(), layout, (int) w - 2 * horizontalPadding());
            float tx = ring + (w - fm.stringWidth(text)) / 2f;
            float ty = ring + (h - fm.getHeight()) / 2f + fm.getAscent();
            g2.drawString(text, tx, ty);
        } finally {
            g2.dispose();
        }
    }
}
