package org.example.rsis.ui.screens.auth;

import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;

public final class LoginScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new JPanel(new BorderLayout());
    private final JPanel brand = new JPanel(new BorderLayout());
    private final JPanel guestCard = new Panel();
    private final JPanel formArea = new JPanel(new GridBagLayout());
    private final CardPanel form;
    private final WrappedLabel brandTitle = new WrappedLabel().followWidth();
    private final WrappedLabel brandDescription = new WrappedLabel().followWidth();
    private final JLabel guestTitle = new JLabel("계정 없이 둘러보기");
    private final JLabel formTitle = new JLabel("로그인");
    private final JLabel formHint = new JLabel("이 기기에 저장된 계정으로 로그인합니다.");
    private final JLabel loginIdLabel = new JLabel("이메일 또는 아이디");
    private final JLabel passwordLabel = new JLabel("비밀번호");
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final JTextField loginId = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final char passwordMask = '\u2022';
    private final JButton showPassword = new JButton();
    private final FieldBox loginIdBox = new FieldBox(loginId);
    private final FieldBox passwordBox = new FieldBox(password);
    private final RsisButton submit;
    private final RsisButton continueAsGuest;
    private final RsisButton skip;
    private final StateStore<LoginController.Status> store;
    private final LoginController controller;
    private Subscription subscription = Subscription.NONE;
    private AppTheme theme;
    private boolean active;

    public LoginScreen(AppTheme theme, StateStore<LoginController.Status> store, LoginController controller, Runnable onBack) {
        this.theme = theme;
        this.store = store;
        this.controller = controller;
        submit = new RsisButton("로그인", RsisButton.Tone.PRIMARY, theme);
        continueAsGuest = new RsisButton("오프라인으로 시작 →", RsisButton.Tone.SECONDARY, theme);
        skip = new RsisButton("로그인 없이 계속 둘러보기", RsisButton.Tone.GHOST, theme);
        continueAsGuest.addActionListener(event -> onBack.run());
        skip.addActionListener(event -> onBack.run());
        submit.addActionListener(event -> submit());
        loginId.addActionListener(event -> password.requestFocusInWindow());
        password.addActionListener(event -> submit());
        loginIdLabel.setLabelFor(loginId);
        passwordLabel.setLabelFor(password);
        password.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
        showPassword.setContentAreaFilled(false);
        showPassword.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XS, AppMetrics.SPACE_SM,
                AppMetrics.SPACE_XS, AppMetrics.SPACE_XS));
        setPasswordVisible(false);
        showPassword.addActionListener(event -> setPasswordVisible(password.getEchoChar() != 0));
        passwordBox.add(showPassword, BorderLayout.EAST);
        message.getAccessibleContext().setAccessibleName("로그인 상태");

        form = new CardPanel(new BorderLayout(), theme) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(AppMetrics.DIALOG_WIDTH, super.getPreferredSize().height);
            }
        };
        form.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        JPanel fields = column();
        add(fields, formTitle, AppMetrics.SPACE_SM);
        add(fields, formHint, AppMetrics.SPACE_LG);
        add(fields, loginIdLabel, AppMetrics.SPACE_XS);
        add(fields, loginIdBox, AppMetrics.SPACE_MD);
        add(fields, passwordLabel, AppMetrics.SPACE_XS);
        add(fields, passwordBox, AppMetrics.SPACE_SM);
        add(fields, message, AppMetrics.SPACE_MD);
        add(fields, buttonRow(submit), AppMetrics.SPACE_SM);
        add(fields, buttonRow(skip), 0);
        form.add(fields, BorderLayout.CENTER);
        formArea.add(form, new GridBagConstraints());

        brandTitle.setText("부산 공공데이터 기반\n음식점 정보 시스템");
        brandDescription.setText("로컬에 저장된 부산 음식점은 인터넷 연결 없이도 탐색하고 추천받을 수 있습니다.");
        JPanel brandCopy = column();
        add(brandCopy, brandTitle, AppMetrics.SPACE_MD);
        add(brandCopy, brandDescription, 0);
        brand.setPreferredSize(new Dimension(AppMetrics.AUTH_BRAND_WIDTH, 0));
        brand.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_3XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_3XL, AppMetrics.SPACE_2XL));
        brand.add(brandCopy, BorderLayout.NORTH);
        guestCard.setLayout(new BorderLayout(0, AppMetrics.SPACE_SM));
        guestCard.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG,
                AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        JPanel guestButtonRow = new JPanel(new BorderLayout());
        guestButtonRow.setOpaque(false);
        guestButtonRow.add(continueAsGuest, BorderLayout.WEST);
        guestCard.add(guestTitle, BorderLayout.NORTH);
        guestCard.add(guestButtonRow, BorderLayout.CENTER);
        JPanel guestArea = new JPanel(new GridBagLayout());
        guestArea.setOpaque(false);
        var guestConstraints = new GridBagConstraints();
        guestConstraints.weightx = 1;
        guestConstraints.fill = GridBagConstraints.HORIZONTAL;
        guestArea.add(guestCard, guestConstraints);
        brand.add(guestArea, BorderLayout.CENTER);

        root.add(brand, BorderLayout.WEST);
        root.add(formArea, BorderLayout.CENTER);
        applyTheme(theme);
    }

    @Override public JComponent component() { return root; }

    @Override
    public void onEnter(ScreenRoute route) {
        active = true;
        subscription = store.subscribe(status -> status, this::render);
        SwingUtilities.invokeLater(() -> {
            if (active) {
                loginId.requestFocusInWindow();
            }
        });
    }

    @Override
    public void onLeave() {
        active = false;
        subscription.close();
        subscription = Subscription.NONE;
        controller.leave();
        loginId.setText("");
        password.setText("");
        setPasswordVisible(false);
    }

    private void submit() {
        char[] value = password.getPassword();
        password.setText("");
        setPasswordVisible(false);
        controller.submit(loginId.getText(), value);
    }

    private void setPasswordVisible(boolean visible) {
        String label = visible ? "비밀번호 숨기기" : "비밀번호 표시";
        password.setEchoChar(visible ? (char) 0 : passwordMask);
        showPassword.setToolTipText(label);
        showPassword.getAccessibleContext().setAccessibleName(label);
    }

    private void render(LoginController.Status status) {
        boolean checking = status == LoginController.Status.CHECKING;
        submit.setEnabled(!checking);
        loginId.setEnabled(!checking);
        password.setEnabled(!checking);
        showPassword.setEnabled(!checking);
        message.setText(switch (status) {
            case IDLE -> "";
            case REQUIRED -> "이메일 또는 아이디와 비밀번호를 입력해 주세요.";
            case CHECKING -> "로그인 정보를 확인하고 있습니다.";
            case INVALID -> "이메일 또는 아이디와 비밀번호를 다시 확인해 주세요.";
            case UNAVAILABLE -> "로컬 계정을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요.";
        });
        message.setVisible(status != LoginController.Status.IDLE);
        message.setForeground(checking ? theme.palette().status().infoText() : theme.palette().status().errorText());
        if (status == LoginController.Status.INVALID) {
            password.requestFocusInWindow();
        }
        root.revalidate();
        root.repaint();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var palette = theme.palette();
        var type = theme.type();
        formArea.setBackground(palette.surface().canvas());
        brand.setBackground(palette.surface().inverse());
        brandTitle.setFont(type.display().font());
        brandTitle.setLineHeight(type.display().lineHeight());
        brandTitle.setForeground(palette.text().inverse());
        brandDescription.setFont(type.body().font());
        brandDescription.setLineHeight(type.body().lineHeight());
        brandDescription.setForeground(palette.text().onInverseMuted());
        guestTitle.setFont(type.subheading().font());
        guestTitle.setForeground(palette.text().inverse());
        formTitle.setFont(type.title().font());
        formTitle.setForeground(palette.text().primary());
        formHint.setFont(type.caption().font());
        formHint.setForeground(palette.text().secondary());
        for (JLabel label : new JLabel[]{loginIdLabel, passwordLabel}) {
            label.setFont(type.label().font());
            label.setForeground(palette.text().primary());
        }
        for (JTextField input : new JTextField[]{loginId, password}) {
            input.setFont(type.body().font());
            input.setForeground(palette.text().primary());
            input.setCaretColor(palette.text().primary());
        }
        message.setFont(type.caption().font());
        message.setLineHeight(type.caption().lineHeight());
        showPassword.setIcon(AppIcons.icon(AppIcons.Glyph.EYE, AppMetrics.AUTH_INPUT_ICON, palette.text().secondary()));
        submit.applyTheme(theme);
        skip.applyTheme(theme);
        continueAsGuest.applyTheme(theme);
        form.applyTheme(theme);
        render(store.current());
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        return panel;
    }

    private static JPanel buttonRow(JButton button) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.add(button);
        return row;
    }

    private static void add(JPanel panel, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(child);
        if (gap > 0) {
            panel.add(Box.createVerticalStrut(gap));
        }
    }

    private final class FieldBox extends JPanel {
        private final JTextField field;

        FieldBox(JTextField field) {
            super(new BorderLayout());
            this.field = field;
            setOpaque(false);
            field.setOpaque(false);
            field.setBorder(BorderFactory.createEmptyBorder());
            setBorder(BorderFactory.createEmptyBorder(AppMetrics.FOCUS_RING, AppMetrics.SPACE_MD,
                    AppMetrics.FOCUS_RING, AppMetrics.SPACE_SM));
            add(field, BorderLayout.CENTER);
            field.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) { repaint(); }
                @Override public void focusLost(FocusEvent event) { repaint(); }
            });
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(0, AppMetrics.CONTROL + 2 * AppMetrics.FOCUS_RING);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Painting.smooth(graphics);
            try {
                var p = theme.palette();
                int ring = AppMetrics.FOCUS_RING;
                boolean focused = field.isFocusOwner();
                Painting.control(g, ring, ring, getWidth() - 2f * ring, getHeight() - 2f * ring,
                        AppMetrics.RADIUS_MD, p.surface().panel(), focused ? p.border().focus() : p.border().control(),
                        focused ? 2f : 1f, focused ? theme.focusRing() : null);
            } finally {
                g.dispose();
            }
        }
    }

    private final class Panel extends JPanel {
        Panel() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            var g = Painting.smooth(graphics);
            try {
                Painting.control(g, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                        theme.palette().action().hover(), null, 0f, null);
            } finally {
                g.dispose();
            }
        }
    }
}
