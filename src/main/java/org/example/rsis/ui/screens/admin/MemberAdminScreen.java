package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.MemberAdminRepository.Filter;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Member;
import org.example.rsis.application.port.persistence.MemberAdminRepository.Store;
import org.example.rsis.domain.account.UserSession.Role;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.components.base.TabBar;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MemberAdminScreen implements ScreenLifecycle, ThemeAware {
    private static final int SEARCH_DELAY_MS = 250;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneId.of("Asia/Seoul"));
    private static final Map<Role, String> ROLE_DESCRIPTIONS = Map.of(
            Role.USER, "탐색·추천·즐겨찾기와 본인 리뷰를 이용합니다.",
            Role.STORE_ADMIN, "배정된 매장의 정보·메뉴·리뷰를 관리합니다.",
            Role.SYSTEM_ADMIN, "전체 매장·공공데이터·API 키·회원 권한을 관리합니다.");

    private final MemberAdminController controller;
    private final JPanel root = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
    private final JPanel counters = new JPanel(new GridLayout(1, 3, AppMetrics.SPACE_MD, 0));
    private final JLabel title = new JLabel("회원 · 권한 · 매장 소유권 관리");
    private final JLabel subtitle = new JLabel("회원 역할을 변경하고 매장 담당자를 지정합니다.");
    private final CardPanel directoryCard;
    private final CardPanel editorCard;
    private final Column editorBody = new Column();
    private final JPanel editorFooter = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
    private final StatePanel listStatus;
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final SearchField memberSearch;
    private final SearchField storeSearch;
    private final Timer searchDelay;
    private final TabBar filters;
    private final Pagination pages;
    private final DefaultListModel<Member> model = new DefaultListModel<>();
    private final JList<Member> list = new JList<>(model);
    private final RsisButton saveTop;
    private final RsisButton saveBottom;
    private final RsisButton revert;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private MemberAdminController.State current = MemberAdminController.State.INITIAL;
    private MemberStorePicker picker;
    private Long selectedId;
    private boolean updatingList;
    private boolean forceRender;
    private AppTheme theme;

    public MemberAdminScreen(AppTheme theme, MemberAdminController controller) {
        this.theme = theme;
        this.controller = controller;
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_2XL,
                AppMetrics.SPACE_XL, AppMetrics.SPACE_2XL));
        saveTop = button("변경 저장", RsisButton.Tone.PRIMARY, this::save);
        var heading = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        heading.setOpaque(false);
        var headings = new Column();
        headings.append(title);
        headings.append(subtitle);
        heading.add(headings, BorderLayout.CENTER);
        heading.add(actions(saveTop), BorderLayout.EAST);
        counters.setOpaque(false);
        var header = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        header.setOpaque(false);
        header.add(heading, BorderLayout.NORTH);
        header.add(counters, BorderLayout.CENTER);
        root.add(header, BorderLayout.NORTH);

        memberSearch = new SearchField("이름 또는 이메일 검색", theme);
        storeSearch = new SearchField("배정할 매장 이름 또는 주소", theme);
        storeSearch.field().addActionListener(event -> openPicker());
        filters = new TabBar(List.of("전체", "매장 관리자", "일반 회원", "탈퇴"), theme);
        searchDelay = new Timer(SEARCH_DELAY_MS, event -> search());
        searchDelay.setRepeats(false);
        memberSearch.field().addActionListener(event -> search());
        memberSearch.field().getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { searchDelay.restart(); }
            @Override public void removeUpdate(DocumentEvent event) { searchDelay.restart(); }
            @Override public void changedUpdate(DocumentEvent event) { searchDelay.restart(); }
        });
        filters.onSelect(index -> search());
        var listHeader = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
        listHeader.setOpaque(false);
        listHeader.add(memberSearch, BorderLayout.NORTH);
        listHeader.add(filters, BorderLayout.CENTER);
        listStatus = new StatePanel(theme);
        listStatus.setPreferredWidth(AppMetrics.SPACE_3XL * 5);
        listHeader.add(listStatus, BorderLayout.SOUTH);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFixedCellHeight(AppMetrics.STORE_ROW);
        list.setCellRenderer((ignored, member, index, selected, focused) -> memberRow(member, selected, focused));
        list.getAccessibleContext().setAccessibleName("회원 목록");
        list.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting() && !updatingList && list.getSelectedValue() != null) {
                select(list.getSelectedValue().id());
            }
        });
        pages = new Pagination(theme);
        pages.onPageSelected(controller::page);
        directoryCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_SM), theme);
        directoryCard.add(listHeader, BorderLayout.NORTH);
        directoryCard.add(scroll(list), BorderLayout.CENTER);
        directoryCard.add(pages, BorderLayout.SOUTH);

        saveBottom = button("권한 · 소유권 저장", RsisButton.Tone.PRIMARY, this::save);
        revert = button("되돌리기", RsisButton.Tone.SECONDARY, controller::revert);
        editorFooter.setOpaque(false);
        editorFooter.add(message, BorderLayout.CENTER);
        editorFooter.add(actions(revert, saveBottom), BorderLayout.SOUTH);
        editorCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_SM), theme);
        editorCard.add(scroll(editorBody), BorderLayout.CENTER);
        editorCard.add(editorFooter, BorderLayout.SOUTH);
        var columns = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_LG, 0));
        columns.setOpaque(false);
        columns.add(directoryCard);
        columns.add(editorCard);
        root.add(columns, BorderLayout.CENTER);
        applyTheme(theme);
    }

    private void search() {
        searchDelay.stop();
        controller.search(memberSearch.text(), Filter.values()[filters.selectedIndex()]);
    }

    private void select(long id) {
        if (selectedId != null && selectedId == id) return;
        if (current.saving() || (current.editor() != null && current.editor().changed()
                && JOptionPane.showConfirmDialog(root, "저장하지 않은 변경 사항을 버릴까요?", "다른 회원 선택",
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION)) {
            syncSelection();
            return;
        }
        selectedId = id;
        storeSearch.field().setText("");
        controller.select(id);
    }

    private void save() {
        var editor = current.editor();
        if (editor != null && editor.role() == Role.USER && !editor.original().assignments().isEmpty()
                && JOptionPane.showConfirmDialog(root, "일반 회원으로 변경하고 담당 매장 배정을 모두 해제할까요?", "역할 변경",
                        JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        controller.save();
    }

    @Override public JComponent component() { return root; }

    @Override public void onEnter(ScreenRoute route) {
        memberSearch.field().setText("");
        searchDelay.stop();
        filters.setSelectedIndex(0);
        selectedId = null;
        subscriptions.add(controller.subscribe(this::render));
        controller.enter();
    }

    @Override public void onLeave() {
        if (picker != null) picker.dispose();
        searchDelay.stop();
        subscriptions.close();
        controller.leave();
        render(MemberAdminController.State.INITIAL);
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        root.setBackground(theme.palette().surface().canvas());
        title.setFont(theme.type().title().font());
        title.setForeground(theme.palette().text().primary());
        subtitle.setFont(theme.type().caption().font());
        subtitle.setForeground(theme.palette().text().secondary());
        message.setFont(theme.type().caption().font());
        message.setLineHeight(theme.type().caption().lineHeight());
        for (var part : new ThemeAware[]{directoryCard, editorCard, memberSearch, storeSearch, listStatus,
                filters, pages, saveTop, saveBottom, revert}) {
            part.applyTheme(theme);
        }
        list.setBackground(theme.palette().surface().panel());
        forceRender = true;
        render(current);
    }

    private void render(MemberAdminController.State state) {
        var before = current;
        current = state;
        if (forceRender || !Objects.equals(before.directory(), state.directory())) renderDirectory();
        if (forceRender || !Objects.equals(before.editor(), state.editor()) || before.loading() != state.loading()
                || before.saving() != state.saving() || !before.message().equals(state.message())) {
            renderEditor();
        }
        forceRender = false;
        boolean hasMembers = state.directory() != null && !state.directory().members().isEmpty();
        listStatus.setVisible(state.listing() || state.listFailed() || !hasMembers);
        if (state.listing()) {
            listStatus.show(StatePanel.Kind.LOADING, "회원 목록을 불러오는 중", "", null, null);
        } else if (state.listFailed()) {
            listStatus.show(StatePanel.Kind.ERROR, "회원 목록을 불러오지 못했습니다.", "", "다시 시도", controller::refresh);
        } else if (!hasMembers) {
            listStatus.show(StatePanel.Kind.EMPTY, "검색된 회원이 없습니다.", "", null, null);
        }
        boolean dirty = state.editor() != null && state.editor().editable() && state.editor().changed();
        saveTop.setEnabled(dirty && !state.saving());
        saveBottom.setEnabled(saveTop.isEnabled());
        revert.setEnabled(saveTop.isEnabled());
        message.setText(state.saving() ? "변경 사항을 저장하는 중…" : state.message());
        message.setForeground(state.error() ? theme.palette().status().errorText() : theme.palette().text().secondary());
        message.setVisible(state.saving() || !state.message().isEmpty());
        root.revalidate();
        root.repaint();
    }

    private void renderDirectory() {
        var directory = current.directory();
        counters.removeAll();
        counters.setVisible(directory != null);
        updatingList = true;
        try {
            model.clear();
            if (directory == null) {
                pages.setVisible(false);
                return;
            }
            var count = directory.counts();
            counters.add(metric("전체 가입 회원", count.total(), "활성 %,d명 · 탈퇴 %,d명".formatted(count.active(), count.withdrawn())));
            counters.add(metric("매장 관리자", count.storeAdmins(), "담당 매장 배정 %,d건".formatted(count.assignments())));
            counters.add(metric("시스템 관리자", count.systemAdmins(), "회원·권한·배정 관리"));
            filters.setLabel(0, "전체 " + count.total());
            filters.setLabel(1, "매장 " + count.storeAdmins());
            filters.setLabel(2, "일반 " + count.users());
            filters.setLabel(3, "탈퇴 " + count.withdrawn());
            var page = directory.members();
            model.addAll(page.items());
            pages.setPage(page.request().page(), page.totalPages(), page.totalCount());
            pages.setVisible(page.totalPages() > 1);
        } finally {
            updatingList = false;
        }
        syncSelection();
    }

    private void syncSelection() {
        updatingList = true;
        try {
            for (int i = 0; i < model.size(); i++) {
                if (selectedId != null && model.get(i).id() == selectedId) {
                    list.setSelectedIndex(i);
                    return;
                }
            }
            list.clearSelection();
        } finally {
            updatingList = false;
        }
    }

    private JComponent metric(String title, long count, String note) {
        var card = new CardPanel(new BorderLayout(), theme);
        var column = new Column();
        column.append(label(title, false));
        column.append(label("%,d명".formatted(count), true));
        column.append(label(note, false));
        card.add(column, BorderLayout.CENTER);
        return card;
    }

    private JComponent memberRow(Member member, boolean selected, boolean focused) {
        var outer = new JPanel(new BorderLayout());
        outer.setOpaque(false);
        outer.setBorder(BorderFactory.createEmptyBorder(0, 0, AppMetrics.SPACE_XS, 0));
        var row = surface(selected, focused);
        outer.add(row);
        var texts = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XS));
        texts.setOpaque(false);
        texts.add(label(member.name(), true), BorderLayout.CENTER);
        texts.add(label(member.active() ? member.login() + " · 담당 매장 " + member.assignments() + "곳"
                : ("WITHDRAWN".equals(member.status()) ? "탈퇴한 계정" : "정지된 계정"), false), BorderLayout.SOUTH);
        row.add(texts, BorderLayout.CENTER);
        var role = roleTag(member);
        var arrow = new JLabel(AppIcons.icon(AppIcons.Glyph.CHEVRON_RIGHT, AppMetrics.SPACE_LG, theme.palette().text().muted()));
        var tail = actions(role, arrow);
        row.add(tail, BorderLayout.EAST);
        row.add(memberInitial(member, selected), BorderLayout.WEST);
        outer.getAccessibleContext().setAccessibleName(member.name() + " · " + role.getText());
        // 렌더러는 실제 창에 붙지 않아도 행의 자식들을 배치해야 한다.
        outer.setSize(list.getWidth(), list.getFixedCellHeight());
        outer.doLayout();
        row.doLayout();
        texts.doLayout();
        tail.doLayout();
        return outer;
    }

    private JLabel memberInitial(Member member, boolean selected) {
        String name = member.name();
        String initial = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1));
        var avatar = new JLabel(initial, JLabel.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                var graphics = Painting.smooth(g);
                try {
                    int size = AppMetrics.CONTROL_SMALL;
                    Painting.control(graphics, (getWidth() - size) / 2f, (getHeight() - size) / 2f,
                            size, size, AppMetrics.RADIUS_PILL, getBackground(), null, 0, null);
                } finally {
                    graphics.dispose();
                }
                super.paintComponent(g);
            }
        };
        avatar.setPreferredSize(new Dimension(AppMetrics.CONTROL_SMALL, AppMetrics.CONTROL_SMALL));
        avatar.setBackground(selected ? theme.palette().action().primary() : theme.palette().surface().panel());
        avatar.setForeground(selected ? theme.palette().text().inverse() : theme.palette().text().secondary());
        avatar.setFont(theme.type().label().font());
        return avatar;
    }

    private void renderEditor() {
        var focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        boolean restoreRadioFocus = focusOwner instanceof JRadioButton && SwingUtilities.isDescendingFrom(focusOwner, editorBody);
        editorBody.removeAll();
        editorFooter.setVisible(current.editor() != null || !current.message().isEmpty());
        var editor = current.editor();
        if (editor == null) {
            var status = new StatePanel(theme);
            status.setPreferredWidth(AppMetrics.SPACE_3XL * 5);
            if (current.loading()) {
                status.show(StatePanel.Kind.LOADING, "회원 정보를 불러오는 중", "", null, null);
            } else if (current.error()) {
                status.show(StatePanel.Kind.ERROR, "회원 정보를 불러오지 못했습니다.", "", "다시 시도", controller::reloadSelected);
            } else {
                status.show(StatePanel.Kind.EMPTY, "회원을 선택하세요", "", null, null);
            }
            editorBody.append(status);
            return;
        }
        Member member = editor.original().member();
        selectedId = member.id();
        syncSelection();
        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        header.setOpaque(false);
        var memberName = new WrappedLabel().followWidth();
        memberName.putClientProperty("html.disable", Boolean.TRUE);
        memberName.setText(member.name() + " · 권한 및 소유권");
        memberName.setToolTipText("회원 이름 · " + member.name());
        memberName.setFont(theme.type().subheading().font());
        memberName.setLineHeight(theme.type().subheading().lineHeight());
        memberName.setForeground(theme.palette().text().primary());
        header.add(memberName, BorderLayout.CENTER);
        header.add(actions(roleTag(member)), BorderLayout.EAST);
        editorBody.append(header);
        String login = member.login().isEmpty() ? "" : member.login() + " · ";
        editorBody.append(label(login + "회원 #" + member.id() + " · 가입 " + DATE.format(member.joined()), false));
        if (!editor.editable()) {
            editorBody.append(label("활성 회원에게만 역할과 매장을 지정할 수 있습니다.", false));
        }
        boolean enabled = editor.editable() && !current.saving();
        editorBody.append(label("계정 역할", true));
        var roles = new ButtonGroup();
        for (Role value : Role.values()) {
            var choice = new JRadioButton(value.name() + " · " + value.label(), value == editor.role());
            choice.setOpaque(false);
            choice.setFont(theme.type().label().font());
            choice.setForeground(theme.palette().text().primary());
            choice.setEnabled(enabled);
            if (restoreRadioFocus && choice.isSelected() && enabled) {
                SwingUtilities.invokeLater(choice::requestFocusInWindow);
            }
            choice.addActionListener(event -> controller.changeRole(value));
            roles.add(choice);
            var card = surface(value == editor.role(), false);
            card.add(choice, BorderLayout.NORTH);
            var description = new WrappedLabel().followWidth();
            description.setText(ROLE_DESCRIPTIONS.get(value));
            description.setFont(theme.type().caption().font());
            description.setLineHeight(theme.type().caption().lineHeight());
            description.setForeground(theme.palette().text().secondary());
            card.add(description, BorderLayout.CENTER);
            editorBody.append(card);
        }
        boolean canAssign = enabled && editor.role() != Role.USER;
        var add = button("+ 매장 배정", RsisButton.Tone.SECONDARY, this::openPicker);
        add.setEnabled(canAssign);
        var assignedHeader = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        assignedHeader.setOpaque(false);
        assignedHeader.add(label("담당 매장 (%d곳)".formatted(editor.stores().size()), true), BorderLayout.CENTER);
        assignedHeader.add(actions(add), BorderLayout.EAST);
        editorBody.append(assignedHeader);
        if (editor.role() == Role.USER && !editor.stores().isEmpty()) {
            editorBody.append(label("일반 회원으로 저장하면 담당 매장 배정이 모두 해제됩니다.", false));
        }
        if (editor.stores().isEmpty()) editorBody.append(label("배정된 매장이 없습니다.", false));
        editor.stores().forEach(store -> editorBody.append(storeRow(store, enabled)));
        if (canAssign) {
            var find = new JPanel(new BorderLayout(AppMetrics.SPACE_XS, 0));
            find.setOpaque(false);
            find.add(storeSearch, BorderLayout.CENTER);
            find.add(button("배정 추가", RsisButton.Tone.PRIMARY, this::openPicker), BorderLayout.EAST);
            editorBody.append(find);
        }
        if (current.error() && enabled) {
            editorBody.append(actions(button("최신 정보 다시 불러오기", RsisButton.Tone.SECONDARY, controller::reloadSelected)));
        }
    }

    private JComponent storeRow(Store store, boolean enabled) {
        var row = surface(false, false);
        var text = new JPanel(new BorderLayout());
        text.setOpaque(false);
        text.add(label(store.name(), true), BorderLayout.NORTH);
        text.add(label("매장 #" + store.id() + " · " + store.category() + " · " + store.assignmentRole()
                + (store.available() ? "" : " · 숨김 또는 미존재"), false), BorderLayout.SOUTH);
        var remove = button("소유권 해제", RsisButton.Tone.DANGER_SOFT, () -> controller.remove(store.id()));
        remove.setEnabled(enabled);
        remove.getAccessibleContext().setAccessibleName(store.name() + " 소유권 해제");
        row.add(text, BorderLayout.CENTER);
        row.add(actions(remove), BorderLayout.EAST);
        return row;
    }

    private void openPicker() {
        var editor = current.editor();
        if (editor == null || !editor.editable() || editor.role() == Role.USER || current.saving()) return;
        picker = new MemberStorePicker(SwingUtilities.getWindowAncestor(root), theme, controller, storeSearch.text(),
                editor.storeIds(), controller::add);
        picker.setVisible(true);
        picker = null;
    }

    private Tag roleTag(Member member) {
        if (!member.active()) return new Tag(member.status(), Tag.Tone.ERROR, theme);
        return new Tag(member.role().name(), switch (member.role()) {
            case USER -> Tag.Tone.NEUTRAL;
            case STORE_ADMIN -> Tag.Tone.INFO;
            case SYSTEM_ADMIN -> Tag.Tone.SUCCESS;
        }, theme);
    }

    private JLabel label(String text, boolean heading) {
        var label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(text);
        label.setFont(heading ? theme.type().subheading().font() : theme.type().caption().font());
        label.setForeground(heading ? theme.palette().text().primary() : theme.palette().text().secondary());
        return label;
    }

    private RsisButton button(String text, RsisButton.Tone tone, Runnable action) {
        var button = new RsisButton(text, tone, theme, true);
        button.addActionListener(event -> action.run());
        return button;
    }

    private JPanel surface(boolean selected, boolean focused) {
        var panel = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0)) {
            @Override protected void paintComponent(Graphics g) {
                var graphics = Painting.smooth(g);
                try {
                    var palette = theme.palette();
                    Painting.control(graphics, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                            selected ? palette.surface().selected() : palette.surface().subtle(),
                            focused ? palette.border().focus() : selected ? palette.border().selected() : palette.border().subtle(),
                            selected || focused ? 2f : 1f, null);
                } finally {
                    graphics.dispose();
                }
            }
        };
        panel.setOpaque(false);
        panel.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_SM, AppMetrics.SPACE_MD,
                AppMetrics.SPACE_SM, AppMetrics.SPACE_MD));
        return panel;
    }

    private static JPanel actions(JComponent... controls) {
        var panel = new JPanel(new FlowLayout(FlowLayout.TRAILING, AppMetrics.SPACE_XS, 0));
        panel.setOpaque(false);
        for (var control : controls) panel.add(control);
        return panel;
    }

    private static JScrollPane scroll(JComponent component) {
        var pane = new JScrollPane(component, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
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

        void append(JComponent item) {
            if (getComponentCount() > 0) add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
            var row = new JPanel(new BorderLayout()) {
                @Override public Dimension getMaximumSize() {
                    return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
                }
            };
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(item);
            add(row);
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return AppMetrics.SPACE_LG;
        }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) { return visible.height; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
