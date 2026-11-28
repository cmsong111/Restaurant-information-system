package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;

/**
 * 첫 실행 안내 배너(Figma 57-1550): 기본 시스템 관리자(admin / admin)로 자동 로그인됐음을 알리고 비밀번호 변경으로 안내한다.
 * 변경은 권장일 뿐 강제하지 않는다. 화면 영역 맨 위에 붙는다.
 */
public final class DefaultAdminBanner extends JPanel implements ThemeAware {

    private final JLabel title = new JLabel("최초 실행 완료 · 기본 시스템 관리자(admin / admin)로 자동 로그인되었습니다");
    private final JLabel detail = new JLabel("API 키 없이도 앱이 정상 실행되며, 보안이 필요한 환경에서는 '내 계정 · 내 리뷰'에서 기본 비밀번호(admin)를 변경할 수 있습니다.");
    private final RsisButton change;
    private AppTheme theme;

    public DefaultAdminBanner(AppTheme theme, Runnable onChangePassword) {
        super(new BorderLayout(AppMetrics.SPACE_MD, 0));
        this.theme = theme;
        setOpaque(false);
        change = new RsisButton("비밀번호 변경", RsisButton.Tone.SECONDARY, theme);
        change.addActionListener(event -> onChangePassword.run());
        var copy = new JPanel();
        copy.setOpaque(false);
        copy.setLayout(new BoxLayout(copy, BoxLayout.Y_AXIS));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        copy.add(title);
        copy.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        copy.add(detail);
        add(copy, BorderLayout.CENTER);
        var action = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        action.setOpaque(false);
        action.add(change);
        add(action, BorderLayout.EAST);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_2XL, 0, AppMetrics.SPACE_2XL),
                BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_LG, AppMetrics.SPACE_MD, AppMetrics.SPACE_LG)));
        getAccessibleContext().setAccessibleName(title.getText());
        applyTheme(theme);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        title.setFont(theme.type().label().font());
        title.setForeground(p.status().infoText());
        detail.setFont(theme.type().caption().font());
        detail.setForeground(p.text().secondary());
        change.applyTheme(theme);
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        var g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            // 바깥 여백(화면 가장자리 간격) 안쪽에만 정보 색 상자를 그린다.
            int x = AppMetrics.SPACE_2XL;
            int y = AppMetrics.SPACE_LG;
            Painting.control(g2, x, y, getWidth() - 2f * x, getHeight() - y, AppMetrics.RADIUS_MD,
                    p.status().infoBg(), p.status().infoText(), 1f, null);
        } finally {
            g2.dispose();
        }
    }
}
