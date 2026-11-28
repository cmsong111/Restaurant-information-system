package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.security.RegistrationService.Field;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.FieldBox;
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
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSeparator;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridBagLayout;
import java.util.EnumMap;
import java.util.Map;

public final class SignUpScreen implements ScreenLifecycle, ThemeAware {
    private static final char PASSWORD_MASK = '\u2022';

    private final JPanel root = new JPanel(new BorderLayout());
    private final JPanel formArea = new JPanel(new GridBagLayout());
    private final JPanel brand = new JPanel(new BorderLayout());
    private final WrappedLabel brandTitle = new WrappedLabel().followWidth();
    private final WrappedLabel brandBody = new WrappedLabel().followWidth();
    private final JLabel guestTitle = new JLabel("API 키 · 계정 없이 먼저 둘러보기");
    private final JLabel guestHint = new JLabel("첫 실행 시 로컬 H2 DB가 자동 생성됩니다.");
    private final JLabel title = new JLabel("회원가입");
    private final JLabel intro = new JLabel("이 기기에서 사용할 새 계정을 만듭니다.");
    private final JLabel existing = new JLabel("이미 계정이 있으신가요?");
    private final JSeparator divider = new JSeparator();
    private final JLabel message = new JLabel();
    private final Map<Field, FormField> fields = new EnumMap<>(Field.class);
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmation = new JPasswordField();
    private final CardPanel form;
    private final RsisButton submit;
    private final RsisButton back;
    private final RsisButton login;
    private final RsisButton guest;
    private final StateStore<SignUpController.State> store;
    private final SignUpController controller;
    private AppTheme theme;
    private Subscription subscription = Subscription.NONE;
    private boolean active;

