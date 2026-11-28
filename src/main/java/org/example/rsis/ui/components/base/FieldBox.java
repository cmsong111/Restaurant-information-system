package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

/**
 * Figma {@code Swing/TextField}·{@code Swing/TextArea} 입력 상자: 둥근 테두리, 포커스 링, 오류 테두리. 한 줄 입력은 컨트롤 높이,
 * 여러 줄({@link JTextArea})은 주어진 높이를 쓴다. 읽기 전용이면 비활성 배경으로 그린다.
 */
public class FieldBox extends JPanel implements ThemeAware {
    private final JTextComponent field;
    private final int height;
    private AppTheme theme;
    private boolean invalid;

    public FieldBox(JTextComponent field) {
        this(field, AppMetrics.CONTROL);
    }

    public FieldBox(JTextComponent field, int height) {
        super(new BorderLayout());
        this.field = field;
        this.height = height;
        setOpaque(false);
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder());
        int vertical = field instanceof JTextArea ? AppMetrics.FOCUS_RING + AppMetrics.SPACE_SM : AppMetrics.FOCUS_RING;
        setBorder(BorderFactory.createEmptyBorder(vertical, AppMetrics.SPACE_MD, vertical, AppMetrics.SPACE_SM));
        if (field instanceof JTextArea area) {
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
        }
        add(field, BorderLayout.CENTER);
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { repaint(); }
            @Override public void focusLost(FocusEvent event) { repaint(); }
        });
    }

    public void setInvalid(boolean invalid) {
        this.invalid = invalid;
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(0, height + 2 * AppMetrics.FOCUS_RING);
    }

    @Override public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        field.setFont(theme.type().body().font());
        field.setForeground(field.isEditable() ? theme.palette().text().primary() : theme.palette().text().secondary());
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
            var fill = field.isEditable() && field.isEnabled() ? p.surface().panel() : p.surface().disabled();
            Painting.control(g, ring, ring, getWidth() - 2f * ring, getHeight() - 2f * ring,
                    AppMetrics.RADIUS_MD, fill, border, focused || invalid ? 2f : 1f,
                    focused ? theme.focusRing() : null);
        } finally {
            g.dispose();
        }
    }
}
