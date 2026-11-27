package org.example.rsis.infrastructure.system;

import org.example.rsis.domain.settings.ResolvedTheme;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WindowsMacOsThemeDetectorTest {

    @Test
    void readsAppsUseLightThemeFromRegQueryOutput() {
        String dark = """

                HKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize
                    AppsUseLightTheme    REG_DWORD    0x0

                """;
        String light = "    AppsUseLightTheme    REG_DWORD    0x1\r\n";

        assertEquals(ResolvedTheme.DARK, WindowsMacOsThemeDetector.parseWindowsRegistry(dark));
        assertEquals(ResolvedTheme.LIGHT, WindowsMacOsThemeDetector.parseWindowsRegistry(light));
        assertEquals(ResolvedTheme.LIGHT, WindowsMacOsThemeDetector.parseWindowsRegistry("ERROR: not found"));
    }
}
