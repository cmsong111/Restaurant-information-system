package org.example.rsis.domain.store;

import org.example.rsis.domain.common.GeoPoint;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** 카카오맵 웹 링크. 키 없이 열리며 좌표가 있을 때만 만든다. */
public final class KakaoMapLinks {

    private KakaoMapLinks() {
    }

    /** {@code https://map.kakao.com/link/map/{이름},{위도},{경도}} */
    public static URI place(String name, GeoPoint point) {
        String label = URLEncoder.encode(name == null ? "" : name, StandardCharsets.UTF_8).replace("+", "%20");
        return URI.create("https://map.kakao.com/link/map/" + label + ","
                + point.latitude().toPlainString() + "," + point.longitude().toPlainString());
    }
}
