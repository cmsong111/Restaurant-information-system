package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * Figma {@code Swing/SearchField}: 높이 40, 모서리 md, 왼쪽 12, 검색 아이콘 20 + 간격 8, Body 글꼴.
 * Default(테두리 control 1) · Focus(테두리 focus 2) · Filled(글자 primary) · Disabled(채우기 disabled).
 * 비어 있으면 안내 문구를 {@code text/secondary}로 그린다.
 */
public final class SearchField extends JPanel implements ThemeAware {

    private final String placeholder;
    private final JLabel icon = new JLabel();
    private final JTextField field;
    private AppTheme theme;

    public SearchField(String placeholder, AppTheme theme) {
        super(new BorderLayout(AppMetrics.SPACE_SM, 0));
        this.placeholder = placeholder;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, AppMetrics.SPACE_MD, 0, AppMetrics.SPACE_MD));

        field = new JTextField() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty()) {
                    Graphics2D g2 = Painting.smooth(g);
                    try {
                        g2.setFont(getFont());
                        g2.setColor(SearchField.this.theme.palette().text().secondary());
                        FontMetrics fm = g2.getFontMetrics();
                        var insets = getInsets();
                        g2.drawString(Painting.ellipsize(placeholder, fm, getWidth() - insets.left - insets.right),
                                insets.left, (getHeight() - fm.getHeight()) / 2f + fm.getAscent());
                    } finally {
                        g2.dispose();
                    }
                }
            }
        };
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder());
        field.getAccessibleContext().setAccessibleName(placeholder);
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                repaint();
            }
        });

        add(icon, BorderLayout.WEST);
        add(field, BorderLayout.CENTER);
        applyTheme(theme);
    }

    public JTextField field() {
        return field;
    }

    public String text() {
        return field.getText();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        field.setEnabled(enabled);
        repaint();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        icon.setIcon(AppIcons.icon(AppIcons.Glyph.SEARCH, 20, p.text().secondary()));
        field.setFont(theme.type().body().font());
        field.setForeground(p.text().primary());
        field.setDisabledTextColor(p.text().muted());
        field.setCaretColor(p.text().primary());
        field.setSelectionColor(p.action().soft());
        field.setSelectedTextColor(p.text().primary());
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(290, AppMetrics.CONTROL);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, AppMetrics.CONTROL);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            boolean focus = field.isFocusOwner();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                    isEnabled() ? p.surface().panel() : p.surface().disabled(),
                    focus ? p.border().focus() : p.border().control(), focus ? 2f : 1f, null);
        } finally {
            g2.dispose();
        }
    }
}
