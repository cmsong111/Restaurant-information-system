package org.example.rsis.infrastructure.system;

import org.example.rsis.application.port.map.ExternalBrowserOpener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Desktop;
import java.net.URI;

/** {@link Desktop#browse}를 데몬 스레드에서 호출한다. 지원하지 않는 환경이면 로그만 남긴다. */
public final class DesktopBrowserOpener implements ExternalBrowserOpener {

    private static final Logger log = LoggerFactory.getLogger(DesktopBrowserOpener.class);

    @Override
    public void open(URI uri) {
        Thread thread = new Thread(() -> {
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(uri);
                } else {
                    log.warn("기본 브라우저를 열 수 없는 환경입니다: {}", uri.getHost());
                }
            } catch (Exception e) {
                log.warn("브라우저 열기 실패: {}", uri.getHost(), e);
            }
        }, "rsis-browser");
        thread.setDaemon(true);
        thread.start();
    }
}
