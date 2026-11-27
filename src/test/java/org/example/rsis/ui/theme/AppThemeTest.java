package org.example.rsis.ui.theme;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.example.rsis.domain.settings.ThemeMode;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppThemeTest {

    /** Figma RSIS · Semantic 컬렉션은 37개 색상 변수를 갖는다. */
    @Test
    void palettesCarryAllThirtySevenSemanticColors() throws Exception {
        assertEquals(37, colors(AppPalette.LIGHT).size());
        assertEquals(37, colors(AppPalette.DARK).size());
    }

    @Test
    void paletteValuesMatchFigmaSamples() {
        assertEquals(new Color(0xf4, 0xf6, 0xf2), AppPalette.LIGHT.surface().canvas());
        assertEquals(new Color(0x17, 0x63, 0x46), AppPalette.LIGHT.action().primary());
        assertEquals(new Color(0x10, 0x19, 0x15), AppPalette.DARK.surface().canvas());
        assertEquals(new Color(0x4a, 0xc9, 0x91), AppPalette.DARK.text().accent());
        assertNotEquals(AppPalette.DARK.surface().canvas(), AppPalette.DARK.surface().inverse(),
                "다크 모드에서도 사이드바와 본문 배경이 구분되어야 한다");
        assertEquals(0x6b, AppPalette.LIGHT.overlayScrim().getAlpha());
        assertNotEquals(AppPalette.LIGHT.surface().panel(), AppPalette.DARK.surface().panel());
    }

    @Test
    void bundledPretendardLoadsAllWeights() {
        AppFonts fonts = AppFonts.load();
        for (var font : List.of(fonts.regular(), fonts.medium(), fonts.semiBold(), fonts.bold())) {
            assertTrue(font.getFamily().startsWith("Pretendard"), font.getFontName());
            assertTrue(font.canDisplayUpTo("음식점 정보 시스템") < 0, "한글을 표시할 수 있어야 한다");
        }

        AppTypography type = AppTypography.from(fonts);
        assertEquals(36f, type.display().font().getSize2D());
        assertEquals(44, type.display().lineHeight());
        assertEquals(14f, type.body().font().getSize2D());
        assertEquals(22, type.body().lineHeight());
        assertEquals(12f, type.caption().font().getSize2D());
    }

    @Test
    void themeModeResolvesSystemFromOs() {
        assertEquals(ResolvedTheme.DARK, ThemeMode.SYSTEM.resolve(ResolvedTheme.DARK));
        assertEquals(ResolvedTheme.LIGHT, ThemeMode.LIGHT.resolve(ResolvedTheme.DARK));
        assertEquals(ThemeMode.DARK, ThemeMode.parse(" dark "));
        assertEquals(ThemeMode.SYSTEM, ThemeMode.parse("unknown"));
        assertEquals(ThemeMode.SYSTEM, ThemeMode.parse(null));
    }

    @Test
    void themeSelectsPaletteByMode() {
        AppTypography type = AppTypography.from(AppFonts.load());
        assertEquals(AppPalette.DARK, AppTheme.of(ResolvedTheme.DARK, type).palette());
        AppTheme light = AppTheme.of(ResolvedTheme.LIGHT, type);
        assertEquals(AppPalette.LIGHT, light.palette());
        assertEquals(0x3d, light.focusRing().getAlpha());
    }

    private static List<Color> colors(Record record) throws Exception {
        List<Color> result = new ArrayList<>();
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            Object value = component.getAccessor().invoke(record);
            assertNotNull(value, component.getName());
            if (value instanceof Color color) {
                result.add(color);
            } else if (value instanceof Record nested) {
                result.addAll(colors(nested));
            }
        }
        return result;
    }
}
