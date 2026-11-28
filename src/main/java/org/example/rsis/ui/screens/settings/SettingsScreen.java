package org.example.rsis.ui.screens.settings;

import org.example.rsis.domain.account.UserSession;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.ViewportPanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.util.Optional;

public final class SettingsScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new ViewportPanel(new BorderLayout(0, AppMetrics.SPACE_XL));
    private final JScrollPane scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel title = new JLabel("시스템 설정");
    private final JLabel appInfo = new JLabel("앱 정보");
    private final CardPanel card;
    private final RsisButton licenses;
    private final AdminApiSettingsPanel adminKeys;
    private final AdminApiSettingsController controller;
    private final StateStore<Optional<UserSession>> sessions;
    private final ThemeController themes;
    private final ThemeModeSelector themeSelector;
    private final CompositeSubscription subscriptions = new CompositeSubscription();

    public SettingsScreen(AppTheme theme, Runnable openLicenses, StateStore<Optional<UserSession>> sessions,
                          AdminApiSettingsController controller, ThemeController themes) {
        this.sessions = sessions;
        this.controller = controller;
        this.themes = themes;
        themeSelector = new ThemeModeSelector(theme, themes);
        licenses = new RsisButton("오픈소스 라이선스 보기", RsisButton.Tone.SECONDARY, theme);
        licenses.addActionListener(event -> openLicenses.run());
        card = new CardPanel(new BorderLayout(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD), theme);
        card.add(appInfo, BorderLayout.CENTER);
        card.add(licenses, BorderLayout.EAST);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        var sections = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        sections.setOpaque(false);
        sections.add(themeSelector, BorderLayout.NORTH);
        adminKeys = new AdminApiSettingsPanel(theme, controller);
        var details = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        details.setOpaque(false);
        details.add(card, BorderLayout.NORTH);
        details.add(adminKeys, BorderLayout.CENTER);
        sections.add(details, BorderLayout.CENTER);
        body.add(sections, BorderLayout.NORTH);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(title, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        applyTheme(theme);
    }

    @Override
    public JComponent component() {
        return scroll;
    }

    @Override public void onEnter(ScreenRoute route) {
        subscriptions.add(sessions.subscribe(value -> value, controller::show));
        subscriptions.add(controller.subscribe(adminKeys::render));
        subscriptions.add(sessions.subscribe(Optional::isPresent, themeSelector::showScope));
        subscriptions.add(themes.subscribe(themeSelector::render));
    }

    @Override public void onLeave() {
        subscriptions.close();
        controller.show(Optional.empty());
        adminKeys.render(AdminApiSettingsController.State.HIDDEN);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        root.setBackground(theme.palette().surface().canvas());
        scroll.getViewport().setBackground(theme.palette().surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(theme.palette().text().primary());
        appInfo.setFont(theme.type().heading().font());
        appInfo.setForeground(theme.palette().text().primary());
        card.applyTheme(theme);
        adminKeys.applyTheme(theme);
        licenses.applyTheme(theme);
        themeSelector.applyTheme(theme);
    }
}
