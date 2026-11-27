package org.example.rsis.application.port.map;

import java.net.URI;

/** 기본 브라우저로 주소를 연다(카카오맵 링크 등). EDT를 막지 않도록 구현체가 비동기로 처리한다. */
@FunctionalInterface
public interface ExternalBrowserOpener {
    void open(URI uri);
}
