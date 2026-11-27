package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Figma {@code Swing/FilterChip}: 높이 32, 알약 모양, 왼쪽 12·오른쪽 8, Label 글꼴 + 아래 꺾쇠 16.
 * Rest(채우기 panel, 테두리 control) · Selected(채우기 selected, 테두리 selected).
 * 누르거나 Space·Enter·↓를 누르면 선택지 팝업을 띄우고, 고른 값을 {@code onChange}로 알린다.
 *
 * @param <T> 선택 값 타입. "전체"는 {@link Optional#empty()}
 */
public final class FilterChip<T> extends JButton implements ThemeAware {

    public record Option<T>(String label, T value) { }

    private final String allLabel;
    private final List<Option<T>> options;
    private Consumer<Optional<T>> onChange = v -> { };
    private Optional<T> selected = Optional.empty();
    private boolean locked;
    private AppTheme theme;
    private Icon chevron;

    public FilterChip(String allLabel, List<Option<T>> options, AppTheme theme) {
        super(allLabel);
        this.allLabel = allLabel;
        this.options = List.copyOf(options);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setOpaque(false);
        int ring = AppMetrics.FOCUS_RING;
        setBorder(BorderFactory.createEmptyBorder(ring, ring, ring, ring));
        addActionListener(e -> showOptions());
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), "open");
        getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isEnabled()) {
                    showOptions();
                }
            }
        });
        applyTheme(theme);
        updateAccessibleName();
    }

    public void onChange(Consumer<Optional<T>> listener) {
        this.onChange = Objects.requireNonNull(listener);
    }

    public Optional<T> selected() {
        return selected;
    }

    /** 프로그램에서 값을 바꾼다. {@code onChange}는 호출하지 않는다(상태 → 화면 반영 시 재진입 방지). */
    public void setSelected(Optional<T> value) {
        if (!selected.equals(value)) {
            selected = value;
            setText(value.flatMap(this::labelOf).orElse(allLabel));
            updateAccessibleName();
            revalidate();
            repaint();
        }
    }

    /** 사용자가 고른 것처럼 값을 바꾸고 알린다(팝업 선택, 테스트). */
    public void choose(Optional<T> value) {
        if (!selected.equals(value)) {
            setSelected(value);
            onChange.accept(value);
        }
    }

    public List<Option<T>> options() {
        return options;
    }

    /**
     * 바꿀 수 없는 고정 선택으로 표시한다(예: 지원 지역이 부산광역시뿐인 경우). 팝업을 열지 않고 포커스도 받지 않는다.
     */
    public void lockTo(String label) {
        locked = true;
        setText(label);
        setFocusable(false);
        setToolTipText(label + "만 지원합니다");
        getAccessibleContext().setAccessibleName(allLabel + " 필터: " + label + " (고정)");
        revalidate();
        repaint();
    }

    private Optional<String> labelOf(T value) {
        return options.stream().filter(o -> Objects.equals(o.value(), value)).map(Option::label).findFirst();
    }

    private void updateAccessibleName() {
        getAccessibleContext().setAccessibleName(allLabel + " 필터: " + getText());
    }

    private void showOptions() {
        if (locked) {
            return;
        }
        JPopupMenu menu = new JPopupMenu();
        menu.add(item(allLabel, Optional.empty()));
        for (Option<T> option : options) {
            menu.add(item(option.label(), Optional.of(option.value())));
        }
        menu.show(this, AppMetrics.FOCUS_RING, getHeight() - AppMetrics.FOCUS_RING);
    }

    private JCheckBoxMenuItem item(String label, Optional<T> value) {
        JCheckBoxMenuItem item = new JCheckBoxMenuItem(label, selected.equals(value));
        item.addActionListener(e -> choose(value));
        return item;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        setFont(theme.type().label().font());
        chevron = AppIcons.icon(AppIcons.Glyph.CHEVRON_DOWN, 16, theme.palette().text().secondary());
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        FontMetrics fm = getFontMetrics(getFont());
        int ring = AppMetrics.FOCUS_RING;
        int w = AppMetrics.SPACE_MD + fm.stringWidth(getText()) + AppMetrics.SPACE_XS + 16 + AppMetrics.SPACE_SM;
        return new Dimension(Math.max(w, 96) + 2 * ring, AppMetrics.CONTROL_SMALL + 2 * ring);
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
            int ring = AppMetrics.FOCUS_RING;
            float w = getWidth() - 2f * ring;
            float h = getHeight() - 2f * ring;
            boolean on = locked || selected.isPresent();
            boolean focus = Painting.hasKeyboardFocus(this);
            var fill = !isEnabled() ? p.surface().disabled()
                    : on ? p.surface().selected()
                    : getModel().isRollover() ? p.surface().subtle() : p.surface().panel();
            var stroke = focus ? p.border().focus() : on ? p.border().selected() : p.border().control();
            Painting.control(g2, ring, ring, w, h, AppMetrics.RADIUS_PILL, fill, stroke, focus ? 2f : 1f,
                    focus ? theme.focusRing() : null);
            g2.setFont(getFont());
            g2.setColor(isEnabled() ? p.text().primary() : p.text().muted());
            FontMetrics fm = g2.getFontMetrics();
            int iconX = (int) (ring + w - AppMetrics.SPACE_SM - 16);
            String text = Painting.ellipsize(getText(), getFontMetrics(getFont()), iconX - ring - AppMetrics.SPACE_MD - AppMetrics.SPACE_XS);
            g2.drawString(text, ring + AppMetrics.SPACE_MD, ring + (h - fm.getHeight()) / 2f + fm.getAscent());
            chevron.paintIcon(this, g2, iconX, (int) (ring + (h - 16) / 2f));
        } finally {
            g2.dispose();
        }
    }
}
