package org.example.rsis.ui.screens.dialog;

import org.example.rsis.application.review.ReviewService;
import org.example.rsis.application.review.ReviewService.Draft;
import org.example.rsis.application.review.ReviewService.Field;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.widget.RatingPicker;
import org.example.rsis.ui.screens.detail.ReviewComposer;
import org.example.rsis.ui.state.StateStore;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.function.Consumer;
import java.util.Optional;

public final class ReviewDialog extends JDialog {
    private static final String TITLE_HINT = "제목은 최대 " + ReviewService.TITLE_LIMIT + "자";
    private static final String BODY_HINT = "내용은 최대 %,d자".formatted(ReviewService.BODY_LIMIT);
    private final AppTheme theme;
    private final StateStore<ReviewComposer.State> state;
    private final RatingPicker stars;
    private final JTextField title = new JTextField();
    private final JTextArea body = new JTextArea(4, 1);
    private final JLabel ratingHint = new JLabel(" ");
    private final JLabel titleHint = new JLabel();
    private final JLabel bodyHint = new JLabel();
    private final JLabel status = new JLabel(" ");
    private final InputBox titleBox;
    private final InputBox bodyBox;
    private final RsisButton submit;
    private final RsisButton cancel;

    public ReviewDialog(Window owner, AppTheme theme, String storeName, Optional<Draft> existing,
                        StateStore<ReviewComposer.State> state, Consumer<Draft> onSubmit) {
        super(owner, existing.isPresent() ? "리뷰 수정" : "리뷰 작성", ModalityType.DOCUMENT_MODAL);
        this.theme = theme;
        this.state = state;
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setResizable(false);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) { cancel(); }
        });
        var heading = new JLabel(getTitle() + " · " + storeName);
        heading.setFont(theme.type().subheading().font());
        heading.setForeground(theme.palette().text().primary());
        stars = new RatingPicker(theme);
        existing.ifPresent(draft -> {
            stars.select(draft.rating());
            title.setText(draft.title());
            body.setText(draft.body());
        });
        var ratingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        ratingRow.setOpaque(false);
        ratingRow.add(stars);

        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        var bodyScroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        bodyScroll.setBorder(BorderFactory.createEmptyBorder());
        bodyScroll.setOpaque(false);
        bodyScroll.getViewport().setOpaque(false);
        titleBox = new InputBox(title, title);
        bodyBox = new InputBox(body, bodyScroll);
        for (var editor : new JTextComponent[]{title, body}) {
            editor.setFont(theme.type().body().font());
            editor.setForeground(theme.palette().text().primary());
            editor.setCaretColor(theme.palette().text().primary());
            editor.setOpaque(false);
            editor.setBorder(BorderFactory.createEmptyBorder());
        }

        submit = new RsisButton(existing.isPresent() ? "변경사항 저장" : "리뷰 등록", RsisButton.Tone.PRIMARY, theme);
        cancel = new RsisButton("취소", RsisButton.Tone.SECONDARY, theme);
        submit.addActionListener(event -> onSubmit.accept(new Draft(stars.rating(), title.getText(), body.getText())));
        cancel.addActionListener(event -> cancel());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        actions.setOpaque(false);
        JPanel buttons = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_SM, 0));
        buttons.setOpaque(false);
        buttons.setPreferredSize(new Dimension(
                2 * (AppMetrics.DIALOG_ACTION_WIDTH + 2 * AppMetrics.FOCUS_RING) + AppMetrics.SPACE_SM,
                submit.getPreferredSize().height));
        buttons.add(cancel);
        buttons.add(submit);
        actions.add(buttons);
        for (JLabel hint : new JLabel[]{ratingHint, titleHint, bodyHint, status}) {
            hint.setFont(theme.type().caption().font());
        }
        stars.addPropertyChangeListener("rating", event -> showHint(stars, ratingHint, "", null));
        clearErrorOnEdit(title, titleBox, titleHint, TITLE_HINT);
        clearErrorOnEdit(body, bodyBox, bodyHint, BODY_HINT);

        Box content = Box.createVerticalBox();
        add(content, heading, AppMetrics.SPACE_MD);
        add(content, ratingRow, 0);
        add(content, ratingHint, AppMetrics.SPACE_SM);
        add(content, inputLabel("리뷰 제목", title), AppMetrics.SPACE_XS);
        add(content, titleBox, AppMetrics.SPACE_XS);
        add(content, titleHint, AppMetrics.SPACE_MD);
        add(content, inputLabel("리뷰 내용", body), AppMetrics.SPACE_XS);
        add(content, bodyBox, AppMetrics.SPACE_XS);
        add(content, bodyHint, AppMetrics.SPACE_XS);
        add(content, status, 0);
        add(content, actions, 0);
        var panel = new CardPanel(new BorderLayout(), theme) {
            @Override public Dimension getPreferredSize() {
                return new Dimension(AppMetrics.DIALOG_WIDTH, super.getPreferredSize().height);
            }
        };
        panel.add(content);
        setContentPane(panel);
        getRootPane().setDefaultButton(submit);
        bindKeys();
    }

    public void showForm() {
        try (var subscription = state.subscribe(value -> value, this::render)) {
            pack();
            setLocationRelativeTo(getOwner());
            SwingUtilities.invokeLater(stars::focusFirstOption);
            setVisible(true);
        }
    }

    private void bindKeys() {
        var root = getRootPane();
        var input = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelReview");
        root.getActionMap().put("cancelReview", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { cancel(); }
        });
        input.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK), "submitReview");
        root.getActionMap().put("submitReview", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { submit.doClick(); }
        });
    }

    private void cancel() {
        if (state.current().phase() != ReviewComposer.Phase.SAVING) {
            dispose();
        }
    }

    private void render(ReviewComposer.State result) {
        if (result.phase() == ReviewComposer.Phase.SAVED) {
            dispose();
            return;
        }
        boolean busy = result.phase() == ReviewComposer.Phase.SAVING;
        stars.setInputEnabled(!busy);
        title.setEditable(!busy);
        body.setEditable(!busy);
        submit.setEnabled(!busy);
        cancel.setEnabled(!busy);
        var errors = result.errors();
        showHint(stars, ratingHint, "", errors.get(Field.RATING));
        showHint(title, titleHint, TITLE_HINT, errors.get(Field.TITLE));
        showHint(body, bodyHint, BODY_HINT, errors.get(Field.BODY));
        titleBox.setInvalid(errors.containsKey(Field.TITLE));
        bodyBox.setInvalid(errors.containsKey(Field.BODY));
        status.setForeground(busy ? theme.palette().status().infoText() : theme.palette().status().errorText());
        status.setText(busy ? "리뷰를 저장하고 있습니다…" : result.message().isEmpty() ? " " : result.message());
        if (errors.containsKey(Field.RATING)) {
            stars.focusFirstOption();
        } else if (errors.containsKey(Field.TITLE)) {
            title.requestFocusInWindow();
        } else if (errors.containsKey(Field.BODY)) {
            body.requestFocusInWindow();
        }
    }

    private void clearErrorOnEdit(JTextComponent editor, InputBox box, JLabel hint, String normal) {
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { clear(); }
            @Override public void removeUpdate(DocumentEvent event) { clear(); }
            @Override public void changedUpdate(DocumentEvent event) { clear(); }

            private void clear() {
                box.setInvalid(false);
                showHint(editor, hint, normal, null);
            }
        });
    }

    private void showHint(JComponent input, JLabel label, String normal, String error) {
        label.setText(error == null ? (normal.isEmpty() ? " " : normal) : error);
        label.setForeground(error == null ? theme.palette().text().muted() : theme.palette().status().errorText());
        input.getAccessibleContext().setAccessibleDescription(error == null ? normal : error);
    }

    private JLabel inputLabel(String text, JComponent target) {
        var result = new JLabel(text);
        result.setLabelFor(target);
        result.setFont(theme.type().label().font());
        result.setForeground(theme.palette().text().primary());
        return result;
    }

    private static void add(Box column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }

    private final class InputBox extends JPanel {
        private final JTextComponent editor;
        private boolean invalid;

        InputBox(JTextComponent editor, JComponent content) {
            super(new BorderLayout());
            this.editor = editor;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_SM, AppMetrics.SPACE_MD,
                    AppMetrics.SPACE_SM, AppMetrics.SPACE_MD));
            add(content, BorderLayout.CENTER);
            editor.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) { repaint(); }
                @Override public void focusLost(FocusEvent event) { repaint(); }
            });
        }

        void setInvalid(boolean invalid) {
            this.invalid = invalid;
            repaint();
        }

        @Override public Dimension getPreferredSize() {
            var natural = super.getPreferredSize();
            return new Dimension(natural.width, Math.max(AppMetrics.CONTROL + AppMetrics.FOCUS_RING * 2, natural.height));
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = Painting.smooth(graphics);
            try {
                var p = theme.palette();
                int pad = AppMetrics.FOCUS_RING;
                boolean focused = editor.isFocusOwner();
                var outline = invalid ? p.border().error() : focused ? p.border().focus() : p.border().control();
                Painting.control(g, pad, pad, getWidth() - 2f * pad, getHeight() - 2f * pad, AppMetrics.RADIUS_MD,
                        p.surface().panel(), outline, invalid || focused ? 2f : 1f, focused ? theme.focusRing() : null);
            } finally {
                g.dispose();
            }
        }
    }
}
