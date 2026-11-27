package org.example.rsis.ui.screens;

import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * 아직 구현하지 않은 화면 자리. 메뉴 이동과 화면 수명 호출을 확인하는 용도이며, 단계별로 실제 화면으로 바꾼다.
 */
public final class PlaceholderScreen implements ScreenLifecycle, ThemeAware {

    private final JPanel panel = new JPanel();
    private final JLabel title;
    private final JLabel body = new JLabel("이 화면은 이후 단계에서 구현합니다.");
    private int enterCount;
    private int leaveCount;

    public PlaceholderScreen(String titleText, AppTheme theme) {
        this.title = new JLabel(titleText);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        panel.add(title);
        panel.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        panel.add(body);
        panel.getAccessibleContext().setAccessibleName(titleText);
        applyTheme(theme);
    }

    @Override
    public JComponent component() {
        return panel;
    }

    @Override
    public void onEnter(ScreenRoute route) {
        enterCount++;
    }

    @Override
    public void onLeave() {
        leaveCount++;
    }

    int enterCount() {
        return enterCount;
    }

    int leaveCount() {
        return leaveCount;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        var p = theme.palette();
        panel.setBackground(p.surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(p.text().primary());
        body.setFont(theme.type().body().font());
        body.setForeground(p.text().secondary());
    }
}