    public SignUpScreen(AppTheme theme, StateStore<SignUpController.State> store, SignUpController controller,
                        Runnable onLogin, Runnable onGuest) {
        this.store = store;
        this.controller = controller;
        back = new RsisButton("← 로그인으로 돌아가기", RsisButton.Tone.GHOST, theme);
        login = new RsisButton("로그인하기 →", RsisButton.Tone.GHOST, theme);
        guest = new RsisButton("오프라인으로 시작 →", RsisButton.Tone.SECONDARY, theme);
        submit = new RsisButton("회원가입 완료", RsisButton.Tone.PRIMARY, theme);
        back.addActionListener(event -> onLogin.run());
        login.addActionListener(event -> onLogin.run());
        guest.addActionListener(event -> onGuest.run());
        submit.addActionListener(event -> submit());

        Box content = Box.createVerticalBox();
        add(content, back, AppMetrics.SPACE_XS);
        add(content, title, AppMetrics.SPACE_XS);
        add(content, intro, AppMetrics.SPACE_MD);
        addField(content, Field.NAME, new JTextField(), "이름", "리뷰 작성자 이름으로 표시됩니다.");
        addField(content, Field.EMAIL, new JTextField(), "이메일 (아이디)", "로그인 아이디로 사용됩니다.");
        addField(content, Field.PASSWORD, password, "비밀번호", "영문과 숫자를 포함해 8자 이상 입력하세요.");
        addField(content, Field.CONFIRMATION, confirmation, "비밀번호 확인", "");
        input(Field.NAME).addActionListener(event -> input(Field.EMAIL).requestFocusInWindow());
        input(Field.EMAIL).addActionListener(event -> password.requestFocusInWindow());
        password.addActionListener(event -> confirmation.requestFocusInWindow());
        confirmation.addActionListener(event -> submit());
        add(content, message, AppMetrics.SPACE_XS);
        JPanel submitRow = new JPanel(new BorderLayout());
        submitRow.setOpaque(false);
        submitRow.add(submit);
        add(content, submitRow, AppMetrics.SPACE_SM);
        add(content, divider, AppMetrics.SPACE_XS);
        JPanel loginRow = new JPanel(new FlowLayout(FlowLayout.CENTER, AppMetrics.SPACE_XS, 0));
        loginRow.setOpaque(false);
        loginRow.add(existing);
        loginRow.add(login);
        add(content, loginRow, 0);

        form = new CardPanel(new BorderLayout(), theme) {
            @Override public Dimension getPreferredSize() {
                return new Dimension(AppMetrics.DIALOG_WIDTH, super.getPreferredSize().height);
            }
        };
        form.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_XL, AppMetrics.SPACE_2XL));
        form.add(content);
        formArea.add(form);
        JScrollPane scroll = new JScrollPane(formArea, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.CONTROL_SMALL);
        root.add(scroll, BorderLayout.CENTER);
        root.add(brand, BorderLayout.WEST);
        buildBrand();
        applyTheme(theme);
    }

    private void buildBrand() {
        brandTitle.setText("부산 공공데이터 기반\n음식점 정보 시스템");
        brandBody.setText("로컬에 저장된 부산 음식점은 인터넷 연결 없이도 탐색할 수 있습니다.");
        Box brandCopy = Box.createVerticalBox();
        add(brandCopy, brandTitle, AppMetrics.SPACE_MD);
        add(brandCopy, brandBody, 0);
        brand.setPreferredSize(new Dimension(AppMetrics.AUTH_BRAND_WIDTH, 0));
        brand.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_3XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_3XL, AppMetrics.SPACE_2XL));
        brand.add(brandCopy, BorderLayout.NORTH);

        JPanel guestCard = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                var g = Painting.smooth(graphics);
                try {
                    var palette = theme.palette();
                    var fill = theme.isDark() ? palette.surface().selected() : palette.action().hover();
                    Painting.control(g, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, fill, null, 0f, null);
                } finally {
                    g.dispose();
                }
            }
        };
        guestCard.setOpaque(false);
        guestCard.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG,
                AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        Box guestCopy = Box.createVerticalBox();
        add(guestCopy, guestTitle, AppMetrics.SPACE_SM);
        add(guestCopy, guestHint, AppMetrics.SPACE_SM);
        add(guestCopy, guest, 0);
        guestCard.add(guestCopy);
        brand.add(guestCard, BorderLayout.SOUTH);
    }

    private void addField(Box content, Field key, JTextField input, String text, String guidance) {
        var label = new JLabel(text);
        label.setLabelFor(input);
        var box = new FieldBox(input);
        var helper = new JLabel(guidance);
        JButton eye = null;
        if (input instanceof JPasswordField masked) {
            masked.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
            eye = new JButton();
            eye.setContentAreaFilled(false);
            eye.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XS, AppMetrics.SPACE_SM,
                    AppMetrics.SPACE_XS, AppMetrics.SPACE_XS));
            JButton toggle = eye;
            setPasswordVisible(masked, toggle, text, false);
            toggle.addActionListener(event -> setPasswordVisible(masked, toggle, text, masked.echoCharIsSet()));
            box.add(toggle, BorderLayout.EAST);
        }
        fields.put(key, new FormField(input, box, label, helper, guidance, eye));
        add(content, label, AppMetrics.SPACE_XS);
        add(content, box, AppMetrics.SPACE_XS);
        add(content, helper, AppMetrics.SPACE_SM);
    }

    private static void setPasswordVisible(JPasswordField field, JButton button, String label, boolean visible) {
        field.setEchoChar(visible ? (char) 0 : PASSWORD_MASK);
        String action = label + (visible ? " 숨기기" : " 표시");
        button.setToolTipText(action);
        button.getAccessibleContext().setAccessibleName(action);
    }

    private static void add(Box column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }

    private JTextField input(Field field) {
        return fields.get(field).input();
    }

    private void submit() {
        char[] value = password.getPassword();
        char[] repeated = confirmation.getPassword();
        clearPasswords();
        controller.submit(input(Field.NAME).getText(), input(Field.EMAIL).getText(), value, repeated);
    }

    private void clearPasswords() {
        for (Field key : new Field[]{Field.PASSWORD, Field.CONFIRMATION}) {
            FormField field = fields.get(key);
            field.input().setText("");
            setPasswordVisible((JPasswordField) field.input(), field.eye(), field.label().getText(), false);
        }
    }

    private void render(SignUpController.State state) {
        boolean enabled = !state.saving();
        submit.setEnabled(enabled);
        back.setEnabled(enabled);
        login.setEnabled(enabled);
        guest.setEnabled(enabled);
        fields.forEach((key, field) -> {
            String error = state.errors().get(key);
            field.box().setInvalid(error != null);
            field.helper().setText(error == null ? field.guidance() : error);
            field.helper().setForeground(error == null ? theme.palette().text().muted() : theme.palette().status().errorText());
            field.input().getAccessibleContext().setAccessibleDescription(field.helper().getText());
            field.input().setEnabled(enabled);
            if (field.eye() != null) {
                field.eye().setEnabled(enabled);
            }
        });
        message.setText(state.message());
        message.setForeground(state.saving() ? theme.palette().status().infoText() : theme.palette().status().errorText());
        message.setVisible(!state.message().isEmpty());
        root.revalidate();
        root.repaint();
    }

    @Override public JComponent component() { return root; }

    @Override public void onEnter(ScreenRoute route) {
        active = true;
        subscription = store.subscribe(state -> state, state -> {
            render(state);
            state.errors().keySet().stream().min(Enum::compareTo)
                    .ifPresent(field -> input(field == Field.CONFIRMATION ? Field.PASSWORD : field).requestFocusInWindow());
        });
        SwingUtilities.invokeLater(() -> {
            if (active) {
                input(Field.NAME).requestFocusInWindow();
            }
        });
    }

    @Override public void onLeave() {
        active = false;
        subscription.close();
        subscription = Subscription.NONE;
        controller.leave();
        input(Field.NAME).setText("");
        input(Field.EMAIL).setText("");
        clearPasswords();
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var palette = theme.palette();
        var type = theme.type();
        formArea.setBackground(palette.surface().canvas());
        brand.setBackground(palette.surface().inverse());
        brandTitle.setFont(type.display().font());
        brandTitle.setLineHeight(type.display().lineHeight());
        brandTitle.setForeground(palette.text().inverse());
        brandBody.setFont(type.body().font());
        brandBody.setLineHeight(type.body().lineHeight());
        brandBody.setForeground(palette.text().onInverseMuted());
        guestTitle.setFont(type.subheading().font());
        guestTitle.setForeground(palette.text().inverse());
        guestHint.setFont(type.caption().font());
        guestHint.setForeground(theme.isDark() ? palette.text().secondary() : palette.text().onInverseMuted());
        title.setFont(type.title().font());
        title.setForeground(palette.text().primary());
        for (JLabel label : new JLabel[]{intro, existing, message}) {
            label.setFont(type.caption().font());
            label.setForeground(palette.text().secondary());
        }
        divider.setForeground(palette.border().subtle());
        fields.values().forEach(field -> {
            field.box().applyTheme(theme);
            field.label().setFont(type.label().font());
            field.label().setForeground(palette.text().primary());
            field.helper().setFont(type.caption().font());
            if (field.eye() != null) {
                field.eye().setIcon(AppIcons.icon(AppIcons.Glyph.EYE,
                        AppMetrics.AUTH_INPUT_ICON, palette.text().secondary()));
            }
        });
        for (RsisButton button : new RsisButton[]{back, login, guest, submit}) {
            button.applyTheme(theme);
        }
        form.applyTheme(theme);
        render(store.current());
    }

    private record FormField(JTextField input, FieldBox box, JLabel label, JLabel helper, String guidance, JButton eye) { }
}
