package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JCheckBox;
import java.awt.BasicStroke;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;

/**
 * Figma {@code Swing/Checkbox}: 18px 상자, 모서리 sm, 테두리 1.5, 글자와 간격 8, Body 글꼴.
 * Unchecked(panel·control) · Checked(primary·focus, 흰 체크 1.5) · Focus(테두리 2 + 링) · Disabled(disabled·subtle, 글자 muted).
 */
public final class RsisCheckBox extends JCheckBox implements ThemeAware {

    private static final int BOX = 18;
    private AppTheme theme;

    public RsisCheckBox(String label, AppTheme theme) {
        super(label);
        setOpaque(false);
        setFocusPainted(false);
        setIconTextGap(AppMetrics.SPACE_SM);
        int ring = AppMetrics.FOCUS_RING;
        setBorder(BorderFactory.createEmptyBorder(ring, ring, ring, ring));
        setIcon(new BoxIcon());
        getAccessibleContext().setAccessibleName(label);
        applyTheme(theme);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().body().font());
        setForeground(theme.palette().text().primary());
        repaint();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        if (theme != null) {
            setForeground(enabled ? theme.palette().text().primary() : theme.palette().text().muted());
        }
    }

    private final class BoxIcon implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                boolean checked = isSelected();
                boolean focus = Painting.hasKeyboardFocus(RsisCheckBox.this);
                var fill = !isEnabled() ? p.surface().disabled() : checked ? p.action().primary() : p.surface().panel();
                var stroke = !isEnabled() ? p.border().subtle() : checked || focus ? p.border().focus() : p.border().control();
                Painting.control(g2, x, y, BOX, BOX, AppMetrics.RADIUS_SM, fill, stroke, focus ? 2f : 1.5f,
                        focus ? theme.focusRing() : null);
                if (checked) {
                    g2.setColor(p.text().inverse());
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D check = new Path2D.Float();
                    check.moveTo(x + 5, y + 9.5);
                    check.lineTo(x + 8, y + 12.5);
                    check.lineTo(x + 13, y + 6.5);
                    g2.draw(check);
                }
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return BOX;
        }

        @Override
        public int getIconHeight() {
            return BOX;
        }
    }
}
