package org.example.rsis.ui.screens.auth;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

final class AuthFieldBox extends JPanel implements ThemeAware {
    private final JTextField field;
    private AppTheme theme;
    private boolean invalid;

    AuthFieldBox(JTextField field) {
        super(new BorderLayout());
        this.field = field;
        setOpaque(false);
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder());
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.FOCUS_RING, AppMetrics.SPACE_MD,
                AppMetrics.FOCUS_RING, AppMetrics.SPACE_SM));
        add(field, BorderLayout.CENTER);
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { repaint(); }
            @Override public void focusLost(FocusEvent event) { repaint(); }
        });
    }

    void setInvalid(boolean invalid) {
        this.invalid = invalid;
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(0, AppMetrics.CONTROL + 2 * AppMetrics.FOCUS_RING);
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        field.setFont(theme.type().body().font());
        field.setForeground(theme.palette().text().primary());
        field.setCaretColor(theme.palette().text().primary());
        repaint();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Painting.smooth(graphics);
        try {
            var p = theme.palette();
            int ring = AppMetrics.FOCUS_RING;
            boolean focused = field.isFocusOwner();
            var border = invalid ? p.border().error() : focused ? p.border().focus() : p.border().control();
            Painting.control(g, ring, ring, getWidth() - 2f * ring, getHeight() - 2f * ring,
                    AppMetrics.RADIUS_MD, p.surface().panel(), border, focused || invalid ? 2f : 1f,
                    focused ? theme.focusRing() : null);
        } finally {
            g.dispose();
        }
    }
}
