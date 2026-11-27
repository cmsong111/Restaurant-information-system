package org.example.rsis.domain.settings;

/** 사용자가 고르는 테마 모드. {@code SYS_PROPS}에 이름 그대로 저장한다. */
public enum ThemeMode {
    LIGHT,
    DARK,
    /** OS 설정을 따른다. */
    SYSTEM;

    /** {@code SYSTEM}이면 OS 판정 결과를, 아니면 자기 자신을 실제 적용할 테마로 바꾼다. */
    public ResolvedTheme resolve(ResolvedTheme osTheme) {
        return switch (this) {
            case LIGHT -> ResolvedTheme.LIGHT;
            case DARK -> ResolvedTheme.DARK;
            case SYSTEM -> osTheme;
        };
    }

    /** 알 수 없는 값이면 {@code SYSTEM}. */
    public static ThemeMode parse(String value) {
        if (value == null) {
            return SYSTEM;
        }
        try {
            return valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return SYSTEM;
        }
    }
}
