package org.example.rsis.ui.screens.settings;

import org.example.rsis.application.security.AdminApiSettingsService.KeyStatus;
import org.example.rsis.domain.settings.ApiCredential;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.EnumMap;
import java.util.Map;

final class AdminApiSettingsPanel extends CardPanel {
    private final JLabel title = new JLabel("API 키 설정");
    private final WrappedLabel hint = new WrappedLabel().followWidth();
    private final JLabel message = new JLabel();
    private final Map<ApiCredential, KeyRow> rows = new EnumMap<>(ApiCredential.class);

    AdminApiSettingsPanel(AppTheme theme, AdminApiSettingsController controller) {
        super(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        hint.setText("환경변수가 우선 적용됩니다. 카카오 지도 키를 바꾼 뒤에는 앱을 다시 실행해 주세요.");
        var content = new JPanel();
        content.setOpaque(false);
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(hint);
        for (ApiCredential key : ApiCredential.values()) {
            var row = new KeyRow(key, theme, controller);
            rows.put(key, row);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            content.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
            content.add(row);
        }
        content.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(message);
        add(title, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        applyTheme(theme);
        render(AdminApiSettingsController.State.HIDDEN);
    }

    void render(AdminApiSettingsController.State state) {
        setVisible(state.visible());
        message.setText(state.busy() ? "API 키 설정을 확인하는 중…" : state.message());
        message.setVisible(!message.getText().isEmpty());
        rows.forEach((key, row) -> row.render(state.keys().get(key), state.busy(), state.visible()));
        revalidate();
        repaint();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        super.applyTheme(theme);
        title.setFont(theme.type().heading().font());
        title.setForeground(theme.palette().text().primary());
        hint.setFont(theme.type().body().font());
        hint.setLineHeight(theme.type().body().lineHeight());
        hint.setForeground(theme.palette().text().secondary());
        message.setFont(theme.type().caption().font());
        message.setForeground(theme.palette().text().secondary());
        rows.values().forEach(row -> row.applyTheme(theme));
    }

    private static final class KeyRow extends JPanel implements ThemeAware {
        private final JLabel name;
        private final JLabel status = new JLabel();
        private final JPasswordField input = new JPasswordField(16);
        private final RsisButton save;
        private final RsisButton clear;

        KeyRow(ApiCredential key, AppTheme theme, AdminApiSettingsController controller) {
            super(new BorderLayout(AppMetrics.SPACE_MD, AppMetrics.SPACE_XS));
            setOpaque(false);
            name = new JLabel(key.label());
            name.setLabelFor(input);
            input.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
            save = new RsisButton("저장", RsisButton.Tone.PRIMARY, theme);
            clear = new RsisButton("지우기", RsisButton.Tone.GHOST, theme);
            save.getAccessibleContext().setAccessibleName(key.label() + " 저장");
            clear.getAccessibleContext().setAccessibleName(key.label() + " 지우기");
            save.addActionListener(event -> {
                char[] value = input.getPassword();
                input.setText("");
                controller.save(key, value, false);
            });
            input.addActionListener(event -> save.doClick());
            clear.addActionListener(event -> {
                if (JOptionPane.showConfirmDialog(this, key.label() + "의 로컬 저장값을 지울까요?", "로컬 API 키 지우기",
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.OK_OPTION) {
                    input.setText("");
                    controller.save(key, new char[0], true);
                }
            });
            JPanel metadata = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XS));
            metadata.setOpaque(false);
            metadata.add(name, BorderLayout.NORTH);
            metadata.add(status, BorderLayout.SOUTH);
            add(metadata, BorderLayout.CENTER);
            JPanel entry = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
            entry.setOpaque(false);
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
            actions.setOpaque(false);
            actions.add(save);
            actions.add(clear);
            entry.add(input, BorderLayout.CENTER);
            entry.add(actions, BorderLayout.EAST);
            add(entry, BorderLayout.EAST);
            applyTheme(theme);
        }

        void render(KeyStatus key, boolean busy, boolean visible) {
            if (!visible) {
                input.setText("");
            }
            boolean saved = key != null && key.savedLocally();
            String label = saved ? "로컬 저장됨 · ••••••••" : "로컬 키 미설정";
            String text = key == null ? "설정 확인 전" : key.fromEnvironment() ? "환경변수 사용 중 · " + label : label;
            if (key != null && key.applied().isPresent()) {
                text += " · 적용: " + key.applied().get().label();
            }
            status.setText(text);
            input.setEnabled(visible && !busy);
            save.setEnabled(visible && !busy);
            clear.setEnabled(visible && !busy && saved);
        }

        @Override public void applyTheme(AppTheme theme) {
            var p = theme.palette();
            setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, p.border().subtle()));
            name.setFont(theme.type().label().font());
            name.setForeground(p.text().primary());
            status.setFont(theme.type().caption().font());
            status.setForeground(p.text().secondary());
            input.setFont(theme.type().body().font());
            input.setForeground(p.text().primary());
            input.setCaretColor(p.text().primary());
            input.setBackground(p.surface().panel());
            input.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(p.border().control(), 1, true),
                    BorderFactory.createEmptyBorder(0, AppMetrics.SPACE_SM, 0, AppMetrics.SPACE_SM)));
            save.applyTheme(theme);
            clear.applyTheme(theme);
        }
    }
}
