package org.example.rsis.ui.theme;

import java.awt.Color;

/**
 * Figma {@code RSIS · Semantic} 컬렉션(37개 변수, Light/Dark 모드)을 그대로 옮긴 역할별 색상.
 * 화면·위젯 코드는 {@code new Color(...)} 대신 이 값만 사용한다.
 *
 * <p>Figma 원본의 Dark 모드는 status·map·rating·overlay 값을 Light와 같게 두고 있다. 디자인이 바뀌면 여기만 고친다.
 */
public record AppPalette(
        Surface surface,
        Text text,
        Border border,
        Action action,
        Status status,
        MapColors map,
        Rating rating,
        Color overlayScrim) {

    public record Surface(Color canvas, Color panel, Color subtle, Color inverse, Color selected, Color disabled) { }

    public record Text(Color primary, Color secondary, Color muted, Color inverse, Color onInverseMuted, Color accent) { }

    public record Border(Color subtle, Color control, Color focus, Color selected, Color error) { }

    public record Action(Color primary, Color hover, Color soft, Color danger, Color dangerHover, Color dangerSoft) { }

    public record Status(Color successBg, Color successText, Color warningBg, Color warningText,
                         Color errorBg, Color errorText, Color infoBg, Color infoText) { }

    public record MapColors(Color land, Color water, Color park) { }

    public record Rating(Color star, Color starBackground) { }

    public static final AppPalette LIGHT = new AppPalette(
            new Surface(hex("f4f6f2"), hex("ffffff"), hex("fafbf8"), hex("18362b"), hex("e6f4eb"), hex("e8ede8")),
            new Text(hex("162820"), hex("505e55"), hex("59675f"), hex("ffffff"), hex("c5d9cf"), hex("176346")),
            new Border(hex("dce4dd"), hex("85958a"), hex("176346"), hex("176346"), hex("a43a36")),
            new Action(hex("176346"), hex("124f39"), hex("cbe9d6"), hex("a43a36"), hex("882d2a"), hex("fff0ef")),
            sharedStatus(),
            sharedMap(),
            sharedRating(),
            hex("1628206b"));

    public static final AppPalette DARK = new AppPalette(
            new Surface(hex("0f1713"), hex("16221c"), hex("1d2c25"), hex("0f1713"), hex("183e2e"), hex("1d2c25")),
            new Text(hex("eef4f0"), hex("a9bdb2"), hex("a9bdb2"), hex("eef4f0"), hex("a9bdb2"), hex("42b883")),
            new Border(hex("2c4036"), hex("2c4036"), hex("42b883"), hex("42b883"), hex("a43a36")),
            new Action(hex("228a60"), hex("176346"), hex("183e2e"), hex("a43a36"), hex("882d2a"), hex("fff0ef")),
            sharedStatus(),
            sharedMap(),
            sharedRating(),
            hex("1628206b"));

    private static Status sharedStatus() {
        return new Status(hex("e6f4eb"), hex("176346"), hex("fff1db"), hex("875007"),
                hex("fff0ef"), hex("a43a36"), hex("eaf2fc"), hex("305c83"));
    }

    private static MapColors sharedMap() {
        return new MapColors(hex("eef1e8"), hex("b8d9de"), hex("d7e5cd"));
    }

    private static Rating sharedRating() {
        return new Rating(hex("d99b26"), hex("fff7e6"));
    }

    /** {@code rrggbb} 또는 {@code rrggbbaa}. 테마 정의 안에서만 사용한다. */
    static Color hex(String value) {
        int r = Integer.parseInt(value.substring(0, 2), 16);
        int g = Integer.parseInt(value.substring(2, 4), 16);
        int b = Integer.parseInt(value.substring(4, 6), 16);
        int a = value.length() == 8 ? Integer.parseInt(value.substring(6, 8), 16) : 255;
        return new Color(r, g, b, a);
    }
}
