package org.example.rsis.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** 앱과 함께 배포하는 고지문을 시작 스레드에서 읽어 둔다. */
public final class PackagedNotices {
    private static final String OPENJFX = "/licenses/openjfx/";

    private PackagedNotices() {
    }

    public static Map<String, String> load() {
        Map<String, String> notices = new LinkedHashMap<>();
        add(notices, "OpenJFX · GPL 및 Classpath 예외", OPENJFX + "LICENSE");
        add(notices, "OpenJFX · 추가 라이선스 정보", OPENJFX + "ADDITIONAL_LICENSE_INFO");
        add(notices, "OpenJFX · 배포 예외", OPENJFX + "ASSEMBLY_EXCEPTION");
        add(notices, "WebKit", OPENJFX + "javafx.web/webkit.md");
        add(notices, "ICU", OPENJFX + "javafx.web/icu_web.md");
        add(notices, "libxml2", OPENJFX + "javafx.web/libxml2.md");
        add(notices, "libxslt", OPENJFX + "javafx.web/libxslt.md");
        add(notices, "JPEG", OPENJFX + "javafx.graphics/jpeg_fx.md");
        add(notices, "Mesa 3D", OPENJFX + "javafx.graphics/mesa3d.md");
        add(notices, "DirectShow", OPENJFX + "javafx.media/directshow.md");
        add(notices, "GLib", OPENJFX + "javafx.media/glib.md");
        add(notices, "GStreamer", OPENJFX + "javafx.media/gstreamer.md");
        add(notices, "libffi", OPENJFX + "javafx.media/libffi.md");
        add(notices, "Pretendard", "/fonts/pretendard/LICENSE.txt");
        add(notices, "Lucide", "/icons/lucide/LICENSE");
        return Collections.unmodifiableMap(notices);
    }

    private static void add(Map<String, String> notices, String title, String resource) {
        String text = "번들에서 이 고지문을 읽을 수 없습니다.";
        try (InputStream input = PackagedNotices.class.getResourceAsStream(resource)) {
            if (input != null) {
                text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            // 일부 리소스를 읽지 못해도 앱과 나머지 고지문을 열 수 있게 한다.
        }
        notices.put(title, text);
    }
}
