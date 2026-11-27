package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.JLabel;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.util.Locale;

/**
 * Figma {@code Widget/RatingStars} Display: 별 5개(16px)를 {@code rating/star}로 채우고, 빈 별은 {@code text/secondary} 선.
 * 소수 별점은 별 일부만 채운다. {@link Style#PILL}은 {@code rating/star-bg} 알약(여백 4·10·4·8, 간격 6)에 글자를 붙인다.
 */
public final class RatingStars extends JLabel implements ThemeAware {

    public enum Style {
        /** 별만(리뷰 카드). */
        PLAIN,
        /** 별 + 오른쪽 글자, 바탕 없음(리뷰 카드의 "5.0"). */
        WITH_LABEL,
        /** 바탕 알약 + 별 + 글자(상세 머리말의 "4.7 (28개 리뷰)"). */
        PILL
    }

    private final Style style;
    private final int starSize;
    private final int starGap;
    private double rating;
    private String label = "";
    private AppTheme theme;

    public RatingStars(Style style, int starSize, int starGap, AppTheme theme) {
        this.style = style;
        this.starSize = starSize;
        this.starGap = starGap;
        setOpaque(false);
        applyTheme(theme);
    }

    /** @param label {@link Style#PLAIN}이면 무시 */
    public void setRating(double rating, String label) {
        this.rating = Math.max(0, Math.min(5, rating));
        this.label = label == null ? "" : label;
        getAccessibleContext().setAccessibleName("별점 " + String.format(Locale.ROOT, "%.1f", this.rating) + " / 5");
        revalidate();
        repaint();
    }

    public double rating() {
        return rating;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().label().font());
        revalidate();
        repaint();
    }

    private int starsWidth() {
        return 5 * starSize + 4 * starGap;
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int text = style == Style.PLAIN || label.isEmpty() ? 0 : AppMetrics.NAV_GAP + fm.stringWidth(label);
        int h = Math.max(starSize, theme.type().label().lineHeight());
        if (style == Style.PILL) {
            return new Dimension(AppMetrics.SPACE_SM + starsWidth() + text + 10, h + 2 * AppMetrics.SPACE_XS);
        }
        return new Dimension(starsWidth() + text, h);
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
            int x = 0;
            if (style == Style.PILL) {
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.rating().starBg(), null, 0, null);
                x = AppMetrics.SPACE_SM;
            }
            int y = (getHeight() - starSize) / 2;
            for (int i = 0; i < 5; i++) {
                Shape star = star(x + i * (starSize + starGap), y, starSize);
                double fill = Math.max(0, Math.min(1, rating - i));
                if (fill > 0) {
                    Graphics2D clip = (Graphics2D) g2.create();
                    clip.clipRect(x + i * (starSize + starGap), y, (int) Math.round(starSize * fill), starSize);
                    clip.setColor(p.rating().star());
                    clip.fill(star);
                    clip.dispose();
                }
                g2.setStroke(new BasicStroke(starSize / 13f * 1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(fill >= 1 ? p.rating().star() : p.text().secondary());
                if (fill > 0 && fill < 1) {
                    g2.setColor(p.rating().star());
                }
                g2.draw(star);
            }
            if (style != Style.PLAIN && !label.isEmpty()) {
                g2.setFont(getFont());
                g2.setColor(p.text().primary());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(label, x + starsWidth() + AppMetrics.NAV_GAP, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
            }
        } finally {
            g2.dispose();
        }
    }

    /** 16px 칸 안쪽 13px 크기의 다섯 꼭짓점 별(Figma 벡터 13×13). */
    static Shape star(double x, double y, double size) {
        double inset = size * 1.5 / 16;
        double cx = x + size / 2;
        double cy = y + size / 2 + size * 0.03;
        double outer = (size - 2 * inset) / 2 * 1.05;
        double inner = outer * 0.48;
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double r = i % 2 == 0 ? outer : inner;
            double a = -Math.PI / 2 + i * Math.PI / 5;
            double px = cx + r * Math.cos(a);
            double py = cy + r * Math.sin(a);
            if (i == 0) {
                path.moveTo(px, py);
            } else {
                path.lineTo(px, py);
            }
        }
        path.closePath();
        return path;
    }
}
