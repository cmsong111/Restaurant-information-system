package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.AdminStoreRepository.Row;
import org.example.rsis.application.security.AccessGuard;
import org.example.rsis.application.store.AdminStoreService.FieldState;
import org.example.rsis.application.store.AdminStoreService.StoreForm;
import org.example.rsis.domain.account.UserSession;
import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.OverrideField;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.FieldBox;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.components.base.TabBar;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.components.widget.StatePanel;
import org.example.rsis.ui.navigation.ScreenLifecycle;
import org.example.rsis.ui.navigation.ScreenRoute;
import org.example.rsis.ui.state.CompositeSubscription;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 관리자 · 내 매장 관리(Figma 25-676 · 70-1358): 왼쪽에 관리 중인 매장 목록(활성/숨긴 매장 탭, 검색, 페이지), 오른쪽에 선택한 매장의
 * 정보 편집. 편집한 값은 관리자 수정값으로 저장돼 재동기화가 덮어쓰지 않고, 칸마다 공공데이터 원본과 "원본 복원"을 보여 준다.
 * 상호·주소·업종은 공공데이터가 소유해 여기서는 읽기만 한다.
 */
public final class AdminStoresScreen implements ScreenLifecycle, ThemeAware {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd").withZone(ZoneId.of("Asia/Seoul"));
    private static final Map<OverrideField, String> LABELS = Map.of(
            OverrideField.PHONE, "전화번호",
            OverrideField.BUSINESS_HOURS, "영업시간",
            OverrideField.REPRESENTATIVE_MENU, "대표 메뉴",
            OverrideField.IMAGE_URL, "대표 이미지 URL",
            OverrideField.DESCRIPTION, "매장 소개");
    private static final List<OverrideField> ORDER = List.of(OverrideField.PHONE, OverrideField.BUSINESS_HOURS,
            OverrideField.REPRESENTATIVE_MENU, OverrideField.IMAGE_URL, OverrideField.DESCRIPTION);

