package org.example.rsis.ui.theme;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;
import io.github.sgruendel.lucide.jte.LucideIcons;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * {@code lucide-jte}가 생성한 Lucide SVG를 테마 색·크기로 그리는 {@link Icon}.
 *
 * <p>{@link #icon}은 {@link LucideIcons} 팩토리에서 지정 색의 SVG 원문을 생성하고, 선 두께를
 * Figma 아이콘과 같은 1.65(24px 기준)로 맞춘 뒤 {@code jsvg}로 파싱한 문서를 캐시해 쓴다.
 * 아이콘만 있는 버튼에는 호출자가 접근 가능한 이름을 지정한다.
 */
public final class AppIcons {

    public enum Glyph {
        SEARCH(LucideIcons::lucideSearch),
        CHEVRON_DOWN(LucideIcons::lucideChevronDown),
        CHEVRON_RIGHT(LucideIcons::lucideChevronRight),
        STORE(LucideIcons::lucideStore),
        REFRESH(LucideIcons::lucideRefreshCw),
        ALERT(LucideIcons::lucideCircleAlert),
        MAP_PIN(LucideIcons::lucideMapPin),
        ARROW_LEFT(LucideIcons::lucideArrowLeft),
        ARROW_RIGHT(LucideIcons::lucideArrowRight),
        CLOSE(LucideIcons::lucideX),
        UTENSILS(LucideIcons::lucideUtensils),
        COPY(LucideIcons::lucideCopy),
        EXTERNAL_LINK(LucideIcons::lucideExternalLink),
        EYE(LucideIcons::lucideEye);

        private final Supplier<io.github.sgruendel.lucide.jte.Icon> factory;

        Glyph(Supplier<io.github.sgruendel.lucide.jte.Icon> factory) {
            this.factory = factory;
        }
    }

    /** Figma 아이콘 선 두께(22px에 1.5125, 20px에 1.375, 16px에 1.1)를 24px viewBox로 환산한 값. */
    static final String STROKE_WIDTH = "1.65";

    private static final Map<String, SVGDocument> DOCUMENTS = new ConcurrentHashMap<>();

    private AppIcons() {
    }

    /**
     * 아이콘 모듈을 초기화한다.
     *
     * <p>{@code lucide-jte} 전환 이후에는 파일 리소스를 미리 읽지 않아도 되지만, 기존 부트스트랩·테스트
     * 호출 호환을 위해 메서드를 유지한다.
     */
    public static void load() {
        // lucide-jte는 클래스패스 템플릿으로 SVG를 생성하므로 별도 파일 사전 로드가 필요 없다.
    }

    /** {@code size}×{@code size} 논리 픽셀, {@code color} 선 색의 아이콘. */
    public static Icon icon(Glyph glyph, int size, Color color) {
        return new SvgIcon(document(glyph, color), size);
    }

    static SVGDocument document(Glyph glyph, Color color) {
        String hex = String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
        return DOCUMENTS.computeIfAbsent(glyph + hex, key -> parse(glyph, hex));
    }

    private static SVGDocument parse(Glyph glyph, String hex) {
        String svg = glyph.factory.get()
                .size(24)
                .color(hex)
                .render()
                .replace("stroke-width=\"2\"", "stroke-width=\"" + STROKE_WIDTH + "\"");
        SVGDocument doc = new SVGLoader().load(
                new ByteArrayInputStream(svg.getBytes(StandardCharsets.UTF_8)), null, LoaderContext.createDefault());
        if (doc == null) {
            throw new IllegalStateException("SVG를 해석할 수 없습니다: " + glyph);
        }
        return doc;
    }

    private record SvgIcon(SVGDocument document, int size) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                document.render(c, g2, new ViewBox(x, y, size, size));
            } finally {
                g2.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }
    }
}
