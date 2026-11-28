package org.example.rsis.ui.screens.bookmark;

import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.widget.RestaurantList;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.util.Objects;
import java.util.function.LongConsumer;

public final class BookmarkListPanel extends CardPanel {
    private final JLabel title = new JLabel("즐겨찾기한 음식점");
    private final JLabel count = new JLabel();
    private final StatePanel status;
    private final RestaurantList list;
    private final Pagination pagination;
    private final BookmarkController controller;
    private final Runnable onLogin;
    private Long selectedStoreId;

    public BookmarkListPanel(AppTheme theme, BookmarkController controller, Runnable onLogin, LongConsumer onOpen) {
        super(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        this.controller = controller;
        this.onLogin = onLogin;
        status = new StatePanel(theme);
        status.setPreferredWidth(AppMetrics.DIALOG_WIDTH / 2);
        pagination = new Pagination(theme);
        pagination.onPageSelected(controller::goToPage);
        list = new RestaurantList(theme);
        list.getAccessibleContext().setAccessibleName("즐겨찾기한 음식점 목록");
        list.openOnClick();
        list.onOpen(store -> {
            selectedStoreId = store.id();
            onOpen.accept(store.id());
        });
        JPanel header = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        header.setOpaque(false);
        header.add(title, BorderLayout.CENTER);
        header.add(count, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        JPanel rows = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
        rows.setOpaque(false);
        rows.add(status, BorderLayout.NORTH);
        rows.add(list, BorderLayout.CENTER);
        rows.add(pagination, BorderLayout.SOUTH);
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(rows, BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        applyTheme(theme);
    }

    public void render(BookmarkController.State state) {
        var page = state.page();
        boolean hasItems = !page.items().isEmpty();
        count.setVisible(hasItems);
        count.setText("%,d곳 저장됨".formatted(page.totalCount()));
        list.setVisible(hasItems);
        list.setItems(page.items());
        if (hasItems && list.isSelectionEmpty()) {
            list.selectStore(Objects.requireNonNullElse(selectedStoreId, page.items().get(0).id()));
            if (list.isSelectionEmpty()) {
                list.setSelectedIndex(0);
            }
        }
        pagination.setVisible(page.totalPages() > 1);
        if (hasItems) {
            pagination.setPage(page.request().page(), page.totalPages(), page.totalCount());
        }
        status.setVisible(!hasItems || state.phase() != BookmarkController.Phase.READY);
        if (status.isVisible()) {
            switch (state.phase()) {
                case GUEST -> {
                    selectedStoreId = null;
                    status.show(StatePanel.Kind.EMPTY, "로그인하고 즐겨찾기를 사용하세요",
                            "저장한 음식점을 오프라인에서도 다시 열 수 있습니다.", "로그인", onLogin);
                }
                case LOADING, SAVING -> status.show(StatePanel.Kind.LOADING, "즐겨찾기를 불러오는 중", "", null, null);
                case ERROR -> status.show(StatePanel.Kind.ERROR, state.message(),
                        "로컬 데이터 조회를 다시 시도해 주세요.", "다시 시도", controller::refresh);
                case READY -> status.show(StatePanel.Kind.EMPTY, "아직 저장한 음식점이 없습니다",
                        "음식점 상세에서 즐겨찾기에 추가할 수 있습니다.", null, null);
            }
        }
        revalidate();
        repaint();
    }

    @Override
    public void applyTheme(AppTheme theme) {
        super.applyTheme(theme);
        title.setFont(theme.type().heading().font());
        title.setForeground(theme.palette().text().primary());
        count.setFont(theme.type().caption().font());
        count.setForeground(theme.palette().text().accent());
        status.applyTheme(theme);
        list.applyTheme(theme);
        pagination.applyTheme(theme);
    }
}
