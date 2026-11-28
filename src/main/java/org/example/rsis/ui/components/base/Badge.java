package org.example.rsis.ui.components.base;

import org.example.rsis.domain.store.Certification;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppPalette;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JLabel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Figma {@code Swing/StatusBadge}·{@code Widget/CertificationBadges}: 알약 모양, 6px 점 + Caption 글꼴.
 * 높이 26, 상하 5·좌우 10, 점과 글자 사이 6.
 */
public final class Badge extends JLabel implements ThemeAware {

    public enum Tone { SUCCESS, WARNING, ERROR, INFO, ACCENT }

    private static final int HEIGHT = 26;
    private static final int PAD_X = 10;
    private static final int DOT = 6;
    private static final int DOT_GAP = 6;

    private Tone tone;
    private AppTheme theme;

    public Badge(String label, Tone tone, AppTheme theme) {
        super(label);
        this.tone = tone;
        setOpaque(false);
        applyTheme(theme);
    }

    /** 인증 배지: 모범=성공, 착한가격=정보, 아동급식=경고, 부산맛집=강조(Figma {@code Widget/CertificationBadges}). */
    public static Badge forCertification(Certification certification, AppTheme theme) {
        Tone tone = switch (certification) {
            case EXEMPLARY -> Tone.SUCCESS;
            case GOOD_PRICE -> Tone.INFO;
            case KIDS_CARD -> Tone.WARNING;
            case BUSAN_FOOD -> Tone.ACCENT;
        };
        String label = certification == Certification.BUSAN_FOOD ? "부산맛집정보" : certification.label();
        return new Badge(label, tone, theme);
    }

    public Tone tone() {
        return tone;
    }

    /** 상태가 바뀌는 배지(검토 대기 → 연결 완료 등)에서 톤을 바꾼다. */
    public void setTone(Tone tone) {
        this.tone = tone;
        repaint();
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
        return new Dimension(PAD_X * 2 + DOT + DOT_GAP + fm.stringWidth(getText()), HEIGHT);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    Color[] colors() {
        AppPalette.Status s = theme.palette().status();
        return switch (tone) {
            case SUCCESS -> new Color[]{s.successBg(), s.successText()};
            case WARNING -> new Color[]{s.warningBg(), s.warningText()};
            case ERROR -> new Color[]{s.errorBg(), s.errorText()};
            case INFO -> new Color[]{s.infoBg(), s.infoText()};
            case ACCENT -> new Color[]{theme.palette().surface().selected(), theme.palette().text().accent()};
        };
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            Color[] c = colors();
            int y = (getHeight() - HEIGHT) / 2;
            int w = getPreferredSize().width;
            Painting.control(g2, 0, y, w, HEIGHT, AppMetrics.RADIUS_PILL, c[0], null, 0, null);
            g2.setColor(c[1]);
            g2.fillOval(PAD_X, y + (HEIGHT - DOT) / 2, DOT, DOT);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(getText(), PAD_X + DOT + DOT_GAP, y + (HEIGHT - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
