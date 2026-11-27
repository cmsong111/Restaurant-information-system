package org.example.rsis.ui.theme;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link AppPalette}가 Figma {@code RSIS · Semantic} 스냅샷(rsis-semantic-colors.tsv)과 37색 전부 같은지 검사한다.
 * Figma 이름 {@code color/<group>/<kebab-name>}을 {@code palette.<group>().<camelName>()}으로 찾는다
 * ({@code overlay/scrim}은 {@code overlayScrim()}).
 */
class AppPaletteFigmaSyncTest {

    record Row(String name, String light, String dark) { }

    @Test
    void everySemanticColorMatchesFigmaSnapshot() throws Exception {
        List<Row> rows = snapshot();
        assertEquals(37, rows.size(), "Figma RSIS · Semantic은 37개 변수");

        List<String> mismatches = new ArrayList<>();
        for (Row row : rows) {
            compare(row.name(), "Light", AppPalette.LIGHT, row.light(), mismatches);
            compare(row.name(), "Dark", AppPalette.DARK, row.dark(), mismatches);
        }
        assertTrue(mismatches.isEmpty(), "Figma와 다른 색:\n" + String.join("\n", mismatches));
    }

    private static void compare(String name, String mode, AppPalette palette, String expectedHex, List<String> mismatches)
            throws Exception {
        Color actual = resolve(palette, name);
        String actualHex = toHex(actual);
        if (!actualHex.equalsIgnoreCase(expectedHex)) {
            mismatches.add(name + " [" + mode + "] figma=" + expectedHex + " code=" + actualHex);
        }
    }

    static Color resolve(AppPalette palette, String figmaName) throws Exception {
        String[] parts = figmaName.split("/");
        if (parts.length != 3 || !parts[0].equals("color")) {
            throw new IllegalArgumentException("알 수 없는 변수 이름: " + figmaName);
        }
        if (parts[1].equals("overlay")) {
            return (Color) AppPalette.class.getMethod("overlay" + capitalize(camel(parts[2]))).invoke(palette);
        }
        Object group = AppPalette.class.getMethod(parts[1]).invoke(palette);
        Method item = group.getClass().getMethod(camel(parts[2]));
        return (Color) Objects.requireNonNull(item.invoke(group), figmaName);
    }

    private static String camel(String kebab) {
        StringBuilder out = new StringBuilder();
        boolean upper = false;
        for (char ch : kebab.toCharArray()) {
            if (ch == '-') {
                upper = true;
            } else {
                out.append(upper ? Character.toUpperCase(ch) : ch);
                upper = false;
            }
        }
        return out.toString();
    }

    private static String capitalize(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String toHex(Color c) {
        String rgb = String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
        return c.getAlpha() == 255 ? rgb : rgb + String.format("%02x", c.getAlpha());
    }

    private static List<Row> snapshot() throws IOException {
        List<Row> rows = new ArrayList<>();
        try (var in = AppPaletteFigmaSyncTest.class.getResourceAsStream("/design/rsis-semantic-colors.tsv");
             var reader = new BufferedReader(new InputStreamReader(Objects.requireNonNull(in), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] cols = line.split("\t");
                rows.add(new Row(cols[0].strip(), cols[1].strip(), cols[2].strip()));
            }
        }
        return rows;
    }
}
