package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.List;

/**
 * Figma 21 지도 상태: 원인이나 위치를 표시하고 주소 복사·브라우저 열기 동작을 제공한다.
 */
public final class MapFallbackPanel extends JPanel {

    /** 주소가 없는 경우처럼 동작에 필요한 데이터가 없으면 버튼을 비활성화한다. */
    public record Action(String label, RsisButton.Tone tone, boolean enabled, Runnable run) { }

    private final AppTheme theme;

    /**
     * @param code    지도 상태 태그
     * @param context 오른쪽 위 보조 정보(주소, 좌표)
     */
    public MapFallbackPanel(Tag.Tone tone, String code, String context, String message, List<Action> actions, AppTheme theme) {
        this.theme = theme;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(14, AppMetrics.SPACE_LG, 14, AppMetrics.SPACE_LG));
        var p = theme.palette();
        var t = theme.type();

        JPanel top = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        top.setOpaque(false);
        JPanel tagWrap = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tagWrap.setOpaque(false);
        tagWrap.add(new Tag(code, tone, theme));
        top.add(tagWrap, BorderLayout.WEST);
        JLabel ctx = new JLabel(context, JLabel.RIGHT);
        ctx.setFont(t.caption().font());
        ctx.setForeground(p.text().secondary());
        ctx.setToolTipText(context);
        top.add(ctx, BorderLayout.CENTER);
        add(aligned(top));

        if (!message.isBlank()) {
            add(Box.createVerticalStrut(AppMetrics.SPACE_SM));
            WrappedLabel body = new WrappedLabel().followWidth();
            body.setText(message);
            body.setFont(t.caption().font());
            body.setLineHeight(t.caption().lineHeight() + AppMetrics.SPACE_XS);
            body.setForeground(p.text().secondary());
            add(aligned(body));
        }

        if (!actions.isEmpty()) {
            add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_SM, 0));
            buttons.setOpaque(false);
            buttons.setBorder(BorderFactory.createEmptyBorder(0, -AppMetrics.SPACE_SM - AppMetrics.FOCUS_RING, 0, 0));
            for (Action a : actions) {
                RsisButton b = new RsisButton(a.label(), a.tone(), theme);
                b.setEnabled(a.enabled());
                b.addActionListener(e -> a.run().run());
                buttons.add(b);
            }
            add(aligned(buttons));
        }
        getAccessibleContext().setAccessibleName("카카오 지도: " + code);
    }

    private static JComponent aligned(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.surface().subtle(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }
}
