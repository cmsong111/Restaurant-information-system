package org.example.rsis.ui.screens.auth;

import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.review.OwnReview;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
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
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.util.Optional;

/** 세션 요약과 본인이 작성한 리뷰의 목록 및 관리 진입점. */
public final class AccountScreen implements ScreenLifecycle, ThemeAware {
    private final AccountContent root = new AccountContent();
    private final JScrollPane scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel title = new JLabel("내 계정 · 내 리뷰");
    private final JLabel summary = new JLabel();
    private final CardPanel card;
    private final CardPanel reviewsCard;
    private final JLabel reviewsTitle = new JLabel();
    private final StatePanel reviewsStatus;
    private final JPanel reviews = new JPanel();
    private final Pagination pagination;
    private final RsisButton login;
    private final RsisButton logout;
    private final StateStore<Optional<UserSession>> sessions;
    private final AccountReviewController controller;
    private final ReviewComposer composer;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private AccountReviewController.State rendered = AccountReviewController.State.GUEST;
    private AppTheme theme;

    public AccountScreen(AppTheme theme, StateStore<Optional<UserSession>> sessions, Runnable onLogin,
                         AccountReviewController controller, ReviewComposer composer) {
        this.sessions = sessions;
        this.controller = controller;
        this.composer = composer;
        summary.putClientProperty("html.disable", Boolean.TRUE);
        login = new RsisButton("로그인", RsisButton.Tone.PRIMARY, theme);
        logout = new RsisButton("로그아웃", RsisButton.Tone.SECONDARY, theme);
        login.addActionListener(event -> onLogin.run());
        logout.addActionListener(event -> sessions.update(ignored -> Optional.empty()));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
        actions.setOpaque(false);
        actions.add(login);
        actions.add(logout);
        card = new CardPanel(new BorderLayout(AppMetrics.SPACE_MD, 0), theme);
        card.add(summary, BorderLayout.CENTER);
        card.add(actions, BorderLayout.EAST);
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
        JPanel body = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        body.setOpaque(false);
        body.add(card, BorderLayout.NORTH);
        body.add(reviewsCard, BorderLayout.CENTER);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(title, BorderLayout.NORTH);
        root.add(body, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        applyTheme(theme);
    }

    @Override public JComponent component() { return scroll; }

    @Override
    public void onEnter(ScreenRoute route) {
        subscriptions.add(sessions.subscribe(session -> session, session -> {
            summary.setText(session.map(user -> user.displayName() + " · " + user.role().label())
                    .orElse("로그인한 계정이 없습니다."));
            login.setVisible(session.isEmpty());
            logout.setVisible(session.isPresent());
            controller.showUser(session.orElse(null));
            root.revalidate();
        }));
        subscriptions.add(controller.subscribe(this::renderReviews));
    }

    @Override
    public void onLeave() {
        subscriptions.close();
        controller.showUser(null);
        renderReviews(AccountReviewController.State.GUEST);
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

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        root.setBackground(theme.palette().surface().canvas());
        scroll.getViewport().setBackground(theme.palette().surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(theme.palette().text().primary());
        summary.setFont(theme.type().body().font());
        summary.setForeground(theme.palette().text().primary());
        card.applyTheme(theme);
        reviewsCard.applyTheme(theme);
        reviewsTitle.setFont(theme.type().heading().font());
        reviewsTitle.setForeground(theme.palette().text().primary());
        reviewsStatus.applyTheme(theme);
        pagination.applyTheme(theme);
        login.applyTheme(theme);
        logout.applyTheme(theme);
        renderReviews(rendered);
    }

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
