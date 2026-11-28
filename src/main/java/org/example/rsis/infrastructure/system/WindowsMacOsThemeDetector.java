package org.example.rsis.infrastructure.system;

import org.example.rsis.application.port.system.OsThemeDetector;
import org.example.rsis.domain.settings.ResolvedTheme;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Windows: {@code HKCU\...\Themes\Personalize\AppsUseLightTheme}이 0이면 다크.
 * macOS: {@code defaults read -g AppleInterfaceStyle}이 {@code Dark}면 다크.
 * 그 밖의 OS나 조회 실패는 라이트로 본다.
 */
public final class WindowsMacOsThemeDetector implements OsThemeDetector {

    private static final Logger log = LoggerFactory.getLogger(WindowsMacOsThemeDetector.class);
    private static final long TIMEOUT_SECONDS = 3;

    @Override
    public ResolvedTheme detect() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (os.contains("win")) {
                String out = run(List.of("reg", "query",
                        "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                        "/v", "AppsUseLightTheme"));
                return parseWindowsRegistry(out);
            }
            if (os.contains("mac")) {
                String out = run(List.of("defaults", "read", "-g", "AppleInterfaceStyle"));
                return out.trim().equalsIgnoreCase("Dark") ? ResolvedTheme.DARK : ResolvedTheme.LIGHT;
            }
        } catch (IOException | SecurityException e) {
            log.debug("OS 테마를 판정하지 못해 라이트로 표시합니다", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return ResolvedTheme.LIGHT;
    }

    /** {@code AppsUseLightTheme    REG_DWORD    0x0} 형식의 출력에서 값을 읽는다. */
    static ResolvedTheme parseWindowsRegistry(String output) {
        for (String line : output.split("\\R")) {
            if (line.contains("AppsUseLightTheme")) {
                String[] parts = line.trim().split("\\s+");
                String value = parts[parts.length - 1];
                return value.equalsIgnoreCase("0x0") ? ResolvedTheme.DARK : ResolvedTheme.LIGHT;
            }
        }
        return ResolvedTheme.LIGHT;
    }

    private static String run(List<String> command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        try {
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IOException("시간 초과: " + command.get(0));
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } finally {
            process.destroy();
        }
    }
}
