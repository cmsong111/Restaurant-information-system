package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Figma 23 "갱신 중(isRefreshing)" 막대: {@code status/info-bg} 바탕, {@code status/info-text} 테두리·글자,
 * 왼쪽 작은 진행 막대. 새 조건을 조회하는 동안 이전 결과 위에 띄운다. 보일 때만 EDT 타이머로 진행 막대를 움직인다.
 */
public final class RefreshBanner extends JComponent implements ThemeAware {

    private static final int HEIGHT = 34;
    private static final int TRACK = 110;

    private final Timer timer;
    private AppTheme theme;
    private String message = "";
    private float phase;

    public RefreshBanner(AppTheme theme) {
        this.theme = theme;
        timer = new Timer(40, e -> {
            phase = (phase + 0.035f) % 1f;
            repaint(0, 0, AppMetrics.SPACE_LG + TRACK + 1, getHeight());
        });
        setVisible(false);
    }

    /** 메시지를 바꾸고 보인다. null이면 숨긴다. */
    public void setMessage(String text) {
        boolean show = text != null;
        message = show ? text : "";
        if (show && !timer.isRunning()) {
            timer.start();
        } else if (!show) {
            timer.stop();
        }
        setVisible(show);
        repaint();
    }

    /** 화면을 떠날 때 타이머를 멈춘다. */
    public void stop() {
        timer.stop();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(200, HEIGHT);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var s = theme.palette().status();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_SM, s.infoBg(), s.infoText(), 1f, null);
            int x = AppMetrics.SPACE_LG;
            int y = getHeight() / 2 - 2;
            Painting.control(g2, x, y, TRACK, 4, AppMetrics.RADIUS_PILL, theme.palette().surface().panel(), null, 0, null);
            int bar = TRACK / 2;
            int offset = (int) (phase * (TRACK + bar)) - bar;
            int start = Math.max(0, offset);
            int end = Math.min(TRACK, offset + bar);
            if (end > start) {
                Painting.control(g2, x + start, y, end - start, 4, AppMetrics.RADIUS_PILL, s.infoText(), null, 0, null);
            }
            g2.setFont(theme.type().caption().font());
            g2.setColor(s.infoText());
            FontMetrics fm = g2.getFontMetrics();
            int textX = x + TRACK + AppMetrics.SPACE_MD;
            g2.drawString(Painting.ellipsize(message, getFontMetrics(g2.getFont()), getWidth() - textX - AppMetrics.SPACE_LG),
                    textX, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }
}
