package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.ListCellRenderer;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.ComboPopup;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Rectangle;
import java.util.Objects;

/** RSIS 폼 선택 상자. Swing 모델, 스크롤, 키보드 조작을 유지하고 앱 테마로 그린다. */
public final class RsisComboBox<T> extends JComboBox<T> implements ThemeAware {
    private static final int ICON_SIZE = AppMetrics.SPACE_LG;
    private static final int OPTION_HEIGHT = AppMetrics.CONTROL_SMALL + AppMetrics.DROPDOWN_OPTION_GAP;

    private AppTheme theme;
    private Icon chevron;
    private Icon disabledChevron;

    public RsisComboBox(T[] options, AppTheme theme) {
        super(options);
        setUI(new ThemedUi());
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder());
        setMaximumRowCount((AppMetrics.DROPDOWN_MAX_HEIGHT - 2 * AppMetrics.DROPDOWN_PADDING) / OPTION_HEIGHT);
        setRenderer(new OptionRenderer());
        applyTheme(theme);
    }

    @Override
    public void updateUI() {
        if (theme == null) {
            super.updateUI();
        } else {
            setUI(new ThemedUi());
        }
    }

    @Override
    public void applyTheme(AppTheme theme) {
        setPopupVisible(false);
        this.theme = Objects.requireNonNull(theme);
        setFont(theme.type().body().font());
        chevron = AppIcons.icon(AppIcons.Glyph.CHEVRON_DOWN, ICON_SIZE, theme.palette().text().secondary());
        disabledChevron = AppIcons.icon(AppIcons.Glyph.CHEVRON_DOWN, ICON_SIZE, theme.palette().text().muted());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(super.getPreferredSize().width, AppMetrics.CONTROL + 2 * AppMetrics.FOCUS_RING);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Painting.smooth(graphics);
        try {
            var palette = theme.palette();
            int ring = AppMetrics.FOCUS_RING;
            boolean focus = Painting.hasKeyboardFocus(this);
            boolean active = focus || isPopupVisible();
            var fill = isEnabled() ? palette.surface().panel() : palette.surface().disabled();
            var border = active ? palette.border().focus() : palette.border().control();
            Painting.control(g, ring, ring, getWidth() - 2f * ring, getHeight() - 2f * ring,
                    AppMetrics.RADIUS_MD, fill, border, active ? 2f : 1f, focus ? theme.focusRing() : null);

            int textX = ring + AppMetrics.SPACE_MD;
            int iconX = getWidth() - ring - AppMetrics.SPACE_MD - ICON_SIZE;
            var icon = isEnabled() ? chevron : disabledChevron;
            icon.paintIcon(this, g, iconX, (getHeight() - ICON_SIZE) / 2);
            g.setFont(getFont());
            g.setColor(isEnabled() ? palette.text().primary() : palette.text().muted());
            var metrics = g.getFontMetrics();
            String label = Painting.ellipsize(Objects.toString(getSelectedItem(), ""), metrics,
                    iconX - textX - AppMetrics.SPACE_SM);
            g.drawString(label, textX, (getHeight() - metrics.getHeight()) / 2f + metrics.getAscent());
        } finally {
            g.dispose();
        }
    }

    private final class OptionRenderer extends JLabel implements ListCellRenderer<T> {
        private boolean chosen;
        private boolean highlighted;

        @Override
        public Component getListCellRendererComponent(JList<? extends T> list, T value, int index,
                                                       boolean selected, boolean cellHasFocus) {
            setText(Objects.toString(value, ""));
            setFont(RsisComboBox.this.getFont());
            chosen = index >= 0 && index == getSelectedIndex();
            highlighted = selected;
            return this;
        }

        @Override
        public Dimension getPreferredSize() {
            int width = getFontMetrics(getFont()).stringWidth(getText());
            return new Dimension(width + 2 * AppMetrics.DROPDOWN_OPTION_PADDING_X, OPTION_HEIGHT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            DropdownMenu.paintOption(g, theme, getText(), getFont(), getWidth(), getHeight(),
                    chosen, highlighted, RsisComboBox.this.isEnabled());
        }
    }

    private final class ThemedUi extends BasicComboBoxUI {
        @Override
        protected JButton createArrowButton() {
            var button = new JButton();
            button.setOpaque(false);
            button.setContentAreaFilled(false);
            button.setBorderPainted(false);
            return button;
        }

        @Override
        public void configureArrowButton() {
            super.configureArrowButton();
            arrowButton.setFocusable(false);
        }

        @Override
        protected ComboPopup createPopup() {
            return new ThemedPopup(comboBox);
        }
    }

    private final class ThemedPopup extends BasicComboPopup {
        private final boolean translucent = DropdownMenu.supportsTranslucency();

        private ThemedPopup(JComboBox<Object> comboBox) {
            super(comboBox);
            setBorderPainted(false);
            list.setOpaque(false);
            scroller.setOpaque(false);
            scroller.getViewport().setOpaque(false);
        }

        @Override
        public void show() {
            var shadow = theme.elevation().dropdown();
            int blur = translucent ? shadow.blur() / 2 : 0;
            int top = translucent ? Math.max(0, blur - shadow.offsetY()) : 0;
            int bottom = translucent ? blur + shadow.offsetY() : 0;
            int pad = AppMetrics.DROPDOWN_PADDING;
            setBorder(BorderFactory.createEmptyBorder(top + pad, blur + pad, bottom + pad, blur + pad));
            super.show();
            if (translucent) {
                DropdownMenu.makeContainerTransparent(this);
            }
        }

        @Override
        protected Rectangle computePopupBounds(int x, int y, int width, int height) {
            int pad = AppMetrics.DROPDOWN_PADDING;
            var insets = getInsets();
            int side = insets.left - pad;
            int top = insets.top - pad;
            int edge = AppMetrics.FOCUS_RING;
            return super.computePopupBounds(x + edge - side, y - edge + DropdownMenu.TRIGGER_GAP - top,
                    width + 2 * (side - edge), height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            int pad = AppMetrics.DROPDOWN_PADDING;
            var insets = getInsets();
            DropdownMenu.paintSurface(g, theme, translucent, insets.left - pad, insets.top - pad,
                    insets.bottom - pad, getWidth(), getHeight());
        }
    }
}
