package org.example.rsis.ui.components.widget;

import org.example.rsis.domain.review.Review;
import org.example.rsis.ui.components.Painting;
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
import java.awt.FontMetrics;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Figma {@code Widget/ReviewCard} (Permission=Viewer): 여백 16·18, 간격 10, 반경 10, {@code surface/panel} + {@code border/subtle}.
 * 머리말: 28px 아바타(첫 글자) · 작성자(Label) | 별 16px + 점수. 아래 줄에 날짜와 탈퇴 태그를 표시한다.
 * 작성자가 탈퇴했으면 "탈퇴한 사용자"와 "탈퇴 회원 · 리뷰 보존" 태그를 표시한다.
 */
public final class ReviewCard extends JPanel {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy.MM.dd", Locale.KOREA)
            .withZone(ZoneId.of("Asia/Seoul"));
    static final int AVATAR = 28;

    private final AppTheme theme;

    public ReviewCard(Review review, AppTheme theme) {
        this(review, theme, review.displayAuthor(), null);
    }

    public ReviewCard(Review review, AppTheme theme, String header, JComponent actions) {
        this(review, theme, header, actions, false);
    }

    public static ReviewCard forModerator(Review review, AppTheme theme, JComponent delete) {
        return new ReviewCard(review, theme, review.displayAuthor(), delete, true);
    }

    private ReviewCard(Review review, AppTheme theme, String header, JComponent actions, boolean moderator) {
        this.theme = theme;
        boolean hasActions = actions != null;
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        int verticalPadding = hasActions ? AppMetrics.SPACE_MD : AppMetrics.SPACE_LG;
        setBorder(BorderFactory.createEmptyBorder(verticalPadding, 18, verticalPadding, 18));
        var p = theme.palette();
        var t = theme.type();

        JPanel top = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        top.setOpaque(false);
        JPanel author = new JPanel(new BorderLayout(AppMetrics.SPACE_SM, 0));
        author.setOpaque(false);
        author.add(new Avatar(review.authorInitial(), review.authorWithdrawn()), BorderLayout.WEST);
        JLabel name = plainLabel(header);
        name.setToolTipText("리뷰 작성자 · " + header);
        name.setFont(t.label().font());
        name.setForeground(review.authorWithdrawn() ? p.text().secondary() : p.text().primary());
        top.add(author, BorderLayout.CENTER);
        author.add(name, BorderLayout.CENTER);
        JLabel date = new JLabel(DATE.format(review.createdAt()));
        date.setFont(t.caption().font());
        date.setForeground(p.text().muted());
        if (hasActions && !moderator) {
            author.add(date, BorderLayout.EAST);
        }
        RatingStars stars = new RatingStars(hasActions ? RatingStars.Style.PLAIN : RatingStars.Style.WITH_LABEL,
                16, 2, theme);
        stars.setRating(review.rating(), review.rating() + ".0");
        JPanel starWrap = new JPanel(new BorderLayout());
        starWrap.setOpaque(false);
        starWrap.add(stars, BorderLayout.CENTER);
        if (hasActions) {
            var controls = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            controls.setOpaque(false);
            controls.add(actions);
            starWrap.add(controls, BorderLayout.EAST);
        }
        top.add(starWrap, BorderLayout.EAST);
        add(aligned(top));

        if (!hasActions || moderator) {
            JPanel metadata = new JPanel();
            metadata.setOpaque(false);
            metadata.setLayout(new BoxLayout(metadata, BoxLayout.X_AXIS));
            metadata.add(Box.createHorizontalStrut(AVATAR + AppMetrics.SPACE_SM));
            metadata.add(date);
            if (review.authorWithdrawn()) {
                metadata.add(Box.createHorizontalStrut(AppMetrics.SPACE_SM));
                metadata.add(new Tag("탈퇴 회원 · 리뷰 보존", Tag.Tone.NEUTRAL, theme));
            }
            add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
            add(aligned(metadata));
        }

        add(Box.createVerticalStrut(10));
        JLabel title = plainLabel(review.title());
        title.setFont(t.subheading().font());
        title.setForeground(p.text().primary());
        add(aligned(title));

        add(Box.createVerticalStrut(AppMetrics.NAV_GAP));
        WrappedLabel body = new WrappedLabel().followWidth();
        body.putClientProperty("html.disable", Boolean.TRUE);
        body.setText(review.body());
        body.setFont(t.body().font());
        body.setLineHeight(t.body().lineHeight());
        body.setForeground(p.text().secondary());
        add(aligned(body));

        String accessibleHeader = hasActions && !moderator ? header : header + " 리뷰";
        getAccessibleContext().setAccessibleName(accessibleHeader + ", 별점 " + review.rating() + "점: " + review.title());
    }

    private static JLabel plainLabel(String text) {
        var label = new JLabel();
        label.putClientProperty("html.disable", Boolean.TRUE);
        label.setText(text);
        return label;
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
            Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.surface().panel(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }

    private final class Avatar extends JComponent {
        private final String initial;
        private final boolean withdrawn;

        Avatar(String initial, boolean withdrawn) {
            this.initial = initial;
            this.withdrawn = withdrawn;
            Dimension d = new Dimension(AVATAR, AVATAR);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                Painting.control(g2, 0, 0, AVATAR, AVATAR, AppMetrics.RADIUS_PILL,
                        withdrawn ? p.surface().subtle() : p.surface().selected(), null, 0, null);
                g2.setFont(theme.type().caption().font());
                g2.setColor(withdrawn ? p.text().muted() : p.text().accent());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(initial, (AVATAR - fm.stringWidth(initial)) / 2f, (AVATAR - fm.getHeight()) / 2f + fm.getAscent());
            } finally {
                g2.dispose();
            }
        }
    }
}
