package org.example.rsis.ui.components.widget;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.util.Locale;

/** 마우스와 키보드로 선택하는 1~5점 별점 입력. */
public final class RatingPicker extends JPanel {
    private static final int STAR_SIZE = AppMetrics.SPACE_LG;
    private final AppTheme theme;
    private final JLabel score = new JLabel("별점을 선택해 주세요");
    private final JRadioButton[] options = new JRadioButton[5];
    private int rating;

    public RatingPicker(AppTheme theme) {
        super(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_XS, 0));
        this.theme = theme;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(AppMetrics.SPACE_XS, AppMetrics.SPACE_SM,
                AppMetrics.SPACE_XS, AppMetrics.SPACE_SM));
        getAccessibleContext().setAccessibleName("별점");
        ButtonGroup group = new ButtonGroup();
        for (int i = 0; i < options.length; i++) {
            int points = i + 1;
            var option = new Star(points);
            options[i] = option;
            group.add(option);
            add(option);
            option.addItemListener(event -> {
                if (option.isSelected()) {
                    int previous = rating;
                    rating = points;
                    score.setText(String.format(Locale.ROOT, "%.1f / 5.0", (double) rating));
                    firePropertyChange("rating", previous, rating);
                    repaint();
                }
            });
        }
        score.setFont(theme.type().label().font());
        score.setForeground(theme.palette().text().primary());
        add(score);
    }

    public int rating() {
        return rating;
    }

    public void select(int rating) {
        options[rating - 1].setSelected(true);
    }

    public void setInputEnabled(boolean enabled) {
        for (JRadioButton option : options) {
            option.setEnabled(enabled);
        }
    }

    public void focusFirstOption() {
        options[0].requestFocusInWindow();
    }

    @Override protected void paintComponent(Graphics graphics) {
        var g = Painting.smooth(graphics);
        try {
            var palette = theme.palette();
            Painting.control(g, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD,
                    palette.surface().panel(), palette.border().control(), 1f, null);
        } finally {
            g.dispose();
        }
    }

    private final class Star extends JRadioButton {
        private final int points;

        Star(int points) {
            this.points = points;
            setOpaque(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setToolTipText(points + "점");
            getAccessibleContext().setAccessibleName(points + "점");
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(STAR_SIZE + AppMetrics.SPACE_XS, AppMetrics.CONTROL_SMALL);
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = Painting.smooth(graphics);
            try {
                var p = theme.palette();
                if (isFocusOwner()) {
                    Painting.control(g, 1, AppMetrics.SPACE_XS, getWidth() - 2f, getHeight() - 2f * AppMetrics.SPACE_XS,
                            AppMetrics.RADIUS_MD, null, p.border().focus(), 1f, null);
                }
                var star = RatingStars.star((getWidth() - STAR_SIZE) / 2.0, (getHeight() - STAR_SIZE) / 2.0, STAR_SIZE);
                if (points <= rating) {
                    g.setColor(p.rating().star());
                    g.fill(star);
                } else {
                    g.setColor(p.text().secondary());
                }
                g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(star);
            } finally {
                g.dispose();
            }
        }
    }
}
