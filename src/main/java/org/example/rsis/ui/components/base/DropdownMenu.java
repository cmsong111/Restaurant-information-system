package org.example.rsis.ui.components.base;

import org.example.rsis.ui.components.Painting;
import org.example.rsis.ui.theme.AppMetrics;
import org.example.rsis.ui.theme.AppTheme;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.MenuElement;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.Window;
import java.awt.geom.RoundRectangle2D;
import java.util.Objects;

/**
 * Figma {@code Swing/ComboBox} Open 상태의 {@code PopupMenu}: 채우기 {@code surface/panel}, 테두리 {@code border/subtle},
 * 반경 10, 안쪽 여백 6, 옵션 높이 32·간격 2·반경 6, 그림자 {@code RSIS/Elevation/Dropdown}.
 * 선택된 옵션은 {@code surface/selected} + {@code text/accent}, 마우스·키보드로 가리킨 옵션은 {@code surface/subtle}.
 *
 * <p>둥근 모서리와 그림자를 그리려고 팝업 둘레에 투명 여백을 둔다. 팝업 컨테이너(경량 패널 또는 창)를 투명하게 바꾸며,
 * 창 투명도를 지원하지 않는 환경에서는 여백 없이 각진 팝업으로 그린다.
 */
public final class DropdownMenu extends JPopupMenu {

    /** 트리거 아래와 팝업 사이 간격(Figma Open 상태의 gap 6). */
    public static final int TRIGGER_GAP = 6;

    private final AppTheme theme;
    private final boolean translucent;
    private final int side;
    private final int top;
    private final int bottom;
    private int minimumWidth;
    private Option selectedOption;

    public DropdownMenu(AppTheme theme) {
        this(theme, supportsTranslucency());
    }

    /** {@code translucent}를 정해서 만든다(창 없이 그리는 미리보기에서 그림자를 보려고 true로 줄 때). */
    public DropdownMenu(AppTheme theme, boolean translucent) {
        this.theme = Objects.requireNonNull(theme);
        this.translucent = translucent;
        var shadow = theme.elevation().dropdown();
        int blur = shadow.blur() / 2;
        this.side = translucent ? blur : 0;
        this.top = translucent ? Math.max(0, blur - shadow.offsetY()) : 0;
        this.bottom = translucent ? blur + shadow.offsetY() : 0;
        int pad = AppMetrics.DROPDOWN_PADDING - AppMetrics.DROPDOWN_OPTION_GAP / 2;
        setBorder(BorderFactory.createEmptyBorder(top + pad, side + pad, bottom + pad, side + pad));
        setOpaque(false);
        setBackground(theme.palette().surface().panel());
        setLightWeightPopupEnabled(true);
    }

    /** 옵션 하나를 붙인다. {@code selected}면 강조하고, 열 때 키보드 선택 위치로 둔다. */
    public JMenuItem addOption(String label, boolean selected, Runnable onChoose) {
        Option option = new Option(label, selected);
        option.addActionListener(e -> onChoose.run());
        add(option);
        if (selected) {
            selectedOption = option;
        }
        return option;
    }

    /**
     * 트리거 아래에 연다. 팝업 본체의 왼쪽 위가 트리거 본체({@code bodyX}, {@code bodyBottom}) 아래 {@link #TRIGGER_GAP}에 오고,
     * 폭은 트리거 본체 폭({@code bodyWidth}) 이상이 된다.
     */
    public void showBelow(Component invoker, int bodyX, int bodyBottom, int bodyWidth) {
        minimumWidth = bodyWidth + 2 * side;
        show(invoker, bodyX - side, bodyBottom + TRIGGER_GAP - top);
    }

    @Override
    public void show(Component invoker, int x, int y) {
        super.show(invoker, x, y);
        makeContainerTransparent();
        if (selectedOption != null) {
            MenuSelectionManager.defaultManager().setSelectedPath(new MenuElement[] {this, selectedOption});
        }
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension d = super.getPreferredSize();
        return new Dimension(Math.max(d.width, minimumWidth), d.height);
    }

    static boolean supportsTranslucency() {
        try {
            GraphicsDevice device = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            return device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        } catch (UnsupportedOperationException e) { // HeadlessException 포함
            return false;
        }
    }

    /** 팝업을 담은 경량 패널 또는 창을 투명하게 해 모서리 바깥과 그림자 여백에 뒤 화면이 보이게 한다. */
    private void makeContainerTransparent() {
        if (translucent) {
            makeContainerTransparent(this);
        }
    }