    private final ScrollColumn root = new ScrollColumn();
    private final JScrollPane scroll = new JScrollPane(root, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    private final JLabel title = new JLabel("관리자 · 내 매장 관리");
    private final JLabel subtitle = new JLabel("매장 정보를 관리합니다. 수정한 항목은 관리자 수정값으로 보호되어 재동기화 때도 유지됩니다.");

    private final CardPanel listCard;
    private final JLabel listTitle = new JLabel();
    private final JLabel scopeLabel = new JLabel();
    private final SearchField search;
    private final TabBar tabs;
    private final JPanel rows = column();
    private final StatePanel listState;
    private final Pagination pagination;

    private final CardPanel formCard;
    private final JLabel formTitle = new JLabel("매장 정보 편집");
    private final JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_XS, 0));
    private final JLabel info = new JLabel();
    private final JPanel fieldsPanel = column();
    private final Map<OverrideField, Editor> editors = new EnumMap<>(OverrideField.class);
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final StatePanel formState;
    private final RsisButton hide;
    private final RsisButton restoreStore;
    private final RsisButton merge;
    private final RsisButton openDetail;
    private final RsisButton register;
    private final RsisButton save;
    private final JPanel formBody = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));

    private final AdminStoresController controller;
    private final StateStore<Optional<UserSession>> session;
    private final Consumer<ScreenRoute> navigate;
    private final CompositeSubscription subscriptions = new CompositeSubscription();
    private AdminStoresController.State current = AdminStoresController.State.INITIAL;
    private AppTheme theme;

    public AdminStoresScreen(AppTheme theme, AdminStoresController controller, StateStore<Optional<UserSession>> session,
                             Consumer<ScreenRoute> navigate) {
        this.theme = theme;
        this.controller = controller;
        this.session = session;
        this.navigate = navigate;

        var header = column();
        register = new RsisButton("+ 신규 매장 등록", RsisButton.Tone.PRIMARY, theme);
        register.addActionListener(event -> AdminEditorDialog.register(SwingUtilities.getWindowAncestor(root), this.theme, controller::register));
        var heading = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        heading.setOpaque(false);
        heading.add(title, BorderLayout.CENTER);
        heading.add(register, BorderLayout.EAST);
        add(header, heading, AppMetrics.SPACE_XS);
        add(header, subtitle, 0);

        // 목록 카드
        listCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        search = new SearchField("상호·주소로 매장 찾기", theme);
        search.field().addActionListener(event -> controller.search(search.text()));
        tabs = new TabBar(List.of("활성 매장", "숨긴 매장"), theme);
        tabs.onSelect(index -> controller.showHidden(index == 1));
        listState = new StatePanel(theme);
        pagination = new Pagination(theme);
        pagination.onPageSelected(controller::page);
        var listHeader = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        listHeader.setOpaque(false);
        listHeader.add(listTitle, BorderLayout.CENTER);
        listHeader.add(scopeLabel, BorderLayout.EAST);
        var listTop = column();
        add(listTop, listHeader, AppMetrics.SPACE_MD);
        add(listTop, search, AppMetrics.SPACE_MD);
        add(listTop, tabs, 0);
        listCard.add(listTop, BorderLayout.NORTH);
        var listBody = column();
        add(listBody, listState, AppMetrics.SPACE_SM);
        add(listBody, rows, AppMetrics.SPACE_MD);
        var pager = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        pager.setOpaque(false);
        pager.add(pagination);
        add(listBody, pager, 0);
        listCard.add(listBody, BorderLayout.CENTER);

        // 편집 카드
        formCard = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_MD), theme);
        hide = new RsisButton("매장 숨기기", RsisButton.Tone.DANGER, theme);
        restoreStore = new RsisButton("숨김 해제 · 복구", RsisButton.Tone.PRIMARY, theme);
        merge = new RsisButton("다른 매장과 병합", RsisButton.Tone.SECONDARY, theme);
        openDetail = new RsisButton("상세 화면 보기", RsisButton.Tone.SECONDARY, theme);
        save = new RsisButton("수정 내용 저장", RsisButton.Tone.PRIMARY, theme);
        hide.addActionListener(event -> confirmHide());
        restoreStore.addActionListener(event -> controller.restore());
        merge.addActionListener(event -> openMerge());
        openDetail.addActionListener(event -> current.form().ifPresent(f -> navigate.accept(new ScreenRoute.AdminStoreDetail(f.id()))));
        save.addActionListener(event -> controller.save(edits()));
        formState = new StatePanel(theme);
        var formHeader = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        formHeader.setOpaque(false);
        formHeader.add(formTitle, BorderLayout.CENTER);
        var headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_XS, 0));
        headerActions.setOpaque(false);
        headerActions.add(restoreStore);
        headerActions.add(hide);
        formHeader.add(headerActions, BorderLayout.EAST);
        formCard.add(formHeader, BorderLayout.NORTH);
        badges.setOpaque(false);
        for (OverrideField field : ORDER) {
            var editor = new Editor(field);
            editors.put(field, editor);
            add(fieldsPanel, editor, AppMetrics.SPACE_MD);
        }
        var bodyTop = column();
        add(bodyTop, badges, AppMetrics.SPACE_XS);
        add(bodyTop, info, AppMetrics.SPACE_MD);
        formBody.setOpaque(false);
        formBody.add(bodyTop, BorderLayout.NORTH);
        formBody.add(fieldsPanel, BorderLayout.CENTER);
        var footer = column();
        add(footer, message, AppMetrics.SPACE_SM);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        actions.setOpaque(false);
        actions.add(merge);
        actions.add(openDetail);
        actions.add(save);
        add(footer, actions, 0);
        formBody.add(footer, BorderLayout.SOUTH);
        var formContent = new JPanel(new BorderLayout());
        formContent.setOpaque(false);
        formContent.add(formState, BorderLayout.NORTH);
        formContent.add(formBody, BorderLayout.CENTER);
        formCard.add(formContent, BorderLayout.CENTER);

        var columns = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_LG, 0));
        columns.setOpaque(false);
        columns.add(top(listCard));
        columns.add(top(formCard));

        root.setLayout(new BorderLayout(0, AppMetrics.SPACE_XL));
        root.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL, AppMetrics.SPACE_2XL));
        root.add(header, BorderLayout.NORTH);
        root.add(columns, BorderLayout.CENTER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        applyTheme(theme);
    }

    @Override public JComponent component() { return scroll; }

    @Override public void onEnter(ScreenRoute route) {
        controller.enter();
        subscriptions.add(controller.subscribe(this::render));
    }

    @Override public void onLeave() {
        subscriptions.close();
        controller.leave();
    }

    private boolean system() {
        return AccessGuard.canManageSystem(session.current());
    }

    private void render(AdminStoresController.State state) {
        boolean formChanged = !state.form().equals(current.form());
        boolean itemsChanged = !state.page().items().equals(current.page().items());
        if (!state.query().equals(current.query())) {
            search.field().setText(state.query());
        }
        current = state;
        boolean system = system();
        register.setEnabled(!state.saving());
        tabs.setVisible(system);
        tabs.setEnabled(!state.saving());
        if (tabs.selectedIndex() != (state.hidden() ? 1 : 0)) {
            tabs.setSelectedIndex(state.hidden() ? 1 : 0);
        }
        listTitle.setText((state.hidden() ? "숨긴 매장 (%,d곳)" : "관리 중인 매장 (%,d곳)").formatted(state.page().totalCount()));
        scopeLabel.setText(system ? "SYSTEM_ADMIN · 전체 매장" : "매장 관리자 · 맡은 매장");
        if (itemsChanged) {
            rebuildRows();
        } else {
            for (Component item : rows.getComponents()) {
                if (item instanceof StoreRow row) {
                    row.updateSelection(state.selected());
                }
            }
        }
        boolean empty = state.page().items().isEmpty();
        listState.setVisible(state.listFailed() || empty);
        if (state.listFailed()) {
            listState.show(StatePanel.Kind.ERROR, "매장 목록을 불러오지 못했습니다", "", "다시 시도", controller::refresh);
        } else if (state.listLoading()) {
            listState.show(StatePanel.Kind.LOADING, "매장 목록을 불러오는 중", "", null, null);
        } else if (empty) {
            listState.show(StatePanel.Kind.EMPTY, state.hidden() ? "숨긴 매장이 없습니다" : "관리할 매장이 없습니다",
                    system ? "검색어를 바꿔 보세요." : "시스템 관리자가 매장 관리자로 지정하면 여기에 표시됩니다.", null, null);
        }
        pagination.setVisible(state.page().totalPages() > 1);
        if (pagination.isVisible()) {
            pagination.setPage(state.page().request().page(), state.page().totalPages(), state.page().totalCount());
        }
        renderForm(state, formChanged);
        root.revalidate();
        root.repaint();
    }

    private void rebuildRows() {
        rows.removeAll();
        for (Row row : current.page().items()) {
            add(rows, new StoreRow(row), AppMetrics.SPACE_SM);
        }
    }

    private void renderForm(AdminStoresController.State state, boolean formChanged) {
        var form = state.form();
        boolean system = system();
        formBody.setVisible(form.isPresent());
        formState.setVisible(form.isEmpty());
        if (form.isEmpty()) {
            formTitle.setText("매장 정보 편집");
            if (state.formLoading()) {
                formState.show(StatePanel.Kind.LOADING, "매장 정보를 불러오는 중", "", null, null);
            } else if (state.error() && !state.message().isEmpty()) {
                formState.show(StatePanel.Kind.ERROR, state.message(), "", null, null);
            } else {
                formState.show(StatePanel.Kind.EMPTY, "매장을 선택하세요", state.message().isEmpty()
                        ? "왼쪽 목록에서 매장을 고르면 정보를 편집할 수 있습니다." : state.message(), null, null);
            }
            hide.setVisible(false);
            restoreStore.setVisible(false);
            return;
        }
        StoreForm f = form.get();
        boolean hidden = f.hiddenAt().isPresent();
        boolean manual = "MANUAL".equals(f.originType());
        formTitle.setText("매장 정보 편집 · " + f.name());
        badges.removeAll();
        for (Certification c : f.certifications()) {
            badges.add(Badge.forCertification(c, theme));
        }
        if (hidden) {
            badges.add(new Badge("숨김 · " + DATE.format(f.hiddenAt().get()), Badge.Tone.WARNING, theme));
        }
        info.setText(String.join(" · ", List.of(f.district(), nullToEmpty(f.address()), f.category(),
                "MANUAL".equals(f.originType()) ? "직접 등록" : "공공데이터")).replace(" ·  · ", " · "));
        if (formChanged) {
            for (OverrideField field : ORDER) {
                f.field(field).ifPresent(value -> editors.get(field).load(value, manual));
            }
        } else {
            for (OverrideField field : ORDER) {
                f.field(field).ifPresent(value -> editors.get(field).refreshMeta(value, manual));
            }
        }
        boolean busy = state.saving() || state.formLoading();
        editors.values().forEach(e -> e.setEnabled(!busy && !hidden));
        save.setEnabled(!busy && !hidden);
        merge.setVisible(system && !hidden && !manual);
        merge.setEnabled(!busy);
        openDetail.setVisible(!hidden);
        openDetail.setEnabled(!busy && !state.formLoading());
        hide.setVisible(system && !hidden);
        hide.setEnabled(!busy);
        restoreStore.setVisible(system && hidden);
        restoreStore.setEnabled(!busy);
        message.setText(busy ? "처리하는 중…" : state.message());
        message.setVisible(busy || !state.message().isEmpty());
        message.setForeground(state.error() ? theme.palette().status().errorText() : theme.palette().text().accent());
    }

    private Map<OverrideField, String> edits() {
        Map<OverrideField, String> edits = new EnumMap<>(OverrideField.class);
        editors.forEach((field, editor) -> edits.put(field, editor.input.getText()));
        return edits;
    }

    private void confirmHide() {
        current.form().ifPresent(f -> {
            int choice = JOptionPane.showConfirmDialog(root,
                    "‘" + f.name() + "’ 매장을 숨길까요?\n탐색·추천에 나오지 않고 재동기화로 되살아나지 않습니다. 리뷰·메뉴는 보존되며 '숨긴 매장' 탭에서 복구할 수 있습니다.",
                    "매장 숨기기", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (choice == JOptionPane.OK_OPTION) {
                controller.hide();
            }
        });
    }

    private void openMerge() {
        var owner = SwingUtilities.getWindowAncestor(root);
        current.form().ifPresent(f -> {
            if (owner != null) {
                new MergeStoreDialog(owner, theme, f, controller).setVisible(true);
            }
        });
    }

    @Override public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        var type = theme.type();
        root.setBackground(p.surface().canvas());
        scroll.getViewport().setBackground(p.surface().canvas());
        title.setFont(type.title().font());
        title.setForeground(p.text().primary());
        subtitle.setFont(type.caption().font());
        subtitle.setForeground(p.text().secondary());
        for (JLabel heading : new JLabel[]{listTitle, formTitle}) {
            heading.setFont(type.heading().font());
            heading.setForeground(p.text().primary());
        }
        for (JLabel caption : new JLabel[]{scopeLabel, info}) {
            caption.setFont(type.caption().font());
            caption.setForeground(p.text().secondary());
        }
        scopeLabel.setForeground(p.text().accent());
        message.setFont(type.caption().font());
        message.setLineHeight(type.caption().lineHeight());
        listCard.applyTheme(theme);
        formCard.applyTheme(theme);
        search.applyTheme(theme);
        tabs.applyTheme(theme);
        listState.applyTheme(theme);
        formState.applyTheme(theme);
        pagination.applyTheme(theme);
        editors.values().forEach(e -> e.applyTheme(theme));
        for (RsisButton button : new RsisButton[]{hide, restoreStore, merge, openDetail, save, register}) {
            button.applyTheme(theme);
        }
        rebuildRows();
        current = new AdminStoresController.State(current.query(), current.hidden(), current.page(), current.listLoading(),
                current.listFailed(), current.selected(), Optional.empty(), current.formLoading(), current.saving(),
                current.message(), current.error());
    }

    /** 목록 한 줄(Figma {@code Widget/AdminStoreRow}). 누르면 오른쪽 편집 카드에 연다. */
    private final class StoreRow extends JPanel {
        private final long id;
        private boolean selected;

        StoreRow(Row row) {
            super(new BorderLayout(AppMetrics.SPACE_MD, AppMetrics.SPACE_XS));
            id = row.id();
            updateSelection(current.selected());
            setOpaque(false);
            setFocusable(true);
            setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            var p = theme.palette();
            var head = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_XS, 0));
            head.setOpaque(false);
            var name = new JLabel();
            name.putClientProperty("html.disable", Boolean.TRUE);
            name.setText(row.name());
            name.setFont(theme.type().label().font());
            name.setForeground(p.text().primary());
            head.add(name);
            if (row.overrides() > 0) {
                head.add(new Badge("수정 보호 " + row.overrides(), Badge.Tone.INFO, theme));
            }
            row.hiddenAt().ifPresent(at -> head.add(new Badge("HIDDEN", Badge.Tone.WARNING, theme)));
            if ("MANUAL".equals(row.originType())) {
                head.add(new Badge("직접 등록", Badge.Tone.ACCENT, theme));
            }
            var sources = row.sources().stream().map(PublicDataSource::displayName).collect(Collectors.joining(" · "));
            var sub = new JLabel(String.join(" · ", List.of(row.district(), nullToEmpty(row.address()), row.category()))
                    + " · 메뉴 " + row.menus() + "개 · 리뷰 " + row.reviews() + "건"
                    + row.hiddenAt().map(at -> " · 숨김 " + DATE.format(at)).orElse(""));
            sub.putClientProperty("html.disable", Boolean.TRUE);
            sub.setFont(theme.type().caption().font());
            sub.setForeground(p.text().secondary());
            var src = new JLabel(sources.isEmpty() ? "연결된 공공데이터 출처 없음" : "출처: " + sources);
            src.setFont(theme.type().caption().font());
            src.setForeground(p.text().accent());
            var text = column();
            AdminStoresScreen.add(text, head, AppMetrics.SPACE_XS);
            AdminStoresScreen.add(text, sub, AppMetrics.SPACE_XS);
            AdminStoresScreen.add(text, src, 0);
            add(text, BorderLayout.CENTER);
            getAccessibleContext().setAccessibleName(row.name() + " 편집");
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "select");
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "select");
            getActionMap().put("select", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent event) {
                    controller.select(id);
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    requestFocusInWindow();
                    controller.select(id);
                }
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) { repaint(); }
                @Override public void focusLost(FocusEvent event) { repaint(); }
            });
        }

        void updateSelection(Optional<Long> selectedId) {
            selected = selectedId.filter(value -> value == id).isPresent();
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            var g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                boolean focused = Painting.hasKeyboardFocus(this);
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                        selected ? p.surface().selected() : p.surface().panel(),
                        focused ? p.border().focus() : selected ? p.border().selected() : p.border().subtle(),
                        focused ? 2f : selected ? 1.5f : 1f, focused ? theme.focusRing() : null);
            } finally {
                g2.dispose();
            }
        }
    }

    /** 관리자 수정 칸 하나(Figma {@code Widget/StoreOverrideField}): 값, 수정 상태, 공공데이터 원본, 원본 복원. */
    private final class Editor extends JPanel implements ThemeAware {
        private final OverrideField field;
        private final JLabel label = new JLabel();
        private final Badge state;
        private final JLabel restore = new JLabel("원본 복원");
        private final JTextComponent input;
        private final FieldBox box;
        private final JLabel source = new JLabel(" ");

        Editor(OverrideField field) {
            super(new BorderLayout(0, AppMetrics.SPACE_XS));
            this.field = field;
            setOpaque(false);
            label.setText(LABELS.get(field));
            state = new Badge("공공 출처", Badge.Tone.SUCCESS, theme);
            // 영업시간·대표 메뉴는 출처 값에 줄바꿈이 있어 여러 줄 입력으로 둔다.
            boolean multiline = field == OverrideField.DESCRIPTION || field == OverrideField.BUSINESS_HOURS
                    || field == OverrideField.REPRESENTATIVE_MENU;
            input = multiline ? new JTextArea(3, 20) : new JTextField();
            input.getAccessibleContext().setAccessibleName(LABELS.get(field));
            label.setLabelFor(input);
            int height = AppMetrics.INPUT_MULTILINE;
            box = multiline ? new FieldBox(input, height) : new FieldBox(input);
            restore.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            restore.getAccessibleContext().setAccessibleName(LABELS.get(field) + " 원본 복원");
            restore.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (restore.isEnabled()) {
                        controller.restoreField(field);
                    }
                }
            });
            var head = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
            head.setOpaque(false);
            var left = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_SM, 0));
            left.setOpaque(false);
            left.add(label);
            left.add(state);
            head.add(left, BorderLayout.WEST);
            head.add(restore, BorderLayout.EAST);
            add(head, BorderLayout.NORTH);
            add(box, BorderLayout.CENTER);
            add(source, BorderLayout.SOUTH);
        }

        void load(FieldState value, boolean manual) {
            input.setText(nullToEmpty(value.value()));
            input.setCaretPosition(0);
            refreshMeta(value, manual);
        }

        void refreshMeta(FieldState value, boolean manual) {
            state.setText(manual ? "직접 등록" : value.overridden() ? "관리자 수정값 우선 적용" : "공공 출처");
            state.setTone(value.overridden() ? Badge.Tone.INFO : Badge.Tone.SUCCESS);
            restore.setVisible(!manual && value.overridden());
            source.setVisible(!manual);
            source.setText(value.source().map(s -> "공공데이터 원본(" + value.sourceLabel().orElse("") + "): " + shorten(s)
                    + (value.overridden() ? " · 다음 동기화 때 덮어쓰지 않음" : "")).orElse("연결된 출처에 이 항목이 없습니다."));
            source.setToolTipText(value.source().orElse(null));
        }

        @Override public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            input.setEnabled(enabled);
            input.setEditable(enabled);
            restore.setEnabled(enabled);
            box.repaint();
        }

        @Override public void applyTheme(AppTheme theme) {
            var p = theme.palette();
            label.setFont(theme.type().label().font());
            label.setForeground(p.text().primary());
            restore.setFont(theme.type().caption().font());
            restore.setForeground(p.text().accent());
            source.setFont(theme.type().caption().font());
            source.setForeground(p.text().secondary());
            state.applyTheme(theme);
            box.applyTheme(theme);
        }
    }

    private static String shorten(String value) {
        String flat = value.replaceAll("\\s+", " ");
        return flat.length() <= 60 ? flat : flat.substring(0, 59) + "…";
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static JPanel top(JComponent child) {
        var wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(child, BorderLayout.NORTH);
        return wrap;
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

    private static final class ScrollColumn extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return AppMetrics.SPACE_LG; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return Math.max(AppMetrics.SPACE_LG, r.height - AppMetrics.SPACE_LG);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }
}
