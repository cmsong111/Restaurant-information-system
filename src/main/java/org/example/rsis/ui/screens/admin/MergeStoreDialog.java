package org.example.rsis.ui.screens.admin;

import org.example.rsis.application.port.persistence.AdminStoreRepository.Row;
import org.example.rsis.application.store.AdminStoreService.StoreForm;
import org.example.rsis.domain.sync.PublicDataSource;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.SearchField;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 관리자 매장 병합: 같은 가게가 두 매장으로 들어간 경우 다른 매장을 골라 지금 매장으로 합친다(시스템 관리자).
 * 합칠 매장의 출처 레코드·메뉴·리뷰·즐겨찾기가 옮겨 오고, 비어 있던 칸만 채워지며, 합친 매장은 숨겨진다.
 */
final class MergeStoreDialog extends JDialog {

    private final DefaultListModel<Row> model = new DefaultListModel<>();
    private final JList<Row> list = new JList<>(model);
    private final JLabel status = new JLabel(" ");

    MergeStoreDialog(Window owner, AppTheme theme, StoreForm keep, AdminStoresController controller) {
        super(owner, "다른 매장과 병합", ModalityType.DOCUMENT_MODAL);
        var p = theme.palette();
        var type = theme.type();
        var content = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));
        content.setBackground(p.surface().panel());
        content.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_XL, AppMetrics.SPACE_XL, AppMetrics.SPACE_XL));

        var intro = new WrappedLabel();
        intro.setFont(type.caption().font());
        intro.setLineHeight(type.caption().lineHeight());
        intro.setForeground(p.text().secondary());
        intro.setWrapWidth(AppMetrics.DIALOG_WIDTH);
        intro.setText("‘" + keep.name() + "’에 합칠 매장을 고르세요. 고른 매장의 출처·메뉴·리뷰·즐겨찾기가 옮겨 오고, "
                + "비어 있던 칸만 채워지며, 고른 매장은 숨겨집니다. 남길 매장의 지금 정보는 바뀌지 않습니다.");
        var title = new JLabel("다른 매장과 병합");
        title.setFont(type.heading().font());
        title.setForeground(p.text().primary());
        var search = new SearchField("상호·주소로 합칠 매장 찾기", theme);
        var top = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
        top.setOpaque(false);
        top.add(title, BorderLayout.NORTH);
        top.add(intro, BorderLayout.CENTER);
        top.add(search, BorderLayout.SOUTH);
        content.add(top, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFont(type.body().font());
        list.setCellRenderer((jlist, row, index, selected, focused) -> {
            var label = new JLabel("<html>" + escape(row.name()) + "<br><small>" + escape(String.join(" · ",
                    row.district(), row.address() == null ? "" : row.address())) + " · "
                    + escape(row.sources().stream().map(PublicDataSource::displayName).collect(Collectors.joining(", ")))
                    + "</small></html>");
            label.setOpaque(true);
            label.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_SM, AppMetrics.SPACE_SM, AppMetrics.SPACE_SM, AppMetrics.SPACE_SM));
            label.setBackground(selected ? p.surface().selected() : p.surface().panel());
            label.setForeground(p.text().primary());
            label.setFont(type.body().font());
            return label;
        });
        list.getAccessibleContext().setAccessibleName("합칠 매장 후보");
        var scroller = new JScrollPane(list);
        scroller.setPreferredSize(new Dimension(AppMetrics.DIALOG_WIDTH, 280));
        content.add(scroller, BorderLayout.CENTER);

        status.setFont(type.caption().font());
        status.setForeground(p.text().secondary());
        var cancel = new RsisButton("취소", RsisButton.Tone.SECONDARY, theme);
        var confirm = new RsisButton("이 매장으로 합치기", RsisButton.Tone.PRIMARY, theme);
        confirm.setEnabled(false);
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        actions.setOpaque(false);
        actions.add(cancel);
        actions.add(confirm);
        var bottom = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
        bottom.setOpaque(false);
        bottom.add(status, BorderLayout.NORTH);
        bottom.add(actions, BorderLayout.SOUTH);
        content.add(bottom, BorderLayout.SOUTH);

        Runnable runSearch = () -> {
            status.setText("찾는 중…");
            controller.searchCandidates(search.text(), rows -> show(rows, keep.id()));
        };
        search.field().addActionListener(event -> runSearch.run());
        list.addListSelectionListener(event -> confirm.setEnabled(list.getSelectedValue() != null));
        cancel.addActionListener(event -> dispose());
        confirm.addActionListener(event -> {
            Row chosen = list.getSelectedValue();
            if (chosen == null) {
                return;
            }
            int answer = JOptionPane.showConfirmDialog(this, "‘" + chosen.name() + "’을(를) ‘" + keep.name()
                    + "’(으)로 합칠까요?\n합친 매장은 숨겨지며 되돌리려면 숨긴 매장 복구와 출처 정리가 필요합니다.",
                    "매장 병합", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer == JOptionPane.OK_OPTION) {
                controller.mergeInto(chosen.id());
                dispose();
            }
        });
        getRootPane().registerKeyboardAction(event -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        pack();
        setLocationRelativeTo(owner);
        search.field().setText(initialQuery(keep.name()));
        runSearch.run();
    }

    private void show(List<Row> rows, long keepId) {
        model.clear();
        rows.stream().filter(r -> r.id() != keepId).forEach(model::addElement);
        status.setText(model.isEmpty() ? "합칠 후보가 없습니다. 검색어를 바꿔 보세요." : "후보 " + model.size() + "곳");
    }

    /** 비슷한 이름의 중복을 찾도록 상호 앞부분(첫 낱말, 한 낱말이면 앞 세 글자)으로 시작한다. */
    static String initialQuery(String name) {
        String trimmed = name == null ? "" : name.strip();
        int space = trimmed.indexOf(' ');
        if (space > 0) {
            return trimmed.substring(0, space);
        }
        return trimmed.length() > 3 ? trimmed.substring(0, 3) : trimmed;
    }

    private static String escape(String value) {
        return value == null ? "" : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
