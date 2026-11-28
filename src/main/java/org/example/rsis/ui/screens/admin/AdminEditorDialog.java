package org.example.rsis.ui.screens.admin;

import org.example.rsis.domain.common.GeoPoint;
import org.example.rsis.domain.menu.MenuDraft;
import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.domain.store.BusanDistrict;
import org.example.rsis.domain.store.FoodType;
import org.example.rsis.domain.store.ManualStore;
import org.example.rsis.ui.components.base.FieldBox;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.RsisCheckBox;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

final class AdminEditorDialog extends JDialog {
    private final JPanel fields = new JPanel();
    private final WrappedLabel message = new WrappedLabel().followWidth();
    private final RsisButton confirm;
    private final RsisButton cancel;
    private final AppTheme theme;
    private boolean saving;

    private AdminEditorDialog(Window owner, AppTheme theme, String title, String confirmLabel) {
        super(owner, title, ModalityType.APPLICATION_MODAL);
        this.theme = theme;
        fields.setOpaque(false);
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.setPreferredSize(null);
        var content = new JPanel(new BorderLayout(0, AppMetrics.SPACE_MD));
        content.setBackground(theme.palette().surface().panel());
        content.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XL, AppMetrics.SPACE_XL,
                AppMetrics.SPACE_XL, AppMetrics.SPACE_XL));
        var heading = new JLabel(title);
        heading.setFont(theme.type().heading().font());
        heading.setForeground(theme.palette().text().primary());
        content.add(heading, BorderLayout.NORTH);
        var scroll = new JScrollPane(fields, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        content.add(scroll, BorderLayout.CENTER);

        confirm = new RsisButton(confirmLabel, RsisButton.Tone.PRIMARY, theme);
        cancel = new RsisButton("취소", RsisButton.Tone.SECONDARY, theme);
        cancel.addActionListener(event -> dispose());
        var buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, AppMetrics.SPACE_SM, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(confirm);
        message.setFont(theme.type().body().font());
        message.setLineHeight(theme.type().body().lineHeight());
        message.setVisible(false);
        var footer = new JPanel(new BorderLayout(0, AppMetrics.SPACE_SM));
        footer.setOpaque(false);
        footer.add(message, BorderLayout.CENTER);
        footer.add(buttons, BorderLayout.SOUTH);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        getRootPane().setDefaultButton(confirm);
        getRootPane().registerKeyboardAction(event -> {
            if (!saving) {
                dispose();
            }
        }, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
    }

    static void register(Window owner, AppTheme theme, BiConsumer<ManualStore, Consumer<String>> submit) {
        var dialog = new AdminEditorDialog(owner, theme, "신규 매장 수동 등록", "매장 등록");
        var name = new JTextField(24);
        var address = new JTextField();
        var district = dialog.choices("구·군을 선택하세요", BusanDistrict.values(), BusanDistrict::label);
        var category = dialog.choices("업종을 선택하세요", FoodType.values(), FoodType::label);
        var phone = new JTextField();
        var hours = new JTextField();
        var representativeMenu = new JTextField();
        var latitude = new JTextField();
        var longitude = new JTextField();
        dialog.addRow(dialog.field("음식점 이름 *", name));
        dialog.addRow(dialog.labeled("구·군 *", district, district), dialog.labeled("업종 *", category, category));
        dialog.addRow(dialog.field("도로명 주소 *", address));
        dialog.addRow(dialog.field("전화번호", phone), dialog.field("영업시간", hours));
        dialog.addRow(dialog.field("대표 메뉴", representativeMenu));
        dialog.addRow(dialog.field("위도 (선택)", latitude), dialog.field("경도 (선택)", longitude));

        var note = new WrappedLabel().followWidth();
        note.setFont(theme.type().caption().font());
        note.setLineHeight(theme.type().caption().lineHeight());
        note.setForeground(theme.palette().text().secondary());
        note.setText("등록한 관리자가 매장 소유자로 지정됩니다. 수동 등록 매장은 공공데이터 자동 병합 대상에서 제외됩니다.");
        dialog.addRow(note);
        dialog.open(name, () -> new ManualStore(name.getText(), selected(district, BusanDistrict.values()),
                selected(category, FoodType.values()), address.getText(), phone.getText(), hours.getText(),
                representativeMenu.getText(), coordinates(latitude.getText().strip(), longitude.getText().strip())), submit);
    }

    static void menu(Window owner, AppTheme theme, MenuItem item, BiConsumer<MenuDraft, Consumer<String>> submit) {
        var dialog = new AdminEditorDialog(owner, theme, item == null ? "새 메뉴 추가" : "메뉴 수정", "저장");
        var name = new JTextField(item == null ? "" : item.name(), 24);
        var price = new JTextField(item == null ? "" : Long.toString(item.priceKrw()));
        var description = new JTextArea(item == null ? "" : item.description().orElse(""), 3, 24);
        var image = new JTextField(item == null ? "" : item.imageUrl().orElse(""));
        var signature = new RsisCheckBox("대표 메뉴", theme);
        signature.setSelected(item != null && item.signature());
        dialog.addRow(dialog.field("메뉴 이름 *", name));
        dialog.addRow(dialog.field("가격 (원) *", price));
        dialog.addRow(dialog.field("메뉴 설명", description));
        dialog.addRow(dialog.field("이미지 URL", image));
        dialog.addRow(signature);
        dialog.open(name, () -> new MenuDraft(name.getText(), price(price.getText()), description.getText(),
                image.getText(), signature.isSelected()), submit);
    }

    private <T> JComboBox<String> choices(String placeholder, T[] options, Function<T, String> label) {
        var combo = new JComboBox<String>();
        combo.setFont(theme.type().body().font());
        combo.addItem(placeholder);
        Arrays.stream(options).map(label).forEach(combo::addItem);
        combo.setPreferredSize(new Dimension(combo.getPreferredSize().width, AppMetrics.CONTROL));
        return combo;
    }

    private static <T> T selected(JComboBox<String> combo, T[] options) {
        int index = combo.getSelectedIndex() - 1;
        return index < 0 ? null : options[index];
    }

    private JComponent field(String label, JTextComponent input) {
        var box = input instanceof JTextArea ? new FieldBox(input, AppMetrics.INPUT_MULTILINE) : new FieldBox(input);
        box.applyTheme(theme);
        return labeled(label, input, box);
    }

    private JComponent labeled(String label, JComponent input, JComponent frame) {
        var panel = new JPanel(new BorderLayout(0, AppMetrics.SPACE_XS));
        panel.setOpaque(false);
        var title = new JLabel(label);
        title.setLabelFor(input);
        title.setFont(theme.type().label().font());
        title.setForeground(theme.palette().text().secondary());
        panel.add(title, BorderLayout.NORTH);
        panel.add(frame, BorderLayout.CENTER);
        return panel;
    }

    private void addRow(JComponent... components) {
        var row = new JPanel(new GridLayout(1, 0, AppMetrics.SPACE_MD, 0)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, AppMetrics.SPACE_MD, 0));
        row.setOpaque(false);
        for (var component : components) {
            row.add(component);
        }
        fields.add(row);
    }

    private <T> void open(JTextField initialFocus, Supplier<T> draft, BiConsumer<T, Consumer<String>> submit) {
        confirm.addActionListener(event -> {
            T value;
            try {
                value = draft.get();
            } catch (IllegalArgumentException e) {
                showMessage(e.getMessage(), true);
                return;
            }
            saving = true;
            confirm.setEnabled(false);
            cancel.setEnabled(false);
            setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
            showMessage("저장하는 중…", false);
            submit.accept(value, error -> {
                if (error == null) {
                    dispose();
                    return;
                }
                saving = false;
                confirm.setEnabled(true);
                cancel.setEnabled(true);
                setDefaultCloseOperation(DISPOSE_ON_CLOSE);
                showMessage(error, true);
            });
        });
        pack();
        int availableHeight = getGraphicsConfiguration().getBounds().height - AppMetrics.SPACE_3XL * 2;
        setSize(Math.max(getWidth(), AppMetrics.ADMIN_EDITOR_WIDTH), Math.min(getHeight(), availableHeight));
        setLocationRelativeTo(getOwner());
        javax.swing.SwingUtilities.invokeLater(initialFocus::requestFocusInWindow);
        setVisible(true);
    }

    private void showMessage(String text, boolean error) {
        message.setForeground(error ? theme.palette().status().errorText() : theme.palette().text().secondary());
        message.setText(text);
        message.setVisible(true);
    }

    private static long price(String value) {
        try {
            return Long.parseLong(value.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("가격은 0원 이상의 정수로 입력해 주세요.");
        }
    }

    private static Optional<GeoPoint> coordinates(String latitude, String longitude) {
        if (latitude.isEmpty() && longitude.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new GeoPoint(new BigDecimal(latitude), new BigDecimal(longitude)));
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalArgumentException("위도와 경도를 모두 올바른 숫자로 입력해 주세요.");
        }
    }
}
