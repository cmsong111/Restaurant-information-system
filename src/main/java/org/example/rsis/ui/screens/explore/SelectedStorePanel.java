package org.example.rsis.ui.screens.explore;

import org.example.rsis.domain.store.Certification;
import org.example.rsis.domain.store.StoreSummary;
import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.components.base.Badge;
import org.example.rsis.ui.components.base.CardPanel;
import org.example.rsis.ui.components.base.RsisButton;
import org.example.rsis.ui.components.widget.StatePanel;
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
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Figma 01 오른쪽 "선택한 음식점" 카드: 인증 배지, 이름(Title), 업종·구, 주소·데이터 출처, 위치(지도 자리), 상세·카카오맵 버튼.
 * 카카오 지도는 2-F에서 이 자리에 넣는다.
 */
final class SelectedStorePanel extends CardPanel {

    /** Figma 29: 상세 카드 최소 폭 420. */
    static final int MIN_WIDTH = 420;

    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final StatePanel empty;
    private final JPanel badges = new JPanel(new FlowLayout(FlowLayout.LEFT, AppMetrics.SPACE_SM, 0));
    private final JLabel name = new JLabel();
    private final JLabel meta = new JLabel();
    private final JLabel addressLabel = new JLabel("주소");
    private final JLabel address = new JLabel();
    private final JLabel sourceLabel = new JLabel("데이터 출처");
    private final JLabel source = new JLabel();
    private final JLabel locationTitle = new JLabel("위치");
    private final MapPlaceholder map = new MapPlaceholder();
    private final RsisButton openDetail;
    private final RsisButton openKakao;
    private AppTheme theme;
    private Optional<StoreSummary> shown = Optional.empty();

    SelectedStorePanel(AppTheme theme, Consumer<StoreSummary> onOpenDetail, Consumer<StoreSummary> onOpenKakao) {
        super(new BorderLayout(), theme);
        this.theme = theme;
        setMinimumSize(new Dimension(MIN_WIDTH, 0));
        content.setOpaque(false);

        empty = new StatePanel(theme);
        empty.show(StatePanel.Kind.EMPTY, "음식점을 선택하세요", "왼쪽 목록에서 음식점을 고르면 주소와 데이터 출처가 여기에 표시됩니다.", null, null);
        JPanel emptyWrap = new JPanel(new BorderLayout());
        emptyWrap.setOpaque(false);
        emptyWrap.add(empty, BorderLayout.NORTH);

        openDetail = new RsisButton("상세 · 메뉴 · 리뷰 →", RsisButton.Tone.PRIMARY, theme);
        openKakao = new RsisButton("카카오맵 열기", RsisButton.Tone.SECONDARY, theme);
        openDetail.addActionListener(e -> shown.ifPresent(onOpenDetail));
        openKakao.addActionListener(e -> shown.ifPresent(onOpenKakao));

        content.add(emptyWrap, "empty");
        content.add(details(), "details");
        add(content, BorderLayout.CENTER);
        applyTheme(theme);
        show(Optional.empty());
    }

    void show(Optional<StoreSummary> store) {
        boolean same = store.equals(shown);
        shown = store;
        if (store.isEmpty()) {
            cards.show(content, "empty");
            return;
        }
        if (same && isShowing()) {
            return;
        }
        StoreSummary s = store.get();
        badges.removeAll();
        List<Certification> certs = new ArrayList<>(s.certifications());
        certs.sort(null);
        for (Certification c : certs) {
            badges.add(Badge.forCertification(c, theme));
        }
        name.setText(s.name());
        name.setToolTipText(s.name());
        meta.setText(s.category().label() + "  ·  " + s.district().map(d -> d.label()).orElse("구·군 미상"));
        address.setText(s.roadAddress() == null ? "주소 정보 없음" : "부산광역시 " + s.roadAddress());
        address.setToolTipText(address.getText());
        source.setText(sourceText(s));
        map.coordinates = s.coordinates().map(p -> "위도 " + p.latitude().toPlainString() + " · 경도 " + p.longitude().toPlainString())
                .orElse("좌표 정보가 없어 지도를 표시할 수 없습니다");
        openKakao.setEnabled(s.coordinates().isPresent());
        getAccessibleContext().setAccessibleName("선택한 음식점: " + s.name());
        cards.show(content, "details");
        revalidate();
        repaint();
    }

