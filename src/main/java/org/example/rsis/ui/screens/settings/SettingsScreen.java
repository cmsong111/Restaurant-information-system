package org.example.rsis.ui.screens.settings;

import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;

public final class SettingsScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XL));
    private final JLabel title = new JLabel("시스템 설정");
    private final JLabel appInfo = new JLabel("앱 정보");
    private final CardPanel card;
    private final RsisButton licenses;

    public SettingsScreen(AppTheme theme, Runnable openLicenses) {
        licenses = new RsisButton("오픈소스 라이선스 보기", RsisButton.Tone.SECONDARY, theme);
        licenses.addActionListener(event -> openLicenses.run());
        card = new CardPanel(new BorderLayout(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD), theme);
        card.add(appInfo, BorderLayout.CENTER);
        card.add(licenses, BorderLayout.EAST);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(card, BorderLayout.NORTH);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(title, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        applyTheme(theme);
    }

    @Override
    public JComponent component() {
        return root;
    }

    @Override public void onEnter(ScreenRoute route) { }
    @Override public void onLeave() { }

    @Override
    public void applyTheme(AppTheme theme) {
        root.setBackground(theme.palette().surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(theme.palette().text().primary());
        appInfo.setFont(theme.type().heading().font());
        appInfo.setForeground(theme.palette().text().primary());
        card.applyTheme(theme);
        licenses.applyTheme(theme);
    }
}
