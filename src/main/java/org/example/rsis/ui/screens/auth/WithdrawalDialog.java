package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.port.persistence.AccountRepository.Footprint;
import org.example.rsis.application.security.AccountService;
import org.example.rsis.application.security.AccountService.Field;
import org.example.rsis.application.security.AccountService.Profile;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.FieldBox;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.RsisCheckBox;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Window;
import java.awt.event.KeyEvent;

/**
 * 회원 탈퇴 확인(Figma 59-1461 "회원 탈퇴 확인"): 지워지는 데이터와 남는 데이터, 대상 계정 요약, 현재 비밀번호, 동의.
 * 현재 화면의 창을 소유자로 하는 모달 {@link JDialog}다. 탈퇴는 컨트롤러가 DB 쓰기 실행기에서 처리한다.
 */
final class WithdrawalDialog extends JDialog {
    private static final char PASSWORD_MASK = '•';

    private final JPasswordField password = new JPasswordField();
    private final FieldBox passwordBox = new FieldBox(password);
    private final JLabel passwordHelper = new JLabel(" ");
    private final RsisCheckBox consent;
    private final WrappedLabel error = new WrappedLabel();
    private final RsisButton cancel;
    private final RsisButton confirm;
    private final AppTheme theme;

    WithdrawalDialog(Window owner, AppTheme theme, Profile profile, Footprint footprint, AccountController account,
                     Runnable onWithdrawn) {
        super(owner, "회원 탈퇴 확인", ModalityType.DOCUMENT_MODAL);
        this.theme = theme;
        var p = theme.palette();
        var type = theme.type();
        consent = new RsisCheckBox("위 내용을 확인했으며, 탈퇴 후 계정을 복구할 수 없음에 동의합니다.", theme);
        cancel = new RsisButton("취소", RsisButton.Tone.SECONDARY, theme);
        confirm = new RsisButton("회원 탈퇴 실행", RsisButton.Tone.DANGER, theme);

        // 너비만 고정하고 높이는 내용(오류 문구가 생기면 늘어남)에 맞춘다.
        var content = new JPanel() {
            @Override public Dimension getPreferredSize() {
                return new Dimension(AppMetrics.DIALOG_WIDTH + AppMetrics.SPACE_3XL, super.getPreferredSize().height);
            }
        };
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBackground(p.surface().panel());
        content.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_XL, AppMetrics.SPACE_XL, AppMetrics.SPACE_XL));

        var title = new JLabel("회원 탈퇴 확인");
        title.setFont(type.heading().font());
        title.setForeground(p.status().errorText());
        add(content, title, AppMetrics.SPACE_LG);

        var notice = box(p.status().errorBg(), p.action().danger());
        add(notice, text("탈퇴 시 삭제되는 데이터 vs 보존되는 데이터", type.label().font(), p.status().errorText()), AppMetrics.SPACE_SM);
        add(notice, wrapped("• 즉시 삭제: 즐겨찾기, 매장 관리자 지정, 개인 설정", p.status().errorText()), AppMetrics.SPACE_XS);
        add(notice, wrapped("• 익명화: 로그인 아이디·비밀번호 해시·표시 이름을 지우고 탈퇴 상태로 바꿉니다", p.status().errorText()), AppMetrics.SPACE_XS);
        add(notice, wrapped("• 리뷰 보존: 작성한 리뷰는 지우지 않고 작성자를 '탈퇴한 사용자'로 표시합니다", p.status().errorText()), 0);
        add(content, notice, AppMetrics.SPACE_MD);

        var target = box(p.surface().subtle(), p.border().subtle());
        add(target, text("탈퇴 대상 계정: " + profile.displayName() + " (" + profile.loginId() + ")", type.label().font(), p.text().primary()), AppMetrics.SPACE_XS);
        add(target, text("보유 즐겨찾기 %,d건 · 담당 매장 %,d곳 해제 · 작성 리뷰 %,d건 익명 보존".formatted(
                footprint.bookmarks(), footprint.managedStores(), footprint.reviews()), type.caption().font(), p.text().secondary()), 0);
        add(content, target, AppMetrics.SPACE_LG);

        var passwordLabel = text("현재 비밀번호 확인 *", type.label().font(), p.text().primary());
        passwordLabel.setLabelFor(password);
        password.getAccessibleContext().setAccessibleName("현재 비밀번호");
        password.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
        password.setEchoChar(PASSWORD_MASK);
        passwordBox.applyTheme(theme);
        passwordHelper.setFont(type.caption().font());
        add(content, passwordLabel, AppMetrics.SPACE_XS);
        add(content, passwordBox, AppMetrics.SPACE_XS);
        add(content, passwordHelper, AppMetrics.SPACE_SM);
        add(content, consent, AppMetrics.SPACE_SM);
        error.setFont(type.caption().font());
        error.setForeground(p.status().errorText());
        error.setVisible(false);
        add(content, error, AppMetrics.SPACE_MD);

        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        actions.setOpaque(false);
        actions.add(cancel);
        actions.add(confirm);
        add(content, actions, 0);

        cancel.addActionListener(event -> close());
        confirm.addActionListener(event -> {
            setBusy(true);
            account.withdraw(password.getPassword(), consent.isSelected(), result -> handle(result, onWithdrawn));
        });
        password.addActionListener(event -> confirm.doClick());
        getRootPane().registerKeyboardAction(event -> close(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        getRootPane().setDefaultButton(null);

        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void handle(AccountService.Result result, Runnable onWithdrawn) {
        if (result.ok()) {
            dispose();
            onWithdrawn.run();
            return;
        }
        setBusy(false);
        password.setText("");
        String pwError = result.errors().get(Field.CURRENT_PASSWORD);
        passwordBox.setInvalid(pwError != null);
        passwordHelper.setText(pwError == null ? " " : pwError);
        passwordHelper.setForeground(theme.palette().status().errorText());
        String other = result.errors().containsKey(Field.ACCOUNT) ? result.errors().get(Field.ACCOUNT)
                : result.errors().get(Field.CONSENT);
        error.setText(other == null ? "" : other);
        error.setVisible(other != null);
        pack();
        password.requestFocusInWindow();
    }

    private void setBusy(boolean busy) {
        confirm.setEnabled(!busy);
        cancel.setEnabled(!busy);
        password.setEnabled(!busy);
        consent.setEnabled(!busy);
        confirm.setText(busy ? "처리하는 중…" : "회원 탈퇴 실행");
    }

    private void close() {
        if (cancel.isEnabled()) {
            password.setText("");
            dispose();
        }
    }

    private JPanel box(Color fill, Color stroke) {
        var panel = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                var g2 = Painting.smooth(g);
                try {
                    Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, fill, stroke, 1f, null);
                } finally {
                    g2.dispose();
                }
            }
        };
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD));
        return panel;
    }

    private WrappedLabel wrapped(String value, Color color) {
        var label = new WrappedLabel();
        label.setFont(theme.type().caption().font());
        label.setLineHeight(theme.type().caption().lineHeight());
        label.setForeground(color);
        label.setText(value);
        label.setWrapWidth(AppMetrics.DIALOG_WIDTH);
        return label;
    }

    private static JLabel text(String value, java.awt.Font font, Color color) {
        var label = new JLabel(value);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    private static void add(JPanel column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }
}
