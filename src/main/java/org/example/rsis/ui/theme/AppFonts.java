package org.example.rsis.ui.theme;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * JAR에 포함된 Pretendard 1.3.9 네 가지 웨이트. 시스템에 Pretendard가 없어도 같은 서체로 표시한다.
 * 리소스를 읽으므로 EDT가 아닌 시작 스레드에서 {@link #load()}한다.
 */
public record AppFonts(Font regular, Font medium, Font semiBold, Font bold) {

    static final String RESOURCE_DIR = "/fonts/pretendard/";

    public static AppFonts load() {
        AppFonts fonts = new AppFonts(
                read("Pretendard-Regular.ttf"),
                read("Pretendard-Medium.ttf"),
                read("Pretendard-SemiBold.ttf"),
                read("Pretendard-Bold.ttf"));
        GraphicsEnvironment env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        for (Font font : new Font[]{fonts.regular, fonts.medium, fonts.semiBold, fonts.bold}) {
            // 등록해 두면 HTML 렌더링 등 이름으로 찾는 경로에서도 같은 서체를 쓴다.
            env.registerFont(font);
        }
        return fonts;
    }

    private static Font read(String fileName) {
        try (InputStream in = AppFonts.class.getResourceAsStream(RESOURCE_DIR + fileName)) {
            Objects.requireNonNull(in, () -> "폰트 리소스가 없습니다: " + RESOURCE_DIR + fileName);
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (IOException | FontFormatException e) {
            throw new IllegalStateException("폰트를 읽을 수 없습니다: " + fileName, e);
        }
    }
}