    static void makeContainerTransparent(JPopupMenu popup) {
        Window window = SwingUtilities.getWindowAncestor(popup);
        Window owner = popup.getInvoker() == null ? null : SwingUtilities.getWindowAncestor(popup.getInvoker());
        if (window != null && window != owner) { // 프레임 밖으로 나가 별도 창(중량 팝업)이 된 경우
            window.setBackground(new Color(0, 0, 0, 0));
        }
        for (Container c = popup.getParent(); c != null && c != window; c = c.getParent()) {
            if (c instanceof JComponent jc) {
                jc.setOpaque(false);
            }
            if (window == owner) {
                break; // 경량 팝업은 이 패널 하나만 투명하게 하면 된다.
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        paintSurface(g, theme, translucent, side, top, bottom, getWidth(), getHeight());
    }

    static void paintSurface(Graphics g, AppTheme theme, boolean translucent,
                             int side, int top, int bottom, int width, int height) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            float x = side;
            float y = top;
            float w = width - 2f * side;
            float h = height - top - bottom;
            float arc = AppMetrics.RADIUS_MD * 2f;
            if (translucent) {
                var shadow = theme.elevation().dropdown();
                int layers = shadow.blur() / 2;
                int alpha = shadow.color().getAlpha();
                for (int i = layers; i >= 1; i--) {
                    // 바깥으로 갈수록 옅어지는 겹 사각형으로 블러 그림자를 흉내 낸다(본체 가장자리에서 겹친 합이 토큰 알파).
                    int a = Math.max(1, Math.round(alpha * (layers - i + 1) / (layers * (layers + 1) / 2f)));
                    g2.setColor(Painting.withAlpha(shadow.color(), Math.min(255, a)));
                    g2.fill(new RoundRectangle2D.Float(x - i, y + shadow.offsetY() - i, w + 2f * i, h + 2f * i, arc + 2f * i, arc + 2f * i));
                }
            }
            Painting.control(g2, x, y, w, h, AppMetrics.RADIUS_MD, p.surface().panel(), p.border().subtle(), 1f, null);
        } finally {
            g2.dispose();
        }
    }

    @Override
    protected void paintBorder(Graphics g) {
        // 테두리는 paintComponent에서 둥글게 그린다.
    }

    static void paintOption(Graphics g, AppTheme theme, String label, Font font,
                            int width, int height, boolean chosen, boolean hot, boolean enabled) {
        Graphics2D g2 = Painting.smooth(g);
        try {
            var p = theme.palette();
            int gap = AppMetrics.DROPDOWN_OPTION_GAP / 2;
            float h = height - 2f * gap;
            Color fill = chosen ? p.surface().selected() : hot ? p.surface().subtle() : null;
            if (fill != null) {
                Painting.control(g2, 0, gap, width, h, AppMetrics.RADIUS_SM, fill,
                        chosen && hot ? p.border().selected() : null, 1f, null);
            }
            g2.setFont(font);
            g2.setColor(!enabled ? p.text().muted() : chosen ? p.text().accent() : p.text().primary());
            FontMetrics fm = g2.getFontMetrics();
            int padding = AppMetrics.DROPDOWN_OPTION_PADDING_X;
            String text = Painting.ellipsize(label, fm, width - 2 * padding);
            g2.drawString(text, padding, gap + (h - fm.getHeight()) / 2f + fm.getAscent());
        } finally {
            g2.dispose();
        }
    }

    /** 옵션 한 줄: 높이 32(+위아래 간격 1씩), 좌우 여백 10, 반경 6. */
    private final class Option extends JMenuItem {

        private final boolean chosen;

        Option(String label, boolean chosen) {
            super(label);
            this.chosen = chosen;
            setOpaque(false);
            setBorderPainted(false);
            setFont(theme.type().body().font());
            int gap = AppMetrics.DROPDOWN_OPTION_GAP / 2;
            setBorder(BorderFactory.createEmptyBorder(gap, 0, gap, 0));
            if (chosen) {
                getAccessibleContext().setAccessibleDescription("선택됨");
            }
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            int gap = AppMetrics.DROPDOWN_OPTION_GAP / 2;
            return new Dimension(fm.stringWidth(getText()) + 2 * AppMetrics.DROPDOWN_OPTION_PADDING_X + AppMetrics.SPACE_LG,
                    AppMetrics.CONTROL_SMALL + 2 * gap);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            paintOption(g, theme, getText(), getFont(), getWidth(), getHeight(),
                    chosen, isArmed() || getModel().isRollover(), isEnabled());
        }
    }
}
