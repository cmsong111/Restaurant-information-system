package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppIcons;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;

/**
 * Figma {@code Widget/StatePanel}: 화면 안에 띄우는 빈 결과·불러오는 중·오류 안내(별도 창을 쓰지 않는다).
 * 카드(모서리 lg, 여백 16, 간격 8) 안에 40px 원형 아이콘, Subheading 제목, Body 설명, 선택적 동작 버튼.
 */
public final class StatePanel extends JPanel implements ThemeAware {

    public enum Kind { EMPTY, LOADING, ERROR }

    private static final int ICON_CIRCLE = 40;
    /** 아직 배치되지 않았을 때 줄바꿈 높이를 계산할 기준 폭(Figma StatePanel 430). */
    private static final int DEFAULT_WIDTH = 430;

    private final JLabel title = new JLabel();
    /** 설명. 패널 안쪽 폭에 맞춰 줄바꿈한다. */
    private final WrappedLabel body = new WrappedLabel();
    private final IconCircle icon = new IconCircle();
    private final Component actionGap = Box.createVerticalStrut(AppMetrics.SPACE_XS);
    private final JPanel actionRow = new JPanel();
    private final java.util.List<RsisButton> actions = new java.util.ArrayList<>();
    private AppTheme theme;
    private Kind kind = Kind.EMPTY;

    public StatePanel(AppTheme theme) {
        this.theme = theme;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_LG, AppMetrics.SPACE_LG, AppMetrics.SPACE_LG, AppMetrics.SPACE_LG));
        for (JComponent c : new JComponent[]{icon, title, body}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        add(icon);
        add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        add(title);
        add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
        add(body);
        actionRow.setOpaque(false);
        actionRow.setLayout(new BoxLayout(actionRow, BoxLayout.X_AXIS));
        actionRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        applyTheme(theme);
    }

    /** 상태 패널 아래 버튼. 첫 버튼이 주 동작이다(Figma 30: 다시 시도 Primary + 필터 초기화 Secondary). */
    public record Action(String label, RsisButton.Tone tone, Runnable run) { }

    /** 버튼이 하나(Secondary)이거나 없는 경우의 줄임 형태. */
    public void show(Kind kind, String titleText, String bodyText, String actionLabel, Runnable onAction) {
        show(kind, titleText, bodyText, actionLabel == null ? java.util.List.of()
                : java.util.List.of(new Action(actionLabel, RsisButton.Tone.SECONDARY, onAction)));
    }

    /** 상태를 바꾼다. 버튼은 다시 만들며 이전 버튼과 리스너는 남지 않는다. */
    public void show(Kind kind, String titleText, String bodyText, java.util.List<Action> buttons) {
        this.kind = kind;
        title.setText(titleText);
        body.setText(bodyText == null ? "" : bodyText);
        rewrap(getWidth() > 0 ? getWidth() : preferredWidth);
        getAccessibleContext().setAccessibleName(titleText);
        remove(actionGap);
        remove(actionRow);
        actionRow.removeAll();
        actions.clear();
        for (Action a : buttons) {
            RsisButton button = new RsisButton(a.label(), a.tone(), theme);
            button.addActionListener(e -> a.run().run());
            if (!actions.isEmpty()) {
                actionRow.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
            }
            actionRow.add(button);
            actions.add(button);
        }
        if (!actions.isEmpty()) {
            add(actionGap);
            add(actionRow);
        }
        applyTheme(theme);
        revalidate();
        repaint();
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var p = theme.palette();
        title.setFont(theme.type().subheading().font());
        title.setForeground(p.text().primary());
        body.setFont(theme.type().body().font());
        body.setLineHeight(theme.type().body().lineHeight());
        body.setForeground(p.text().secondary());
        actions.forEach(b -> b.applyTheme(theme));
        repaint();
    }

    private int preferredWidth = DEFAULT_WIDTH;

    /** 배치 전 기준 폭. 실제 폭이 정해지면 그 폭으로 다시 줄바꿈한다. */
    public void setPreferredWidth(int width) {
        this.preferredWidth = width;
        revalidate();
    }

    /** 설명을 현재(또는 기준) 폭으로 먼저 줄바꿈한 뒤 높이를 계산한다. 한글 설명이 잘리지 않게 한다. */
    @Override
    public Dimension getPreferredSize() {
        int width = getWidth() > 0 ? getWidth() : preferredWidth;
        rewrap(width);
        Dimension d = super.getPreferredSize();
        return new Dimension(width, d.height);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    public void doLayout() {
        rewrap(getWidth());
        super.doLayout();
    }

    /** 설명 줄바꿈 폭을 맞추고, 바뀌었으면 BoxLayout 크기 캐시를 지운다. */
    private void rewrap(int width) {
        if (body.setWrapWidth(innerWidth(width))) {
            ((BoxLayout) getLayout()).invalidateLayout(this);
        }
    }

    private int innerWidth(int width) {
        Insets in = getInsets();
        return Math.max(1, width - in.left - in.right);
    }


    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_LG,
                    p.surface().panel(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }

    private final class IconCircle extends JComponent {
        IconCircle() {
            Dimension size = new Dimension(ICON_CIRCLE, ICON_CIRCLE);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                boolean error = kind == Kind.ERROR;
                Painting.control(g2, 0, 0, ICON_CIRCLE, ICON_CIRCLE, AppMetrics.RADIUS_PILL,
                        error ? p.status().errorBg() : p.action().soft(), null, 0, null);
                AppIcons.Glyph glyph = switch (kind) {
                    case EMPTY -> AppIcons.Glyph.SEARCH;
                    case LOADING -> AppIcons.Glyph.REFRESH;
                    case ERROR -> AppIcons.Glyph.ALERT;
                };
                AppIcons.icon(glyph, 20, error ? p.status().errorText() : p.text().secondary())
                        .paintIcon(this, g2, (ICON_CIRCLE - 20) / 2, (ICON_CIRCLE - 20) / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
