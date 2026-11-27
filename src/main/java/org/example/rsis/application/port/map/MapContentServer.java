package org.example.rsis.application.port.map;

import org.example.rsis.domain.common.GeoPoint;

import java.net.URI;

/** 앱 내부 지도를 위한 루프백 페이지. 서버 작업은 EDT 밖에서 호출한다. */
public interface MapContentServer extends AutoCloseable {
    enum Startup { RUNNING, NO_KEY, PORT_IN_USE, FAILED }
    enum SdkFailure { QUOTA_EXCEEDED, KEY_REJECTED, UNAVAILABLE }

    Startup start(int port);

    URI pageUri(GeoPoint point);

    SdkFailure checkSdkFailure();

    @Override
    void close();
}
