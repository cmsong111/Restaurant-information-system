package org.example.rsis.ui.components.widget;

import org.example.rsis.domain.menu.MenuItem;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.theme.AppIcons;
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
import java.awt.Graphics;
import java.awt.Graphics2D;

/**
 * Figma {@code Widget/MenuItemCard} (Role=User): 높이 88, 여백 12·14, 간격 14, 반경 10, {@code surface/panel} + {@code border/subtle}.
 * 64px 썸네일 자리({@code surface/selected} + 식기 아이콘), 이름(Subheading) + "대표 메뉴" 태그, 설명(Caption, muted), 가격(Subheading, accent).
 * 메뉴 사진은 이미지 서비스(2-E)가 붙으면 썸네일 자리에 그린다.
 */
public final class MenuItemCard extends JPanel {

    public static final int HEIGHT = 88;
    static final int THUMB = 64;

    private final AppTheme theme;

    public MenuItemCard(MenuItem item, AppTheme theme) {
        this(item, theme, null);
    }

    public MenuItemCard(MenuItem item, AppTheme theme, JComponent actions) {
        super(new BorderLayout(14, 0));
        this.theme = theme;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_MD, 14, AppMetrics.SPACE_MD, 14));
        var p = theme.palette();
        var t = theme.type();

        add(new Thumbnail(), BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        JPanel titleRow = new JPanel();
        titleRow.setOpaque(false);
        titleRow.setLayout(new BoxLayout(titleRow, BoxLayout.X_AXIS));
        JLabel name = new JLabel();
        name.putClientProperty("html.disable", Boolean.TRUE);
        name.setText(item.name());
        name.setToolTipText("메뉴 이름 · " + item.name());
        name.setFont(t.subheading().font());
        name.setForeground(p.text().primary());
        titleRow.add(name);
        if (item.signature() && actions == null) {
            titleRow.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
            titleRow.add(new Tag("대표 메뉴", Tag.Tone.ACCENT, theme));
        }
        info.add(Box.createVerticalGlue());
        add(info, BorderLayout.CENTER);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        info.add(titleRow);
        if (item.signature() && actions != null) {
            var tag = new Tag("대표 메뉴", Tag.Tone.ACCENT, theme);
            tag.setAlignmentX(Component.LEFT_ALIGNMENT);
            info.add(tag);
        }
        item.description().ifPresent(d -> {
            JLabel desc = new JLabel();
            desc.putClientProperty("html.disable", Boolean.TRUE);
            desc.setText(d);
            desc.setFont(t.caption().font());
            desc.setForeground(p.text().muted());
            desc.setToolTipText("메뉴 설명 · " + d);
            desc.setAlignmentX(Component.LEFT_ALIGNMENT);
            info.add(Box.createVerticalStrut(3));
            info.add(desc);
        });
        info.add(Box.createVerticalGlue());

        JLabel price = new JLabel(item.priceLabel());
        price.setFont(t.subheading().font());
        price.setForeground(p.text().accent());
        if (actions == null) {
            add(price, BorderLayout.EAST);
        } else {
            var controls = new JPanel(new BorderLayout());
            controls.setOpaque(false);
            price.setHorizontalAlignment(JLabel.RIGHT);
            controls.add(price, BorderLayout.NORTH);
            controls.add(actions, BorderLayout.CENTER);
            add(controls, BorderLayout.EAST);
        }
        getAccessibleContext().setAccessibleName(item.name() + ", " + item.priceLabel() + (item.signature() ? ", 대표 메뉴" : ""));
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(super.getPreferredSize().width, HEIGHT);
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, HEIGHT);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.surface().panel(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }

    private final class Thumbnail extends JComponent {
        Thumbnail() {
            setPreferredSize(new Dimension(THUMB, THUMB));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                int y = (getHeight() - THUMB) / 2;
                Painting.control(g2, 0, y, THUMB, THUMB, AppMetrics.RADIUS_MD, p.surface().selected(), null, 0, null);
                AppIcons.icon(AppIcons.Glyph.UTENSILS, 24, p.text().accent()).paintIcon(this, g2, (THUMB - 24) / 2, y + (THUMB - 24) / 2);
            } finally {
                g2.dispose();
            }
        }
    }
}
