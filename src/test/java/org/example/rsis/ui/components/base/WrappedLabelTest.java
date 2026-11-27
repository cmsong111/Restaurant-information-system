package org.example.rsis.ui.components.base;

import org.example.rsis.ui.theme.AppFonts;
import org.example.rsis.ui.theme.AppTypography;
import org.junit.jupiter.api.Test;

import java.awt.Canvas;
import java.awt.FontMetrics;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WrappedLabelTest {

    private final FontMetrics fm = new Canvas().getFontMetrics(AppTypography.from(AppFonts.load()).body().font());

    @Test
    void wrapsKoreanSentenceAtSpacesWithinWidth() {
        String text = "DB를 읽는 중 오류가 발생했습니다. 다시 시도해 주세요.";
        int width = fm.stringWidth("DB를 읽는 중 오류가 발생했습니다.") + 2;

        List<String> lines = WrappedLabel.wrap(text, fm, width);

        assertEquals(List.of("DB를 읽는 중 오류가 발생했습니다.", "다시 시도해 주세요."), lines);
        assertTrue(lines.stream().allMatch(l -> fm.stringWidth(l) <= width));
    }

    @Test
    void breaksLongWordByCharactersAndKeepsParagraphs() {
        int width = fm.stringWidth("가나다");
        List<String> lines = WrappedLabel.wrap("가나다라마바\n사", fm, width);

        assertEquals(List.of("가나다", "라마바", "사"), lines);
    }
}
