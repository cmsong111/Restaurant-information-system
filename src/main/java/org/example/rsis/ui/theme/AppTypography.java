package org.example.rsis.ui.theme;

import java.awt.Font;

/**
 * Figma 텍스트 스타일 7개({@code RSIS/Type/*}). 크기/줄 높이는 논리 픽셀.
 *
 * <table>
 *   <tr><td>Display</td><td>Bold 36/44</td></tr>
 *   <tr><td>Title</td><td>Bold 28/36</td></tr>
 *   <tr><td>Heading</td><td>SemiBold 20/28</td></tr>
 *   <tr><td>Subheading</td><td>SemiBold 16/24</td></tr>
 *   <tr><td>Body</td><td>Regular 14/22</td></tr>
 *   <tr><td>Label</td><td>Medium 13/18</td></tr>
 *   <tr><td>Caption</td><td>Regular 12/16</td></tr>
 * </table>
 */
public record AppTypography(
        TextStyle display,
        TextStyle title,
        TextStyle heading,
        TextStyle subheading,
        TextStyle body,
        TextStyle label,
        TextStyle caption) {

    /** Swing {@code JLabel}은 줄 높이를 쓰지 않으므로, 행 높이·여백 계산에 {@code lineHeight}를 쓴다. */
    public record TextStyle(Font font, int lineHeight) { }

    public static AppTypography from(AppFonts fonts) {
        return new AppTypography(
                style(fonts.bold(), 36, 44),
                style(fonts.bold(), 28, 36),
                style(fonts.semiBold(), 20, 28),
                style(fonts.semiBold(), 16, 24),
                style(fonts.regular(), 14, 22),
                style(fonts.medium(), 13, 18),
                style(fonts.regular(), 12, 16));
    }

    private static TextStyle style(Font base, float size, int lineHeight) {
        return new TextStyle(base.deriveFont(size), lineHeight);
    }
}
