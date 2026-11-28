package org.example.rsis.ui.screens.auth;

import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.util.Optional;

/** 세션에 따라 사용자와 로그아웃 또는 로그인 진입점을 표시한다. */
public final class AccountScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XL));
    private final JLabel title = new JLabel("내 계정");
    private final JLabel summary = new JLabel();
    private final CardPanel card;
    private final RsisButton login;
    private final RsisButton logout;
    private final StateStore<Optional<UserSession>> sessions;
    private Subscription subscription = Subscription.NONE;

    public AccountScreen(AppTheme theme, StateStore<Optional<UserSession>> sessions, Runnable onLogin) {
        this.sessions = sessions;
        login = new RsisButton("로그인", RsisButton.Tone.PRIMARY, theme);
        logout = new RsisButton("로그아웃", RsisButton.Tone.SECONDARY, theme);
        login.addActionListener(event -> onLogin.run());
        logout.addActionListener(event -> sessions.update(ignored -> Optional.empty()));
        JPanel actions = new JPanel();
        actions.setOpaque(false);
        actions.add(login);
        actions.add(logout);
        card = new CardPanel(new BorderLayout(AppMetrics.SPACE_MD, 0), theme);
        card.add(summary, BorderLayout.CENTER);
        card.add(actions, BorderLayout.EAST);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(card, BorderLayout.NORTH);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(title, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        applyTheme(theme);
    }

    @Override public JComponent component() { return root; }

    @Override
    public void onEnter(ScreenRoute route) {
        subscription = sessions.subscribe(session -> session, session -> {
            summary.setText(session.map(user -> user.displayName() + " · " + user.role().label())
                    .orElse("로그인한 계정이 없습니다."));
            login.setVisible(session.isEmpty());
            logout.setVisible(session.isPresent());
            root.revalidate();
        });
    }

    @Override
    public void onLeave() {
        subscription.close();
        subscription = Subscription.NONE;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        root.setBackground(theme.palette().surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(theme.palette().text().primary());
        summary.setFont(theme.type().body().font());
        summary.setForeground(theme.palette().text().primary());
        card.applyTheme(theme);
        login.applyTheme(theme);
        logout.applyTheme(theme);
    }
}
