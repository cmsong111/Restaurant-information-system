package org.example.rsis.ui.theme;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.view.ViewBox;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JAR에 포함된 Lucide SVG({@code /icons/lucide})를 테마 색·크기로 그리는 {@link Icon}.
 *
 * <p>SVG 원문은 {@link #load()}에서 한 번 읽어 메모리에 둔다(시작 스레드). 이후 {@link #icon}은 메모리 원문의
 * {@code currentColor}를 지정 색으로, 선 두께를 Figma 아이콘과 같은 1.65(24px 기준)로 바꿔 파싱한 문서를 캐시해 쓴다.
 * 아이콘만 있는 버튼에는 호출자가 접근 가능한 이름을 지정한다.
 */
public final class AppIcons {

    public enum Glyph {
        SEARCH("search"),
        CHEVRON_DOWN("chevron-down"),
        CHEVRON_RIGHT("chevron-right"),
        STORE("store"),
        REFRESH("refresh-cw"),
        ALERT("circle-exclamation-point"),
        MAP_PIN("map-pin"),
        ARROW_LEFT("arrow-left"),
        ARROW_RIGHT("arrow-right"),
        CLOSE("x"),
        UTENSILS("utensils"),
        COPY("copy"),
        EXTERNAL_LINK("external-link"),
        EYE("eye", "/icons/auth/");

        private final String file;
        private final String directory;

        Glyph(String file) {
            this(file, "/icons/lucide/");
        }

        Glyph(String file, String directory) {
            this.file = file;
            this.directory = directory;
        }
    }

    /** Figma 아이콘 선 두께(22px에 1.5125, 20px에 1.375, 16px에 1.1)를 24px viewBox로 환산한 값. */
    static final String STROKE_WIDTH = "1.65";

    private static volatile Map<Glyph, String> sources;
    private static final Map<String, SVGDocument> DOCUMENTS = new ConcurrentHashMap<>();

    private AppIcons() {
    }

    /** 모든 아이콘 원문을 읽는다. 첫 화면을 만들기 전에 EDT 밖에서 한 번 호출한다. */
    public static void load() {
        Map<Glyph, String> loaded = new EnumMap<>(Glyph.class);
        for (Glyph glyph : Glyph.values()) {
            try (InputStream in = AppIcons.class.getResourceAsStream(glyph.directory + glyph.file + ".svg")) {
                Objects.requireNonNull(in, () -> "아이콘 리소스가 없습니다: " + glyph.file);
                loaded.put(glyph, new String(in.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                throw new IllegalStateException("아이콘을 읽을 수 없습니다: " + glyph.file, e);
            }
        }
        sources = loaded;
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
        Map<Glyph, String> loaded = sources;
        if (loaded == null) {
            throw new IllegalStateException("AppIcons.load()를 먼저 호출해야 합니다");
        }
        String svg = loaded.get(glyph)
                .replace("currentColor", hex)
                .replace("stroke-width=\"2\"", "stroke-width=\"" + STROKE_WIDTH + "\"");
        if (glyph == Glyph.EYE) {
            svg = svg.replace("#505E55", hex);
        }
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
