package org.example.rsis.ui.components;

import org.example.rsis.ui.theme.AppMetrics;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/** 커스텀 위젯 공통 그리기 도우미. */
public final class Painting {

    private Painting() {
    }

    /** 도형·글자 안티앨리어싱을 켠 복사본. 호출자가 {@code dispose()}한다. */
    public static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        // 글자 폭은 레이아웃(getFontMetrics)과 같은 정수 메트릭으로 그려야 미리 잡은 크기에서 잘리지 않는다.
        return g2;
    }

    /** 토큰 색에 투명도만 바꾼 색. 새 색 토큰을 만들지 않고 기존 역할 색을 겹칠 때 쓴다. */
    public static Color withAlpha(Color color, int alpha) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(), alpha);
    }

    /**
     * Figma 컨트롤 한 장: 포커스 링(선택) → 채우기 → 안쪽 정렬 테두리 순서로 그린다.
     *
     * @param x, y, w, h  컨트롤 본체 영역(포커스 링은 이 바깥 {@link AppMetrics#FOCUS_RING}만큼 그린다)
     * @param radius      Figma 모서리 반경(논리 px). 999는 알약 모양
     * @param fill        채우기. null이면 생략
     * @param stroke      테두리 색. null이면 생략
     * @param strokeWidth 테두리 두께(Figma INSIDE 정렬)
     * @param ring        포커스 링 색({@code RSIS/Focus/Ring}). null이면 생략
     */
    public static void control(Graphics2D g2, float x, float y, float w, float h, int radius,
                               Color fill, Color stroke, float strokeWidth, Color ring) {
        float arc = Math.min(radius * 2f, Math.min(w, h));
        if (ring != null) {
            float r = AppMetrics.FOCUS_RING;
            g2.setColor(ring);
            g2.fill(new RoundRectangle2D.Float(x - r, y - r, w + 2 * r, h + 2 * r, arc + 2 * r, arc + 2 * r));
        }
        if (fill != null) {
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(x, y, w, h, arc, arc));
        }
        if (stroke != null && strokeWidth > 0) {
            float half = strokeWidth / 2f;
            g2.setColor(stroke);
            g2.setStroke(new BasicStroke(strokeWidth));
            g2.draw(new RoundRectangle2D.Float(x + half, y + half, w - strokeWidth, h - strokeWidth,
                    Math.max(0, arc - strokeWidth), Math.max(0, arc - strokeWidth)));
        }
    }

    /** 폭을 넘으면 말줄임표로 줄인 문자열. */
    public static String ellipsize(String text, FontMetrics fm, int maxWidth) {
        if (text == null || fm.stringWidth(text) <= maxWidth) {
            return text == null ? "" : text;
        }
        String ellipsis = "…";
        int limit = maxWidth - fm.stringWidth(ellipsis);
        int end = text.length();
        while (end > 0 && fm.stringWidth(text.substring(0, end)) > limit) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    /** 키보드로 포커스가 들어온 상태인지(마우스 클릭 직후에도 Swing은 포커스를 주므로 링 표시는 이 값을 쓴다). */
    public static boolean hasKeyboardFocus(JComponent c) {
        return c.isFocusOwner() && c.isEnabled();
    }
}
