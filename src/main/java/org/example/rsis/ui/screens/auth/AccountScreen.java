package org.example.rsis.ui.screens.auth;

import org.example.rsis.application.security.AccountService.Field;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.review.OwnReview;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.FieldBox;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.ReviewCard;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.screens.detail.ReviewComposer;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 내 계정 · 내 리뷰(Figma 25-508): 왼쪽에 프로필 수정(이름·새 비밀번호)과 회원 탈퇴, 오른쪽에 내가 작성한 리뷰.
 * 로그인하지 않았으면 로그인 안내만 보인다.
 */
public final class AccountScreen implements ScreenLifecycle, ThemeAware {
    private static final char PASSWORD_MASK = '•';

    private final AccountContent root = new AccountContent();
    private final JScrollPane scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel title = new JLabel("내 계정 · 내 리뷰");
    private final JLabel subtitle = new JLabel("프로필과 비밀번호를 안전하게 변경하고, 내가 작성한 리뷰를 한곳에서 관리합니다.");
    private final JLabel guestText = new JLabel("로그인한 계정이 없습니다.");
    private final CardPanel guestCard;
    private final JPanel columns = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_LG, 0));

    // 프로필
    private final CardPanel profileCard;
    private final JLabel profileTitle = new JLabel("프로필 정보 수정");
    private final JTextField loginId = new JTextField();
    private final JTextField name = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmation = new JPasswordField();
    /** 입력칸(로그인 아이디는 검증 대상이 아니라 키가 null). */
    private final Map<Field, FormField> fields = new LinkedHashMap<>();
    private final JLabel profileMessage = new JLabel(" ");
    private final RsisButton reset;
    private final RsisButton save;

    // 탈퇴
    private final JPanel withdrawCard;
    private final JLabel withdrawTitle = new JLabel("회원 탈퇴");
    private final JLabel withdrawHint = new JLabel("탈퇴 전 확인 다이얼로그를 거쳐 안전하게 처리합니다.");
    private final RsisButton withdraw;

    // 리뷰
    private final CardPanel reviewsCard;
    private final JLabel reviewsTitle = new JLabel();
    private final StatePanel reviewsStatus;
    private final JPanel reviews = new JPanel();
    private final Pagination pagination;

    private final RsisButton login;
    private final RsisButton logout;
    private final StateStore<Optional<UserSession>> sessions;
    private final AccountController account;
    private final AccountReviewController controller;
    private final ReviewComposer composer;
    private final Runnable onWithdrawn;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private AccountReviewController.State rendered = AccountReviewController.State.GUEST;
    private AccountController.State renderedAccount = AccountController.State.INITIAL;
    private AppTheme theme;

    public AccountScreen(AppTheme theme, StateStore<Optional<UserSession>> sessions, Runnable onLogin,
                         AccountController account, AccountReviewController controller, ReviewComposer composer,
                         Runnable onWithdrawn) {
        this.theme = theme;
        this.sessions = sessions;
        this.account = account;
        this.controller = controller;
        this.composer = composer;
        this.onWithdrawn = onWithdrawn;
        guestText.putClientProperty("html.disable", Boolean.TRUE);
        login = new RsisButton("로그인", RsisButton.Tone.PRIMARY, theme);
        logout = new RsisButton("로그아웃", RsisButton.Tone.SECONDARY, theme);
        login.addActionListener(event -> onLogin.run());
        logout.addActionListener(event -> sessions.update(ignored -> Optional.empty()));

        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        header.setOpaque(false);
        var heading = column();
        add(heading, title, AppMetrics.SPACE_XS);
        add(heading, subtitle, 0);
        header.add(heading, BorderLayout.CENTER);
        var headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
        headerActions.setOpaque(false);
        headerActions.add(login);
        headerActions.add(logout);
        header.add(headerActions, BorderLayout.EAST);

        guestCard = new CardPanel(new BorderLayout(), theme);
        guestCard.add(guestText, BorderLayout.CENTER);

        // 프로필 카드
        reset = new RsisButton("변경 취소", RsisButton.Tone.SECONDARY, theme);
        save = new RsisButton("변경사항 저장", RsisButton.Tone.PRIMARY, theme);
        reset.addActionListener(event -> fill(renderedAccount));
        save.addActionListener(event -> account.save(name.getText(), password.getPassword(), confirmation.getPassword()));
        loginId.setEditable(false);
        loginId.setFocusable(false);
        profileCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        var form = column();
        add(form, profileTitle, AppMetrics.SPACE_LG);
        addField(form, null, loginId, "로그인 아이디 (변경 불가)", "계정 식별용 아이디·이메일");
        addField(form, Field.NAME, name, "이름", "리뷰와 관리자 수정 이력에 표시됩니다.");
        addField(form, Field.PASSWORD, password, "새 비밀번호", "변경할 경우에만 입력 · 영문·숫자 포함 8자 이상");
        addField(form, Field.CONFIRMATION, confirmation, "새 비밀번호 확인", "위 비밀번호와 똑같이 입력하세요.");
        add(form, profileMessage, AppMetrics.SPACE_SM);
        var formActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        formActions.setOpaque(false);
        formActions.add(reset);
        formActions.add(save);
        add(form, formActions, 0);
        profileCard.add(form, BorderLayout.CENTER);
        password.addActionListener(event -> save.doClick());
        confirmation.addActionListener(event -> save.doClick());

        // 탈퇴 카드
        withdraw = new RsisButton("탈퇴하기", RsisButton.Tone.DANGER, theme);
        withdraw.addActionListener(event -> openWithdrawal());
        withdrawCard = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0)) {
            @Override protected void paintComponent(Graphics g) {
                var g2 = Painting.smooth(g);
                try {
                    var p = AccountScreen.this.theme.palette();
                    Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_LG,
                            p.status().errorBg(), p.action().danger(), 1f, null);
                } finally {
                    g2.dispose();
                }
            }
        };
        withdrawCard.setOpaque(false);
        withdrawCard.setBorder(BorderFactory.createEmptyBorder(CardPanel.PADDING, CardPanel.PADDING, CardPanel.PADDING, CardPanel.PADDING));
        var withdrawCopy = column();
        add(withdrawCopy, withdrawTitle, AppMetrics.SPACE_XS);
        add(withdrawCopy, withdrawHint, 0);
        withdrawCard.add(withdrawCopy, BorderLayout.CENTER);
        var withdrawAction = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        withdrawAction.setOpaque(false);
        withdrawAction.add(withdraw);
        withdrawCard.add(withdrawAction, BorderLayout.EAST);

        var left = column();
        add(left, profileCard, AppMetrics.SPACE_LG);
        add(left, withdrawCard, 0);
        var leftWrap = new JPanel(new BorderLayout());
        leftWrap.setOpaque(false);
        leftWrap.add(left, BorderLayout.NORTH);

        // 리뷰 카드
        reviews.setOpaque(false);
        reviews.setLayout(new BoxLayout(reviews, BoxLayout.Y_AXIS));
        reviewsStatus = new StatePanel(theme);
        pagination = new Pagination(theme);
        pagination.onPageSelected(controller::goToPage);
        JPanel reviewContent = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));
        reviewContent.setOpaque(false);
        reviewContent.add(reviewsStatus, BorderLayout.NORTH);
        reviewContent.add(reviews, BorderLayout.CENTER);
        reviewsCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        JPanel reviewsHeader = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        reviewsHeader.setOpaque(false);
        reviewsHeader.add(reviewsTitle, BorderLayout.CENTER);
        reviewsHeader.add(pagination, BorderLayout.EAST);
        reviewsCard.add(reviewsHeader, BorderLayout.NORTH);
        reviewsCard.add(reviewContent, BorderLayout.CENTER);
        var rightWrap = new JPanel(new BorderLayout());
        rightWrap.setOpaque(false);
        rightWrap.add(reviewsCard, BorderLayout.NORTH);

        columns.setOpaque(false);
        columns.add(leftWrap);
        columns.add(rightWrap);
        JPanel body = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        body.setOpaque(false);
        body.add(guestCard, BorderLayout.NORTH);
        body.add(columns, BorderLayout.CENTER);

        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(header, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        applyTheme(theme);
    }

    @Override public JComponent component() { return scroll; }

    @Override
    public void onEnter(ScreenRoute route) {
        subscriptions.add(sessions.subscribe(session -> session.map(UserSession::userId), userId -> {
            boolean signedIn = userId.isPresent();
            guestCard.setVisible(!signedIn);
            columns.setVisible(signedIn);
            login.setVisible(!signedIn);
            logout.setVisible(signedIn);
            controller.showUser(sessions.current().orElse(null));
            account.load();
            root.revalidate();
        }));
        subscriptions.add(controller.subscribe(this::renderReviews));
        subscriptions.add(account.subscribe(this::renderAccount));
    }

    @Override
    public void onLeave() {
        subscriptions.close();
        controller.showUser(null);
        password.setText("");
        confirmation.setText("");
        renderReviews(AccountReviewController.State.GUEST);
    }

    private void renderAccount(AccountController.State state) {
        boolean profileChanged = !state.profile().equals(renderedAccount.profile());
        renderedAccount = state;
        if (profileChanged) {
            fill(state);
        }
        fields.forEach((key, field) -> {
            String error = key == null ? null : state.errors().get(key);
            field.box().setInvalid(error != null);
            field.helper().setText(error != null ? error : field.guidance());
            field.helper().setForeground(error != null ? theme.palette().status().errorText() : theme.palette().text().secondary());
        });
        String message = state.saving() ? "저장하는 중…" : state.errors().containsKey(Field.ACCOUNT)
                ? state.errors().get(Field.ACCOUNT) : state.message();
        profileMessage.setText(message.isEmpty() ? " " : message);
        profileMessage.setForeground(state.errors().isEmpty() ? theme.palette().text().accent() : theme.palette().status().errorText());
        boolean ready = state.profile().isPresent() && !state.saving() && !state.loading();
        save.setEnabled(ready);
        reset.setEnabled(ready);
        name.setEnabled(ready);
        password.setEnabled(ready);
        confirmation.setEnabled(ready);
        withdraw.setEnabled(ready);
        if (!state.saving() && state.errors().isEmpty() && !state.message().isEmpty()) {
            password.setText("");
            confirmation.setText("");
        }
        root.revalidate();
        root.repaint();
    }

    /** 입력칸을 저장된 값으로 되돌린다. */
    private void fill(AccountController.State state) {
        loginId.setText(state.profile().map(p -> p.loginId()).orElse(""));
        name.setText(state.profile().map(p -> p.displayName()).orElse(""));
        password.setText("");
        confirmation.setText("");
    }

    private void openWithdrawal() {
        var owner = SwingUtilities.getWindowAncestor(root);
        var profile = renderedAccount.profile();
        if (owner == null || profile.isEmpty()) {
            return;
        }
        withdraw.setEnabled(false);
        account.footprint(footprint -> {
            withdraw.setEnabled(true);
            new WithdrawalDialog(owner, theme, profile.get(), footprint, account, onWithdrawn).setVisible(true);
        }, () -> {
            withdraw.setEnabled(true);
            JOptionPane.showMessageDialog(root, "탈퇴 정보를 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.", "회원 탈퇴",
                    JOptionPane.WARNING_MESSAGE);
        });
    }

    private void renderReviews(AccountReviewController.State state) {
        rendered = state;
        var page = state.page();
        reviewsCard.setVisible(state.phase() != AccountReviewController.Phase.GUEST);
        reviewsTitle.setText("내가 작성한 리뷰 (%,d건)".formatted(page.totalCount()));
        reviews.removeAll();
        boolean actionsEnabled = !state.deleting() && state.phase() == AccountReviewController.Phase.READY;
        for (OwnReview review : page.items()) {
            if (reviews.getComponentCount() > 0) {
                reviews.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
            }
            var row = new ReviewCard(review.review(), theme, review.storeName() + " · 내 리뷰",
                    reviewActions(review, actionsEnabled));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            reviews.add(row);
        }
        pagination.setVisible(page.totalPages() > 1 && actionsEnabled);
        if (pagination.isVisible()) {
            pagination.setPage(page.request().page(), page.totalPages(), page.totalCount());
        }
        reviewsStatus.setVisible(state.deleting() || page.isEmpty() || !state.message().isEmpty()
                || state.phase() == AccountReviewController.Phase.LOADING);
        if (state.deleting()) {
            reviewsStatus.show(StatePanel.Kind.LOADING, "리뷰를 삭제하는 중", "", null, null);
        } else if (state.phase() == AccountReviewController.Phase.LOADING) {
            reviewsStatus.show(StatePanel.Kind.LOADING, "내 리뷰를 불러오는 중", "", null, null);
        } else if (!state.message().isEmpty()) {
            reviewsStatus.show(StatePanel.Kind.ERROR, state.message(), "", "목록 새로고침", controller::refresh);
        } else if (page.isEmpty()) {
            reviewsStatus.show(StatePanel.Kind.EMPTY, "작성한 리뷰가 없습니다",
                    "음식점 상세에서 방문 리뷰를 남길 수 있습니다.", null, null);
        }
        root.revalidate();
        root.repaint();
    }

    private JPanel reviewActions(OwnReview review, boolean enabled) {
        var modify = new RsisButton("수정", RsisButton.Tone.GHOST, theme);
        var delete = new RsisButton("삭제", RsisButton.Tone.DANGER, theme);
        modify.getAccessibleContext().setAccessibleName(review.review().title() + " 수정");
        delete.getAccessibleContext().setAccessibleName(review.review().title() + " 삭제");
        modify.setEnabled(enabled);
        delete.setEnabled(enabled);
        modify.addActionListener(event -> {
            var owner = SwingUtilities.getWindowAncestor(root);
            if (owner != null) {
                composer.edit(owner, theme, review, () -> controller.reviewEdited(review));
            }
        });
        delete.addActionListener(event -> confirmDelete(review));
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
        actions.setOpaque(false);
        actions.add(modify);
        actions.add(delete);
        return actions;
    }

    private void confirmDelete(OwnReview review) {
        var message = new WrappedLabel();
        message.setFont(theme.type().body().font());
        message.setForeground(theme.palette().text().primary());
        message.setText("‘" + review.review().title() + "’ 리뷰를 삭제할까요?");
        String[] choices = {"취소", "삭제"};
        int choice = JOptionPane.showOptionDialog(root, message, "리뷰 삭제", JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, choices, choices[0]);
        if (choice == 1) {
            controller.delete(review);
        }
    }

    private void addField(JPanel form, Field key, JTextField input, String text, String guidance) {
        var label = new JLabel(text);
        label.setLabelFor(input);
        input.getAccessibleContext().setAccessibleName(text);
        var box = new FieldBox(input);
        if (input instanceof JPasswordField masked) {
            masked.putClientProperty("JPasswordField.cutCopyAllowed", Boolean.FALSE);
            masked.setEchoChar(PASSWORD_MASK);
        }
        var helper = new JLabel(guidance);
        fields.put(key, new FormField(label, box, helper, guidance));
        add(form, label, AppMetrics.SPACE_XS);
        add(form, box, AppMetrics.SPACE_XS);
        add(form, helper, AppMetrics.SPACE_MD);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        var type = theme.type();
        root.setBackground(p.surface().canvas());
        scroll.getViewport().setBackground(p.surface().canvas());
        title.setFont(type.title().font());
        title.setForeground(p.text().primary());
        subtitle.setFont(type.caption().font());
        subtitle.setForeground(p.text().secondary());
        guestText.setFont(type.body().font());
        guestText.setForeground(p.text().primary());
        for (JLabel heading : new JLabel[]{profileTitle, reviewsTitle}) {
            heading.setFont(type.heading().font());
            heading.setForeground(p.text().primary());
        }
        fields.values().forEach(field -> {
            field.box().applyTheme(theme);
            field.label().setFont(type.label().font());
            field.label().setForeground(p.text().primary());
            field.helper().setFont(type.caption().font());
            field.helper().setForeground(p.text().secondary());
        });
        loginId.setForeground(p.text().secondary());
        profileMessage.setFont(type.caption().font());
        withdrawTitle.setFont(type.heading().font());
        withdrawTitle.setForeground(p.status().errorText());
        withdrawHint.setFont(type.caption().font());
        withdrawHint.setForeground(p.text().secondary());
        guestCard.applyTheme(theme);
        profileCard.applyTheme(theme);
        reviewsCard.applyTheme(theme);
        reviewsStatus.applyTheme(theme);
        pagination.applyTheme(theme);
        for (RsisButton button : new RsisButton[]{login, logout, reset, save, withdraw}) {
            button.applyTheme(theme);
        }
        renderReviews(rendered);
        renderAccount(renderedAccount);
    }

    private static JPanel column() {
        var result = new JPanel();
        result.setOpaque(false);
        result.setLayout(new BoxLayout(result, BoxLayout.Y_AXIS));
        return result;
    }

    private static void add(JPanel column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }

    private record FormField(JLabel label, FieldBox box, JLabel helper, String guidance) { }

    private static final class AccountContent extends JPanel implements Scrollable {
        AccountContent() {
            super(new BorderLayout(0, AppMetrics.SPACE_XL));
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return AppMetrics.SPACE_LG;
        }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(AppMetrics.SPACE_LG, visible.height - AppMetrics.SPACE_LG);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
