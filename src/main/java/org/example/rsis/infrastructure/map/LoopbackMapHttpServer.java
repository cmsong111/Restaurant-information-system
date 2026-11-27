package org.example.rsis.infrastructure.map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.example.rsis.application.port.map.MapContentServer;
import org.example.rsis.domain.common.GeoPoint;

import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public final class LoopbackMapHttpServer implements MapContentServer {
    private static final String HOST = "127.0.0.1";
    private static final String SDK = "https://dapi.kakao.com/v2/maps/sdk.js?autoload=false&appkey=";
    private static final int PROBE_TIMEOUT_MILLIS = 3_000;

    private final String encodedKey;
    private final String pagePath = "/map/" + UUID.randomUUID();
    private HttpServer server;
    private boolean closed;

    public LoopbackMapHttpServer(String jsKey) {
        encodedKey = URLEncoder.encode(jsKey.strip(), StandardCharsets.UTF_8);
    }

    @Override
    public synchronized Startup start(int port) {
        if (closed) {
            return Startup.FAILED;
        }
        if (encodedKey.isEmpty()) {
            return Startup.NO_KEY;
        }
        if (server != null) {
            return Startup.RUNNING;
        }
        byte[] page;
        try (InputStream html = LoopbackMapHttpServer.class.getResourceAsStream("/map/kakao-map.html")) {
            if (html == null) {
                return Startup.FAILED;
            }
            page = new String(html.readAllBytes(), StandardCharsets.UTF_8)
                    .replace("__KAKAO_KEY__", encodedKey)
                    .replace("__SCRIPT_NONCE__", pagePath.substring("/map/".length()))
                    .getBytes(StandardCharsets.UTF_8);
        } catch (IOException e) {
            return Startup.FAILED;
        }
        HttpServer candidate;
        try {
            candidate = HttpServer.create(new InetSocketAddress(HOST, port), 8);
        } catch (BindException e) {
            return Startup.PORT_IN_USE;
        } catch (IOException | IllegalArgumentException | SecurityException e) {
            return Startup.FAILED;
        }
        String authority = HOST + ":" + candidate.getAddress().getPort();
        try {
            candidate.createContext(pagePath, exchange -> serve(exchange, authority, page));
            candidate.start();
            server = candidate;
            return Startup.RUNNING;
        } catch (RuntimeException e) {
            candidate.stop(0);
            return Startup.FAILED;
        }
    }

    @Override
    public synchronized URI pageUri(GeoPoint point) {
        return URI.create(origin() + pagePath + "#" + point.latitude().toPlainString() + "," + point.longitude().toPlainString());
    }

    private synchronized String origin() {
        if (server == null) {
            throw new IllegalStateException("지도 서버가 실행 중이 아닙니다");
        }
        return "http://" + HOST + ":" + server.getAddress().getPort();
    }

    private void serve(HttpExchange exchange, String authority, byte[] page) throws IOException {
        try (exchange) {
            if (!pagePath.equals(exchange.getRequestURI().getRawPath())
                    || !authority.equals(exchange.getRequestHeaders().getFirst("Host"))) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            var headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "text/html; charset=UTF-8");
            headers.set("Cache-Control", "no-store");
            headers.set("Referrer-Policy", "origin");
            headers.set("X-Content-Type-Options", "nosniff");
            // HTTP 루프백 문서에서 카카오 SDK가 요청하는 프로토콜 상대 리소스를 HTTPS로 올린다.
            headers.set("Content-Security-Policy",
                    "upgrade-insecure-requests; default-src 'none'; base-uri 'none'; frame-ancestors 'none'; "
                            + "script-src 'nonce-" + pagePath.substring("/map/".length())
                            + "' https://dapi.kakao.com https://*.daumcdn.net https://*.kakaocdn.net; "
                            + "style-src 'unsafe-inline'; img-src https: data:; connect-src https:; font-src https: data:");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
        }
    }

    /** WebView의 script.onerror에는 HTTP 상태가 없으므로 SDK 초기 로드 실패 시에만 확인한다. */
    @Override
    public SdkFailure checkSdkFailure() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create(SDK + encodedKey).toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(PROBE_TIMEOUT_MILLIS);
            connection.setReadTimeout(PROBE_TIMEOUT_MILLIS);
            connection.setRequestProperty("Referer", origin() + "/");
            return switch (connection.getResponseCode()) {
                case 429 -> SdkFailure.QUOTA_EXCEEDED;
                case 401, 403 -> SdkFailure.KEY_REJECTED;
                default -> SdkFailure.UNAVAILABLE;
            };
        } catch (IOException | IllegalStateException e) {
            return SdkFailure.UNAVAILABLE;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }
}
