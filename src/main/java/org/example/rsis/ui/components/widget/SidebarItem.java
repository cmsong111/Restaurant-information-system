package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.AbstractAction;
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
 * Figma {@code Widget/SidebarItem}: 높이 40, 모서리 md, 좌우 12, 7px 상태 점 + Label 글꼴.
 * 선택 시 {@code surface/selected} 배경과 {@code text/primary}, 아니면 사이드바({@code surface/inverse}) 위의 {@code text/inverse}.
 *
 * <p>{@link JButton}을 바탕으로 해 마우스·Space·Enter 실행, 탭 포커스, 접근 가능한 이름을 그대로 쓴다.
 */
public final class SidebarItem extends JButton implements ThemeAware {

    private AppTheme theme;
    private boolean selected;

    public SidebarItem(String label, AppTheme theme, Runnable onActivate) {
        super(label);
        this.theme = theme;
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setHorizontalAlignment(LEFT);
        setAlignmentX(LEFT_ALIGNMENT);
        getAccessibleContext().setAccessibleName(label);
        addActionListener(e -> onActivate.run());
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "activate");
        getActionMap().put("activate", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                doClick();
            }
        });
        applyTheme(theme);
    }

    public void setSelectedItem(boolean selected) {
        if (this.selected != selected) {
            this.selected = selected;
            getAccessibleContext().setAccessibleDescription(selected ? "현재 화면" : null);
            repaint();
        }
    }

    public boolean isSelectedItem() {
        return selected;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().label().font());
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(AppMetrics.SIDEBAR_WIDTH - 2 * AppMetrics.SPACE_LG, AppMetrics.NAV_ROW);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, AppMetrics.NAV_ROW);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            int w = getWidth();
            int h = getHeight();
            int arc = AppMetrics.RADIUS_MD * 2;
            var palette = theme.palette();

            Color background = null;
            if (selected) {
                background = palette.surface().selected();
            } else if (getModel().isRollover() || getModel().isPressed()) {
                background = Painting.withAlpha(palette.text().onInverseMuted(), getModel().isPressed() ? 0x40 : 0x24);
            }
            if (background != null) {
                g2.setColor(background);
                g2.fillRoundRect(0, 0, w, h, arc, arc);
            }
            if (isFocusOwner()) {
                // 짙은 사이드바 위에서는 RSIS/Focus/Ring(초록 24%)이 보이지 않아 반전 보조 텍스트 색으로 링을 그린다.
                g2.setColor(palette.text().onInverseMuted());
                g2.setStroke(new java.awt.BasicStroke(2f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, arc, arc);
            }

            int x = AppMetrics.SPACE_MD;
            int dot = AppMetrics.NAV_DOT;
            g2.setColor(selected ? palette.text().accent() : palette.text().onInverseMuted());
            g2.fillOval(x, (h - dot) / 2, dot, dot);

            g2.setFont(getFont());
            g2.setColor(selected ? palette.text().primary() : palette.text().inverse());
            FontMetrics fm = g2.getFontMetrics();
            int textX = x + dot + AppMetrics.SPACE_SM;
            int baseline = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.drawString(Painting.ellipsize(getText(), fm, w - textX - AppMetrics.SPACE_MD), textX, baseline);
        } finally {
            g2.dispose();
        }
    }
}
