package org.example.rsis.ui.screens.about;

import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.util.Map;

/** 번들에 포함된 라이선스와 고지문을 오프라인에서 열람한다. */
public final class LicensesScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XL));
    private final JLabel title = new JLabel("앱 정보 · 오픈소스 라이선스");
    private final JLabel component = new JLabel("구성 요소");
    private final JTextArea text = new JTextArea();
    private final JComboBox<String> notices;
    private final RsisButton back;

    public LicensesScreen(AppTheme theme, String version, Map<String, String> packagedNotices, Runnable onBack) {
        back = new RsisButton("← 시스템 설정", RsisButton.Tone.SECONDARY, theme);
        back.addActionListener(event -> onBack.run());
        title.setText(version == null ? title.getText() : title.getText() + " · " + version);
        JPanel header = new JPanel(new BorderLayout(AppMetrics.SPACE_LG, 0));
        header.setOpaque(false);
        header.add(back, BorderLayout.WEST);
        header.add(title, BorderLayout.CENTER);

        notices = new JComboBox<>(packagedNotices.keySet().toArray(String[]::new));
        component.setLabelFor(notices);
        notices.getAccessibleContext().setAccessibleName("라이선스 구성 요소");
        JPanel selector = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        selector.setOpaque(false);
        selector.add(component, BorderLayout.WEST);
        selector.add(notices, BorderLayout.CENTER);

        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG,
                AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        text.getAccessibleContext().setAccessibleName("라이선스 및 고지문 원문");
        notices.addActionListener(event -> showNotice(packagedNotices));
        showNotice(packagedNotices);

        JPanel body = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));
        body.setOpaque(false);
        body.add(selector, BorderLayout.NORTH);
        body.add(new JScrollPane(text), BorderLayout.CENTER);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(header, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        applyTheme(theme);
    }

    private void showNotice(Map<String, String> packagedNotices) {
        text.setText(packagedNotices.getOrDefault(notices.getSelectedItem(), ""));
        text.setCaretPosition(0);
    }

    @Override
    public JComponent component() {
        return root;
    }

    @Override public void onEnter(ScreenRoute route) { }
    @Override public void onLeave() { }

    @Override
    public void applyTheme(AppTheme theme) {
        var palette = theme.palette();
        root.setBackground(palette.surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(palette.text().primary());
        component.setFont(theme.type().label().font());
        component.setForeground(palette.text().secondary());
        notices.setFont(theme.type().body().font());
        notices.setBackground(palette.surface().panel());
        notices.setForeground(palette.text().primary());
        text.setFont(theme.type().body().font());
        text.setBackground(palette.surface().panel());
        text.setForeground(palette.text().primary());
        text.setCaretColor(palette.text().primary());
        back.applyTheme(theme);
    }
}
