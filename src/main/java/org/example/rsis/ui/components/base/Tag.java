package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JLabel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * 점 없는 작은 알약 태그(Figma {@code MenuItemCard}의 "대표 메뉴", 상세 정보 행의 "관리자 수정 보호" 등):
 * Caption 글꼴, 위아래 2·좌우 8 여백. 상태 점이 있는 표시는 {@link Badge}를 쓴다.
 */
public final class Tag extends JLabel implements ThemeAware {

    public enum Tone { PRIMARY, ACCENT, SUCCESS, WARNING, ERROR, INFO, NEUTRAL }

    private static final int PAD_Y = 2;

    private final Tone tone;
    private AppTheme theme;

    public Tag(String label, Tone tone, AppTheme theme) {
        super(label);
        this.tone = tone;
        setOpaque(false);
        applyTheme(theme);
    }

    public Tone tone() {
        return tone;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().caption().font());
        revalidate();
        repaint();
    }

    private Color[] colors() {
        var p = theme.palette();
        var s = p.status();
        return switch (tone) {
            case PRIMARY -> new Color[] {p.action().primary(), p.text().inverse()};
            case ACCENT -> new Color[] {p.surface().selected(), p.text().accent()};
            case SUCCESS -> new Color[] {s.successBg(), s.successText()};
            case WARNING -> new Color[] {s.warningBg(), s.warningText()};
            case ERROR -> new Color[] {s.errorBg(), s.errorText()};
            case INFO -> new Color[] {s.infoBg(), s.infoText()};
            case NEUTRAL -> new Color[] {p.surface().subtle(), p.text().secondary()};
        };
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        return new Dimension(fm.stringWidth(getText()) + 2 * AppMetrics.SPACE_SM,
                theme.type().caption().lineHeight() + 2 * PAD_Y);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            Color[] c = colors();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_PILL, c[0], null, 0, null);
            g2.setFont(getFont());
            g2.setColor(c[1]);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(getText(), AppMetrics.SPACE_SM, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
