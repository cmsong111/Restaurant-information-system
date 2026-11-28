package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.store.AdminStoreDetailService.Detail;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.MenuItemCard;
import org.example.rsis.ui.components.widget.RatingStars;
import org.example.rsis.ui.components.widget.ReviewCard;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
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
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class AdminStoreDetailScreen implements ScreenLifecycle, ThemeAware {
    private final JPanel root = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
    private final JPanel content = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private final AdminStoreDetailController controller;
    private final RsisButton back;
    private final RsisButton editStore;
    private final RsisButton addMenu;
    private final StatePanel status;
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final JPanel feedback = new JPanel(new BorderLayout());
    private final JPanel results = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
    private final JPanel columns = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_LG, 0));
    private final CardPanel summary;
    private final CardPanel menuCard;
    private final CardPanel reviewCard;
    private final Column menus = new Column();
    private final Column reviews = new Column();
    private final JScrollPane menuScroll = scroll(menus);
    private final JScrollPane reviewScroll = scroll(reviews);
    private final Pagination pagination;
    private final JLabel menuTitle = new JLabel("메뉴 관리 (수정 · 삭제)");
    private final JLabel reviewTitle = new JLabel();
    private AdminStoreDetailController.State current = AdminStoreDetailController.State.INITIAL;
    private AppTheme theme;

    public AdminStoreDetailScreen(AppTheme theme, AdminStoreDetailController controller, Runnable returnToStores) {
        this.controller = controller;
        back = button("← 내 매장 관리로", RsisButton.Tone.SECONDARY, theme, returnToStores);
        editStore = button("매장 정보 수정", RsisButton.Tone.SECONDARY, theme, returnToStores);
        addMenu = button("+ 새 메뉴 추가", RsisButton.Tone.PRIMARY, theme, () -> editMenu(null));
        var toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        toolbar.add(back, BorderLayout.WEST);
        toolbar.add(actions(editStore, addMenu), BorderLayout.EAST);
        root.add(toolbar, BorderLayout.NORTH);
        root.add(content, BorderLayout.CENTER);
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));

        summary = new CardPanel(new BorderLayout(AppMetrics.SPACE_SM, AppMetrics.SPACE_XS), theme);
        results.add(summary, BorderLayout.NORTH);
        menuCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        reviewCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        menuCard.add(menuTitle, BorderLayout.NORTH);
        menuCard.add(menuScroll, BorderLayout.CENTER);
        reviewCard.add(reviewTitle, BorderLayout.NORTH);
        reviewCard.add(reviewScroll, BorderLayout.CENTER);
        pagination = new Pagination(theme);
        pagination.onPageSelected(controller::load);
        reviewCard.add(pagination, BorderLayout.SOUTH);
        columns.setOpaque(false);
        columns.add(menuCard);
        columns.add(reviewCard);
        results.add(columns, BorderLayout.CENTER);

        status = new StatePanel(theme);
        feedback.setOpaque(false);
        feedback.add(status, BorderLayout.NORTH);
        feedback.add(message, BorderLayout.CENTER);
        content.add(feedback, BorderLayout.NORTH);
        content.add(results, BorderLayout.CENTER);
        results.setOpaque(false);
        content.setOpaque(false);
        applyTheme(theme);
    }

    @Override public JComponent component() {
        return root;
    }

    @Override public void onEnter(ScreenRoute route) {
        subscriptions.add(controller.subscribe(this::render));
        controller.enter(((ScreenRoute.AdminStoreDetail) route).storeId());
    }

    @Override public void onLeave() {
        subscriptions.close();
        controller.leave();
        render(AdminStoreDetailController.State.INITIAL);
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        root.setBackground(theme.palette().surface().canvas());
        for (ThemeAware component : new ThemeAware[]{back, editStore, addMenu, summary, menuCard, reviewCard, pagination, status}) {
            component.applyTheme(theme);
        }
        for (var title : new JLabel[]{menuTitle, reviewTitle}) {
            title.setFont(theme.type().heading().font());
            title.setForeground(theme.palette().text().primary());
        }
        message.setFont(theme.type().body().font());
        message.setLineHeight(theme.type().body().lineHeight());
        render(current);
    }

    private void render(AdminStoreDetailController.State state) {
        var prior = current.detail();
        current = state;
        var detail = state.detail();
        boolean available = detail != null;
        boolean busy = state.loading() || state.saving();
        editStore.setEnabled(available && !busy);
        addMenu.setEnabled(available && !busy);
        results.setVisible(available);
        status.setVisible(!available);
        feedback.setVisible(!available || busy || !state.writeError().isEmpty());
        message.setVisible(available && (busy || !state.writeError().isEmpty()));
        message.setForeground(state.writeError().isEmpty()
                ? theme.palette().text().secondary() : theme.palette().status().errorText());
        message.setText(state.saving() ? "저장하는 중…" : state.loading() ? "갱신하는 중…" : state.writeError());

        if (available) {
            renderDetail(detail, !busy);
            if (prior == null || prior.store().id() != detail.store().id()) {
                menuScroll.getVerticalScrollBar().setValue(0);
            }
            if (prior == null || !prior.reviews().request().equals(detail.reviews().request())) {
                reviewScroll.getVerticalScrollBar().setValue(0);
            }
        } else if (state.loadError().isEmpty()) {
            status.show(StatePanel.Kind.LOADING, "매장 정보를 불러오는 중", "", null, null);
        } else {
            status.show(StatePanel.Kind.ERROR, state.loadError(), "매장 상태와 관리 권한을 확인해 주세요.", "다시 시도", controller::retry);
        }
        root.revalidate();
        root.repaint();
    }

    private void renderDetail(Detail detail, boolean enabled) {
        var store = detail.store();
        summary.removeAll();
        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, AppMetrics.SPACE_XS));
        header.setOpaque(false);
        var name = label(store.name(), true);
        name.setToolTipText("매장 이름 · " + store.name());
        header.add(name, BorderLayout.CENTER);
        var rating = new RatingStars(RatingStars.Style.PILL, 16, AppMetrics.SPACE_XS, theme);
        rating.setRating(detail.rating().average(), "%s (리뷰 %d건)".formatted(detail.rating().averageLabel(), detail.rating().count()));
        header.add(actions(rating, label("등록 메뉴 %d개".formatted(detail.menus().size()), false)), BorderLayout.EAST);
        if (!store.certifications().isEmpty()) {
            var badges = new JPanel(new FlowLayout(FlowLayout.LEADING, AppMetrics.SPACE_XS, 0));
            badges.setOpaque(false);
            store.certifications().stream().sorted().forEach(certification -> badges.add(Badge.forCertification(certification, theme)));
            header.add(badges, BorderLayout.SOUTH);
        }
        summary.add(header, BorderLayout.CENTER);
        var details = Stream.of(store.address(), store.phone().orElse(""), store.businessHours().orElse(""))
                .filter(value -> !value.isBlank()).collect(Collectors.joining(" · "));
        var metadata = new WrappedLabel().followWidth();
        metadata.setText(details);
        metadata.setFont(theme.type().caption().font());
        metadata.setLineHeight(theme.type().caption().lineHeight());
        metadata.setForeground(theme.palette().text().secondary());
        summary.add(metadata, BorderLayout.SOUTH);

        menus.removeAll();
        if (detail.menus().isEmpty()) {
            menus.addRow(label("등록된 메뉴가 없습니다.", false));
        }
        for (var item : detail.menus()) {
            var edit = rowButton("수정", RsisButton.Tone.SECONDARY, () -> editMenu(item));
            edit.getAccessibleContext().setAccessibleName(item.name() + " 수정");
            var delete = rowButton("삭제", RsisButton.Tone.DANGER_SOFT,
                    () -> confirmDelete("메뉴 삭제", "이 메뉴를 삭제할까요?", () -> controller.deleteMenu(item.id())));
            delete.getAccessibleContext().setAccessibleName(item.name() + " 삭제");
            edit.setEnabled(enabled);
            delete.setEnabled(enabled);
            menus.addRow(new MenuItemCard(item, theme, actions(edit, delete)));
        }
        reviews.removeAll();
        var page = detail.reviews();
        reviewTitle.setText("리뷰 관리 (%d건)".formatted(page.totalCount()));
        if (page.isEmpty()) {
            reviews.addRow(label("등록된 리뷰가 없습니다.", false));
        }
        for (var review : page.items()) {
            var delete = rowButton("관리자 삭제", RsisButton.Tone.DANGER_SOFT,
                    () -> confirmDelete("리뷰 삭제", "이 리뷰를 공개 목록에서 삭제할까요?", () -> controller.deleteReview(review.id())));
            delete.getAccessibleContext().setAccessibleName(review.title() + " 리뷰 관리자 삭제");
            delete.setEnabled(enabled);
            reviews.addRow(ReviewCard.forModerator(review, theme, delete));
        }
        pagination.setPage(page.request().page(), page.totalPages(), page.totalCount());
        pagination.setVisible(page.totalPages() > 1 && enabled);
    }

    private void editMenu(MenuItem item) {
        AdminEditorDialog.menu(SwingUtilities.getWindowAncestor(root), theme, item,
                (draft, complete) -> controller.saveMenu(item == null ? null : item.id(), draft, complete));
    }

    private void confirmDelete(String title, String prompt, Runnable delete) {
        if (JOptionPane.showConfirmDialog(root, prompt, title, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION) {
            delete.run();
        }
    }

    private JLabel label(String text, boolean heading) {
        var label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(text);
        label.setFont(heading ? theme.type().heading().font() : theme.type().body().font());
        label.setForeground(heading ? theme.palette().text().primary() : theme.palette().text().secondary());
        return label;
    }

    private static RsisButton button(String label, RsisButton.Tone tone, AppTheme theme, Runnable action) {
        var button = new RsisButton(label, tone, theme);
        button.addActionListener(event -> action.run());
        return button;
    }

    private RsisButton rowButton(String label, RsisButton.Tone tone, Runnable action) {
        var button = new RsisButton(label, tone, theme, true);
        button.addActionListener(event -> action.run());
        return button;
    }

    private static JPanel actions(JComponent... components) {
        var row = new JPanel(new FlowLayout(FlowLayout.TRAILING, AppMetrics.SPACE_XS, 0));
        row.setOpaque(false);
        for (var component : components) {
            row.add(component);
        }
        return row;
    }

    private static JScrollPane scroll(JComponent column) {
        var pane = new JScrollPane(column, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.setOpaque(false);
        pane.getViewport().setOpaque(false);
        pane.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        return pane;
    }

    private static final class Column extends JPanel implements Scrollable {
        Column() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

        void addRow(JComponent item) {
            if (getComponentCount() > 0) {
                add(javax.swing.Box.createVerticalStrut(AppMetrics.SPACE_SM));
            }
            item.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(item);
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