    static String sourceText(StoreSummary s) {
        List<String> parts = new ArrayList<>();
        if (s.certifications().contains(Certification.BUSAN_FOOD)) {
            parts.add("부산맛집정보");
        }
        if (s.certifications().contains(Certification.EXEMPLARY)) {
            parts.add("구·군 모범음식점");
        }
        return parts.isEmpty() ? "관리자 직접 등록" : "공공데이터포털 · " + String.join(" · ", parts);
    }

    private JComponent details() {
        JPanel panel = new JPanel(new BorderLayout(0, AppMetrics.SPACE_LG));
        panel.setOpaque(false);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        badges.setOpaque(false);
        for (JComponent c : new JComponent[]{badges, name, meta}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        top.add(badges);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_MD));
        top.add(name);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_XS));
        top.add(meta);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        Divider divider = new Divider();
        divider.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(divider);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));

        JPanel info = new JPanel(new GridBagLayout());
        info.setOpaque(false);
        info.setAlignmentX(Component.LEFT_ALIGNMENT);
        addRow(info, 0, addressLabel, address);
        addRow(info, 1, sourceLabel, source);
        top.add(info);
        top.add(Box.createVerticalStrut(AppMetrics.SPACE_LG));
        locationTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(locationTitle);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, AppMetrics.SPACE_SM, 0));
        buttons.setOpaque(false);
        buttons.add(openDetail);
        buttons.add(openKakao);

        panel.add(top, BorderLayout.NORTH);
        panel.add(map, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private static void addRow(JPanel panel, int row, JLabel label, JLabel value) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 0, AppMetrics.SPACE_SM, AppMetrics.SPACE_XL);
        panel.add(label, c);
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, AppMetrics.SPACE_SM, 0);
        panel.add(value, c);
    }

    @Override
    public void applyTheme(AppTheme theme) {
        super.applyTheme(theme);
        this.theme = theme;
        var p = theme.palette();
        var t = theme.type();
        name.setFont(t.title().font());
        name.setForeground(p.text().primary());
        meta.setFont(t.body().font());
        meta.setForeground(p.text().secondary());
        for (JLabel l : new JLabel[]{addressLabel, sourceLabel}) {
            l.setFont(t.label().font());
            l.setForeground(p.text().secondary());
        }
        for (JLabel l : new JLabel[]{address, source}) {
            l.setFont(t.body().font());
            l.setForeground(p.text().primary());
        }
        locationTitle.setFont(t.subheading().font());
        locationTitle.setForeground(p.text().primary());
        empty.applyTheme(theme);
        openDetail.applyTheme(theme);
        openKakao.applyTheme(theme);
        repaint();
    }

    private final class Divider extends JComponent {
        Divider() {
            setPreferredSize(new Dimension(1, 1));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(theme.palette().border().subtle());
            g.fillRect(0, 0, getWidth(), 1);
        }
    }

    /** Figma "Kakao map preview" 자리: {@code map/land} 바탕, 핀 아이콘과 안내. 2-F에서 실제 지도로 바꾼다. */
    private final class MapPlaceholder extends JComponent {
        private String coordinates = "";

        MapPlaceholder() {
            setPreferredSize(new Dimension(400, 180));
            setMinimumSize(new Dimension(200, 180));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Painting.smooth(g);
            try {
                var p = theme.palette();
                Painting.control(g2, 0, 0, getWidth(), getHeight(), AppMetrics.RADIUS_MD, p.map().land(), p.border().subtle(), 1f, null);
                int cx = getWidth() / 2;
                int cy = getHeight() / 2;
                AppIcons.icon(AppIcons.Glyph.MAP_PIN, 24, p.text().accent()).paintIcon(this, g2, cx - 12, cy - 30);
                g2.setFont(theme.type().label().font());
                g2.setColor(p.text().secondary());
                drawCentered(g2, "카카오 지도는 다음 단계에서 연결됩니다", cy + 12);
                g2.setFont(theme.type().caption().font());
                g2.setColor(p.text().muted());
                drawCentered(g2, coordinates, cy + 32);
            } finally {
                g2.dispose();
            }
        }

        private void drawCentered(Graphics2D g2, String text, int baseline) {
            int w = g2.getFontMetrics().stringWidth(text);
            g2.drawString(text, (getWidth() - w) / 2, baseline);
        }
    }
}
