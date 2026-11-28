package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.util.Optional;

/**
 * Figma {@code Widget/SourceMergeCard}(25-829): 병합 후보 제목·상태 배지, 기존 매장과 새 출처 레코드를 좌우로 비교,
 * "별도 매장으로 유지"/"같은 매장으로 연결" 버튼. 연결 후에는 강조 테두리와 "연결 해제" 링크를 보인다.
 * 화면 모델({@link Model})만 받아 그린다.
 */
public final class SourceMergeCard extends JPanel implements ThemeAware {

    public enum Status { PENDING, WORKING, LINKED, SEPARATED, REJECTED }

    /** 비교 한쪽 면: 출처 표시(강조), 상호, 주소, 전화·키 등 보조 줄. */
    public record Side(String header, String name, String address, String detail) { }

    /**
     * @param store  후보 매장. 후보가 없으면 빈 값(연결 버튼을 숨긴다)
     * @param footer 처리 결과 문구(연결·별도 유지 후)
     */
    public record Model(String title, Status status, Optional<Side> store, Side incoming, String footer) { }

    private final JLabel title = new JLabel();
    private final Badge badge;
    private final JPanel sides = new JPanel(new GridLayout(1, 2, AppMetrics.SPACE_MD, 0));
    private final JLabel result = new JLabel();
    private final RsisButton separate;
    private final RsisButton link;
    private final RsisButton undo;
    private final JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
    private AppTheme theme;
    private Model model;

    public SourceMergeCard(AppTheme theme, Model model, Runnable onSeparate, Runnable onLink, Runnable onUndo) {
        super(new BorderLayout(0, AppMetrics.SPACE_MD));
        this.theme = theme;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG + AppMetrics.SPACE_XS, AppMetrics.SPACE_LG + AppMetrics.SPACE_XS,
                AppMetrics.SPACE_LG + AppMetrics.SPACE_XS, AppMetrics.SPACE_LG + AppMetrics.SPACE_XS));
        badge = new Badge("검토 대기", Badge.Tone.WARNING, theme);
        separate = new RsisButton("별도 매장으로 유지", RsisButton.Tone.SECONDARY, theme);
        link = new RsisButton("같은 매장으로 연결", RsisButton.Tone.PRIMARY, theme);
        undo = new RsisButton("연결 해제", RsisButton.Tone.GHOST, theme);
        separate.addActionListener(e -> onSeparate.run());
        link.addActionListener(e -> onLink.run());
        undo.addActionListener(e -> onUndo.run());

        var header = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        header.setOpaque(false);
        header.add(title, BorderLayout.CENTER);
        header.add(badge, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        sides.setOpaque(false);
        add(sides, BorderLayout.CENTER);
        // Figma: 결과 문구와 "연결 해제"를 오른쪽 한 줄에 둔다. FlowLayout이 높이가 다른 버튼과 글자를 세로 가운데로 맞춘다.
        actions.setOpaque(false);
        actions.add(result);
        actions.add(separate);
        actions.add(link);
        actions.add(undo);
        add(actions, BorderLayout.SOUTH);
        render(model);
    }

    public void render(Model model) {
        this.model = model;
        title.setText(model.title());
        title.getAccessibleContext().setAccessibleName(model.title());
        badge.setText(switch (model.status()) {
            case PENDING -> "검토 대기";
            case WORKING -> "처리 중";
            case LINKED -> "연결 완료";
            case SEPARATED -> "별도 매장";
            case REJECTED -> "병합 안 함";
        });
        badge.setTone(switch (model.status()) {
            case PENDING -> Badge.Tone.WARNING;
            case WORKING -> Badge.Tone.INFO;
            case LINKED -> Badge.Tone.SUCCESS;
            case SEPARATED, REJECTED -> Badge.Tone.ACCENT;
        });
        sides.removeAll();
        sides.add(side(model.store().orElse(new Side("후보 매장 없음", "같은 매장 후보가 없습니다", "", "별도 매장으로만 처리할 수 있습니다"))));
        sides.add(side(model.incoming()));
        boolean open = model.status() == Status.PENDING || model.status() == Status.WORKING;
        separate.setVisible(open);
        link.setVisible(open && model.store().isPresent());
        separate.setEnabled(model.status() == Status.PENDING);
        link.setEnabled(model.status() == Status.PENDING);
        undo.setVisible(model.status() == Status.LINKED);
        result.setText(model.footer());
        result.setVisible(!model.footer().isBlank());
        link.getAccessibleContext().setAccessibleName(model.title() + " 같은 매장으로 연결");
        separate.getAccessibleContext().setAccessibleName(model.title() + " 별도 매장으로 유지");
        undo.getAccessibleContext().setAccessibleName(model.title() + " 연결 해제");
        applyColors();
        revalidate();
        repaint();
    }

    private JComponent side(Side side) {
        var panel = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = Painting.smooth(g);
                try {
                    var p = theme.palette();
                    Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                            p.surface().panel(), p.border().subtle(), 1f, null);
                } finally {
                    g2.dispose();
                }
            }
        };
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD, AppMetrics.SPACE_MD));
        var p = theme.palette();
        add(panel, label(side.header(), theme.type().caption().font(), p.text().accent()), AppMetrics.SPACE_XS);
        add(panel, label(side.name(), theme.type().label().font(), p.text().primary()), AppMetrics.SPACE_XS);
        if (!side.address().isBlank()) {
            add(panel, label(side.address(), theme.type().caption().font(), p.text().secondary()), AppMetrics.SPACE_XS);
        }
        add(panel, label(side.detail(), theme.type().caption().font(), p.text().secondary()), 0);
        return panel;
    }

    private static JLabel label(String text, java.awt.Font font, Color color) {
        var label = new JLabel(text);
        label.setFont(font);
        label.setForeground(color);
        label.setToolTipText(text);
        return label;
    }

    private static void add(JPanel column, JComponent child, int gap) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        column.add(child);
        if (gap > 0) {
            column.add(Box.createVerticalStrut(gap));
        }
    }

    private void applyColors() {
        title.setFont(theme.type().heading().font());
        title.setForeground(theme.palette().text().primary());
        result.setFont(theme.type().caption().font());
        result.setForeground(theme.palette().text().accent());
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        badge.applyTheme(theme);
        for (RsisButton button : new RsisButton[]{separate, link, undo}) {
            button.applyTheme(theme);
        }
        render(model);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            boolean linked = model != null && model.status() == Status.LINKED;
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_LG, p.surface().panel(),
                    linked ? p.action().primary() : p.border().subtle(), linked ? 1.5f : 1f, null);
        } finally {
            g2.dispose();
        }
    }
}
