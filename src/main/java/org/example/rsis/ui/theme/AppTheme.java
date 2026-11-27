package org.example.rsis.ui.theme;

import org.example.rsis.domain.settings.ResolvedTheme;

import java.awt.Color;

/**
 * 현재 적용 중인 테마. 화면·위젯은 색상·서체·그림자를 이 값에서만 가져온다.
 *
 * @param elevation Figma Effect Style {@code RSIS/Elevation/*}
 * @param focusRing Figma Effect Style {@code RSIS/Focus/Ring} (색상, 두께는 {@link AppMetrics#FOCUS_RING})
 */
public record AppTheme(
        ResolvedTheme mode,
        AppPalette palette,
        AppTypography type,
        Elevation elevation,
        Color focusRing) {

    /** 그림자 한 단계: 세로 오프셋, 흐림 반경, 색(알파 포함). */
    public record Shadow(int offsetY, int blur, Color color) { }

    public record Elevation(Shadow card, Shadow dropdown, Shadow dialog) { }

    public static AppTheme of(ResolvedTheme mode, AppTypography type) {
        AppPalette palette = mode == ResolvedTheme.DARK ? AppPalette.DARK : AppPalette.LIGHT;
        Elevation elevation = new Elevation(
                new Shadow(1, 3, AppPalette.hex("1628200f")),
                new Shadow(6, 16, AppPalette.hex("1628201f")),
                new Shadow(16, 40, AppPalette.hex("16282033")));
        Color accent = palette.border().focus();
        Color ring = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 0x3d);
        return new AppTheme(mode, palette, type, elevation, ring);
    }

    public boolean isDark() {
        return mode == ResolvedTheme.DARK;
    }
}
