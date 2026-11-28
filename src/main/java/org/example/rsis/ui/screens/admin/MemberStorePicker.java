package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.MemberAdminRepository.Store;
import org.example.rsis.ui.components.base.Pagination;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.state.RequestGate;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.Set;
import java.util.function.Consumer;

final class MemberStorePicker extends JDialog {
    private final RequestGate gate = RequestGate.forDatabase();
    private final DefaultListModel<Store> model = new DefaultListModel<>();
    private final JList<Store> results = new JList<>(model);
    private final SearchField search;
    private final Pagination pages;
    private final JLabel status = new JLabel();
    private final RsisButton choose;
    private final MemberAdminController controller;
    private final Set<Long> assigned;
    private String query;

    MemberStorePicker(Window owner, AppTheme theme, MemberAdminController controller, String initialQuery,
                      Set<Long> assigned, Consumer<Store> onChoose) {
        super(owner, "담당 매장 배정", ModalityType.APPLICATION_MODAL);
        this.controller = controller;
        this.assigned = assigned;
        query = initialQuery;
        search = new SearchField("매장 이름 또는 주소 검색", theme);
        search.field().setText(query);
        search.field().addActionListener(event -> search());
        var find = new RsisButton("검색", RsisButton.Tone.SECONDARY, theme);
        find.addActionListener(event -> search());
        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        header.setOpaque(false);
        header.add(search, BorderLayout.CENTER);
        header.add(find, BorderLayout.EAST);

        results.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        results.setVisibleRowCount(8);
        results.setFixedCellHeight(AppMetrics.CONTROL);
        results.getAccessibleContext().setAccessibleName("배정 후보 매장");
        results.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                    boolean selected, boolean focused) {
                var label = (JLabel) super.getListCellRendererComponent(list, "", index, selected, focused);
                var store = (Store) value;
                label.putClientProperty("html.disable", Boolean.TRUE);
                label.setText(store.name() + " · " + store.address() + (assigned.contains(store.id()) ? " · 배정됨" : ""));
                label.setFont(theme.type().body().font());
                return label;
            }
        });
        pages = new Pagination(theme);
        pages.onPageSelected(this::load);
        status.setFont(theme.type().caption().font());
        status.setForeground(theme.palette().text().secondary());
        choose = new RsisButton("배정 추가", RsisButton.Tone.PRIMARY, theme);
        choose.setEnabled(false);
        choose.addActionListener(event -> {
            Store store = results.getSelectedValue();
            if (store != null && !assigned.contains(store.id())) {
                onChoose.accept(store);
                dispose();
            }
        });
        results.addListSelectionListener(event -> {
            var store = results.getSelectedValue();
            choose.setEnabled(store != null && !assigned.contains(store.id()));
        });
        results.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "choose");
        results.getActionMap().put("choose", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent event) {
                if (choose.isEnabled()) choose.doClick();
            }
        });
        var cancel = new RsisButton("취소", RsisButton.Tone.SECONDARY, theme);
        cancel.addActionListener(event -> dispose());
        var actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, AppMetrics.SPACE_SM, 0));
        actions.setOpaque(false);
        actions.add(cancel);
        actions.add(choose);
        var footer = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, AppMetrics.SPACE_XS));
        footer.setOpaque(false);
        footer.add(pages, BorderLayout.NORTH);
        footer.add(status, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.SOUTH);

        var content = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));
        content.setBackground(theme.palette().surface().panel());
        content.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG,
                AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        var scroll = new JScrollPane(results);
        var size = scroll.getPreferredSize();
        size.width = AppMetrics.DIALOG_WIDTH;
        scroll.setPreferredSize(size);
        content.add(header, BorderLayout.NORTH);
        content.add(scroll, BorderLayout.CENTER);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        status.setText("매장을 불러오는 중…");
        pack();
        setLocationRelativeTo(owner);
        load(1);
    }

    private void search() {
        query = search.text();
        load(1);
    }

    private void load(int page) {
        model.clear();
        status.setText("매장을 불러오는 중…");
        controller.searchStores(gate, query, page, result -> {
            model.addAll(result.items());
            pages.setPage(result.request().page(), result.totalPages(), result.totalCount());
            pages.setVisible(result.totalPages() > 1);
            status.setText(result.isEmpty() ? "검색 결과가 없습니다." : "배정할 매장을 선택해 주세요.");
        }, () -> status.setText("매장을 불러오지 못했습니다. 검색을 다시 시도해 주세요."));
    }

    @Override public void dispose() {
        gate.cancelCurrent();
        super.dispose();
    }
}
