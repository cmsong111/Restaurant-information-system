package org.example.rsis.ui.screens.startup;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.components.base.ViewportPanel;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.ExecutionException;

public final class StartupDiagnosticDialog {
    private static final int CONTENT_WIDTH = AppMetrics.STARTUP_DIALOG_WIDTH - 2 * CardPanel.PADDING - AppMetrics.SCROLLBAR;
    private static final int DETAIL_LABEL_WIDTH = AppMetrics.SPACE_3XL * 2;

    private StartupDiagnosticDialog() { }

    public static void show(StartupDiagnostic diagnostic, AppTheme theme) {
        // DB 초기화 전이라 소유자가 될 메인 창이 아직 없다.
        var dialog = new JDialog((Window) null, "RSIS · 부팅 진단", JDialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var panel = content(theme, diagnostic, dialog::dispose);
        dialog.setContentPane(panel);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        var available = dialog.getGraphicsConfiguration().getBounds();
        dialog.setSize(Math.min(dialog.getWidth(), available.width - AppMetrics.SPACE_2XL),
                Math.min(dialog.getHeight(), available.height - AppMetrics.SPACE_2XL));
        dialog.setLocationRelativeTo(null);
        dialog.setVisible(true);
    }

    static JPanel content(AppTheme theme, StartupDiagnostic diagnostic, Runnable close) {
        var palette = theme.palette();
        var status = palette.status();
        Tag.Tone tone = switch (diagnostic.severity()) {
            case INFO -> Tag.Tone.INFO;
            case WARNING -> Tag.Tone.WARNING;
            case ERROR -> Tag.Tone.ERROR;
        };
        Color fill = switch (diagnostic.severity()) {
            case INFO -> status.infoBg();
            case WARNING -> status.warningBg();
            case ERROR -> status.errorBg();
        };
        Color text = switch (diagnostic.severity()) {
            case INFO -> status.infoText();
            case WARNING -> status.warningText();
            case ERROR -> status.errorText();
        };
        var body = new ViewportPanel(null);
        body.setOpaque(false);
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        var heading = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        heading.setOpaque(false);
        var code = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        code.setOpaque(false);
        var badge = new Tag(diagnostic.code(), tone, theme);
        code.add(badge);
        heading.add(code, BorderLayout.WEST);
        var title = wrapped(diagnostic.title(), theme.type().heading(), palette.text().primary());
        title.setWrapWidth(CONTENT_WIDTH - badge.getPreferredSize().width - AppMetrics.SPACE_SM);
        heading.add(title, BorderLayout.CENTER);
        append(body, heading);
        append(body, wrapped(diagnostic.description(), theme.type().body(), palette.text().secondary()));

        var facts = block(palette.surface().subtle(), palette.border().subtle());
        facts.setLayout(new BoxLayout(facts, BoxLayout.Y_AXIS));
        for (var detail : diagnostic.details()) {
            var row = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
            row.setOpaque(false);
            var label = new JLabel(detail.label());
            label.setFont(theme.type().caption().font());
            label.setForeground(palette.text().secondary());
            label.setPreferredSize(new Dimension(DETAIL_LABEL_WIDTH, label.getPreferredSize().height));
            row.add(label, BorderLayout.WEST);
            var value = wrapped(detail.value(), theme.type().body(), palette.text().primary());
            value.setWrapWidth(CONTENT_WIDTH - DETAIL_LABEL_WIDTH - 3 * AppMetrics.SPACE_MD);
            row.add(value, BorderLayout.CENTER);
            append(facts, row);
        }
        append(body, facts);
        var hint = block(fill, null);
        var guidance = wrapped(diagnostic.suggestion(), theme.type().body(), text);
        guidance.setWrapWidth(CONTENT_WIDTH - 2 * AppMetrics.SPACE_MD);
        hint.add(guidance);
        append(body, hint);

        var frame = new CardPanel(new BorderLayout(0, AppMetrics.SPACE_LG), theme);
        frame.setPreferredSize(new Dimension(AppMetrics.STARTUP_DIALOG_WIDTH, AppMetrics.STARTUP_DIALOG_HEIGHT));
        var scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(AppMetrics.SPACE_LG);
        frame.add(scroll, BorderLayout.CENTER);
        var result = wrapped("", theme.type().caption(), palette.text().secondary());
        result.setVisible(false);
        var footer = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, AppMetrics.SPACE_XS));
        footer.setOpaque(false);
        footer.add(result, BorderLayout.NORTH);
        var step = wrapped(diagnostic.footer(), theme.type().caption(), palette.text().muted());
        step.setVerticalAlignment(JLabel.CENTER);
        footer.add(step, BorderLayout.CENTER);
        var actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, AppMetrics.SPACE_XS, 0));
        actions.setOpaque(false);
        var action = new RsisButton(diagnostic.actionLabel(), RsisButton.Tone.SECONDARY, theme, true);
        action.addActionListener(event -> runAction(diagnostic, action, result));
        var exit = new RsisButton(diagnostic.exitCode() == 0 ? "확인 및 종료" : "종료",
                diagnostic.exitCode() == 0 ? RsisButton.Tone.PRIMARY : RsisButton.Tone.DANGER, theme, true);
        exit.addActionListener(event -> close.run());
        actions.add(action);
        actions.add(exit);
        footer.add(actions, BorderLayout.EAST);
        frame.add(footer, BorderLayout.SOUTH);
        return frame;
    }

    private static void runAction(StartupDiagnostic diagnostic, RsisButton button, WrappedLabel result) {
        if (diagnostic.actionFolder() == null) {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(diagnostic.copyText()), null);
                feedback(result, "진단 정보를 복사했습니다.");
            } catch (RuntimeException e) {
                feedback(result, "클립보드를 사용할 수 없습니다.");
            }
            return;
        }
        button.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws IOException {
                var folder = diagnostic.actionFolder();
                if (!Files.isDirectory(folder)) {
                    throw new IOException("진단 폴더가 없습니다.");
                }
                Desktop.getDesktop().open(folder.toFile());
                return null;
            }

            @Override protected void done() {
                button.setEnabled(true);
                try {
                    get();
                    feedback(result, "폴더 열기를 요청했습니다.");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    feedback(result, "폴더를 열지 못했습니다.");
                } catch (ExecutionException e) {
                    feedback(result, "폴더를 열지 못했습니다. 표시된 경로를 확인해 주세요.");
                }
            }
        }.execute();
    }

    private static void feedback(WrappedLabel label, String text) {
        label.setText(text);
        label.setVisible(true);
    }

    private static WrappedLabel wrapped(String text, org.example.rsis.ui.theme.AppTypography.TextStyle style, Color color) {
        var label = new WrappedLabel().followWidth();
        label.setWrapWidth(CONTENT_WIDTH);
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(text);
        label.setFont(style.font());
        label.setLineHeight(style.lineHeight());
        label.setForeground(color);
        return label;
    }

    private static void append(JPanel column, JComponent component) {
        if (column.getComponentCount() > 0) {
            column.add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        }
        var row = new JPanel(new BorderLayout()) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(JComponent.LEFT_ALIGNMENT);
        row.add(component);
        column.add(row);
    }

    private static JPanel block(Color fill, Color stroke) {
        var panel = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                var graphics = Painting.smooth(g);
                try {
                    Painting.control(graphics, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, fill, stroke, 1f, null);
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
}
