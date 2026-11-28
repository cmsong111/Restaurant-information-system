package org.example.rsis.ui.screens.settings;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.settings.ThemeMode;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppPalette;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.util.EnumMap;

final class ThemeModeSelector extends CardPanel {
    private final JLabel title = new JLabel("화면 테마 설정");
    private final JLabel scope = new JLabel();
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final EnumMap<ThemeMode, Choice> choices = new EnumMap<>(ThemeMode.class);
    private final RsisButton retry;
    private final ThemeController controller;
    private AppTheme theme;
    private ThemeController.State current;

    ThemeModeSelector(AppTheme theme, ThemeController controller) {
        super(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        this.theme = theme;
        this.controller = controller;
        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        header.setOpaque(false);
        header.add(title, BorderLayout.WEST);
        scope.setHorizontalAlignment(JLabel.TRAILING);
        header.add(scope, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        var row = new JPanel(new GridLayout(1, ThemeMode.values().length, AppMetrics.SPACE_MD, 0));
        row.setOpaque(false);
        var group = new ButtonGroup();
        addChoice(row, group, ThemeMode.LIGHT, "라이트 모드", "밝은 배경으로 표시합니다.");
        addChoice(row, group, ThemeMode.DARK, "다크 모드", "어두운 배경으로 표시합니다.");
        addChoice(row, group, ThemeMode.SYSTEM, "시스템 설정에 따름", "Windows와 macOS의 화면 모드를 따릅니다.");
        add(row, BorderLayout.CENTER);

        retry = new RsisButton("다시 불러오기", RsisButton.Tone.SECONDARY, theme, true);
        retry.addActionListener(event -> controller.reload());
        var footer = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        footer.setOpaque(false);
        footer.add(message, BorderLayout.CENTER);
        var actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        actions.setOpaque(false);
        actions.add(retry);
        footer.add(actions, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
        applyTheme(theme);
    }

    private void addChoice(JPanel row, ButtonGroup group, ThemeMode mode, String label, String description) {
        var choice = new Choice(mode, label, description);
        choices.put(mode, choice);
        group.add(choice.radio);
        row.add(choice);
    }

    void showScope(boolean signedIn) {
        scope.setText(signedIn ? "개인 설정" : "비로그인 기본값");
    }

    void render(ThemeController.State state) {
        current = state;
        boolean locked = controller.overridden();
        boolean available = !state.loading() && !state.saving() && !locked;
        choices.forEach((mode, choice) -> {
            choice.radio.setEnabled(available);
            choice.radio.setSelected(state.mode() == mode);
            choice.preview.repaint();
            choice.repaint();
        });
        retry.setVisible(!state.error().isEmpty() && available);
        message.setForeground(state.error().isEmpty() ? theme.palette().text().secondary() : theme.palette().status().errorText());
        if (locked) {
            message.setText("실행 환경에서 테마 모드를 지정했습니다.");
        } else if (state.loading()) {
            message.setText("저장된 테마를 불러오는 중…");
        } else if (state.saving()) {
            message.setText("테마를 저장하는 중…");
        } else if (!state.error().isEmpty()) {
            message.setText(state.error());
        } else {
            message.setText("현재 적용 · " + (state.resolved() == ResolvedTheme.DARK ? "다크 모드" : "라이트 모드"));
        }
    }

    @Override public void applyTheme(AppTheme theme) {
        super.applyTheme(theme);
        this.theme = theme;
        title.setFont(theme.type().heading().font());
        title.setForeground(theme.palette().text().primary());
        scope.setFont(theme.type().caption().font());
        scope.setForeground(theme.palette().text().accent());
        message.setFont(theme.type().caption().font());
        message.setLineHeight(theme.type().caption().lineHeight());
        retry.applyTheme(theme);
        choices.values().forEach(choice -> choice.applyTheme(theme));
        if (current == null) {
            retry.setVisible(false);
            choices.values().forEach(choice -> choice.radio.setEnabled(false));
        } else {
            render(current);
        }
    }

    private final class Choice extends JPanel implements ThemeAware {
        private final ThemeMode mode;
        private final JRadioButton radio;
        private final WrappedLabel description = new WrappedLabel().followWidth();
        private final JComponent preview = new JComponent() {
            @Override public Dimension getPreferredSize() {
                return new Dimension(AppMetrics.SPACE_2XL, AppMetrics.SPACE_LG);
            }

            @Override protected void paintComponent(Graphics g) {
                var graphics = Painting.smooth(g);
                try {
                    int width = getWidth();
                    var swatch = mode.resolve(current == null ? ResolvedTheme.LIGHT : current.osTheme()) == ResolvedTheme.DARK
                            ? AppPalette.DARK : AppPalette.LIGHT;
                    Painting.control(graphics, 0, 0, width, getHeight(), AppMetrics.RADIUS_SM,
                            swatch.surface().canvas(), swatch.border().subtle(), 1f, null);
                    Painting.control(graphics, 0, 0, width / 3f, getHeight(), AppMetrics.RADIUS_SM,
                            swatch.surface().inverse(), null, 0f, null);
                } finally {
                    graphics.dispose();
                }
            }
        };

        Choice(ThemeMode mode, String label, String detail) {
            super(new BorderLayout(0, AppMetrics.SPACE_XS));
            this.mode = mode;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD,
                    AppMetrics.SPACE_MD, AppMetrics.SPACE_MD));
            var top = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            top.setOpaque(false);
            top.add(preview);
            radio = new JRadioButton(label);
            radio.setOpaque(false);
            radio.getAccessibleContext().setAccessibleDescription(detail);
            radio.addActionListener(event -> {
                controller.select(mode);
                if (current != null) render(current);
            });
            var header = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XS));
            header.setOpaque(false);
            header.add(top, BorderLayout.NORTH);
            header.add(radio, BorderLayout.SOUTH);
            add(header, BorderLayout.NORTH);
            description.setText(detail);
            description.setWrapWidth(AppMetrics.SPACE_3XL * 3);
            add(description, BorderLayout.CENTER);
        }

        @Override public void applyTheme(AppTheme theme) {
            radio.setFont(theme.type().label().font());
            radio.setForeground(theme.palette().text().primary());
            description.setFont(theme.type().caption().font());
            description.setLineHeight(theme.type().caption().lineHeight());
            description.setForeground(theme.palette().text().secondary());
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            var graphics = Painting.smooth(g);
            try {
                var p = theme.palette();
                boolean selected = radio.isSelected();
                Painting.control(graphics, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                        selected ? p.surface().selected() : p.surface().subtle(),
                        selected ? p.border().selected() : p.border().subtle(), selected ? 2f : 1f, null);
            } finally {
                graphics.dispose();
            }
        }
    }
}
