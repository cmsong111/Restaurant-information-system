package org.example.rsis.ui.components.widget;

import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.StoreRecommendation;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.base.Tag;
import org.example.rsis.ui.components.base.WrappedLabel;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;
import org.example.rsis.ui.theme.ThemeAware;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.function.LongConsumer;

/** Figma RandomRecommendCard의 결과와 두 가지 동작. */
public final class RecommendationCard extends JPanel implements ThemeAware {
    private final Tag today;
    private final JLabel category = new JLabel();
    private final WrappedLabel name = new WrappedLabel().followWidth();
    private final WrappedLabel description = new WrappedLabel().followWidth();
    private final RsisButton detail;
    private final RsisButton reroll;
    private AppTheme theme;
    private long storeId;

    public RecommendationCard(AppTheme theme, LongConsumer onDetail, Runnable onReroll) {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setOpaque(false);
        int pad = CardPanel.PADDING;
        setBorder(javax.swing.BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        today = new Tag("오늘의 추천 음식점", Tag.Tone.PRIMARY, theme);
        detail = new RsisButton("상세 보기", RsisButton.Tone.PRIMARY, theme);
        reroll = new RsisButton("다시 추천받기", RsisButton.Tone.SECONDARY, theme);
        detail.addActionListener(event -> onDetail.accept(storeId));
        reroll.addActionListener(event -> onReroll.run());

        JPanel top = new JPanel(new BorderLayout(AppMetrics.SPACE_MD, 0));
        top.setOpaque(false);
        category.setHorizontalAlignment(JLabel.RIGHT);
        top.add(today, BorderLayout.WEST);
        top.add(category, BorderLayout.CENTER);
        JPanel actions = new JPanel();
        actions.setOpaque(false);
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        actions.add(detail);
        actions.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
        actions.add(reroll);
        actions.add(Box.createHorizontalGlue());
        addLine(top);
        add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        addLine(name);
        add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        addLine(description);
        add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        addLine(actions);
        applyTheme(theme);
    }

    public void showRecommendation(StoreRecommendation recommendation, boolean enabled) {
        var store = recommendation.store();
        storeId = store.id();
        var info = new ArrayList<String>();
        store.district().ifPresent(district -> info.add(district.label()));
        info.add(store.category().label());
        store.certifications().stream().sorted().map(Certification::label).forEach(info::add);
        category.setText(String.join(" · ", info));
        category.setToolTipText(category.getText());
        name.setText(store.name());
        String address = store.roadAddress();
        String location = address == null || address.isBlank() ? "주소 정보 없음" : address;
        description.setText(location + recommendation.representativeMenu().map(menu -> " · 대표 메뉴: " + menu).orElse(""));
        detail.setEnabled(enabled);
        reroll.setEnabled(enabled);
        getAccessibleContext().setAccessibleName("오늘의 추천: " + store.name());
    }

    private void addLine(JComponent item) {
        item.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(item);
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        var g = Painting.smooth(graphics);
        try {
            var palette = theme.palette();
            Painting.control(g, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_LG,
                    palette.surface().selected(), palette.border().selected(), 1f, null);
        } finally {
            g.dispose();
        }
    }

    @Override
    public void applyTheme(AppTheme theme) {
        this.theme = theme;
        var palette = theme.palette();
        today.applyTheme(theme);
        category.setFont(theme.type().caption().font());
        category.setForeground(palette.text().accent());
        name.setFont(theme.type().heading().font());
        name.setLineHeight(theme.type().heading().lineHeight());
        name.setForeground(palette.text().primary());
        description.setFont(theme.type().body().font());
        description.setLineHeight(theme.type().body().lineHeight());
        description.setForeground(palette.text().secondary());
        detail.applyTheme(theme);
        reroll.applyTheme(theme);
        repaint();
    }
}
