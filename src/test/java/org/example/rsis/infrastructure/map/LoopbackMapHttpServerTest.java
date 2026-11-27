package org.example.rsis.infrastructure.map;

import org.example.rsis.application.port.map.MapContentServer.Startup;
import org.example.rsis.domain.common.GeoPoint;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoopbackMapHttpServerTest {
    private static final GeoPoint POINT = new GeoPoint(new BigDecimal("35.1"), new BigDecimal("129.0"));

    @Test
    void servesTheMapAtItsPrivateLoopbackPathAndReportsPortConflicts() throws Exception {
        try (var server = new LoopbackMapHttpServer("test-key"); var other = new LoopbackMapHttpServer("test-key")) {
            assertEquals(Startup.RUNNING, server.start(0));
            URI page = server.pageUri(POINT);
            assertEquals("127.0.0.1", page.getHost());
            assertEquals("35.1000000,129.0000000", page.getFragment());
            assertNull(page.getQuery());
            assertEquals(Startup.PORT_IN_USE, other.start(page.getPort()));

            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            var response = get(client, page.resolve(page.getPath()));
            assertEquals(200, response.statusCode());
            assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
            assertEquals("origin", response.headers().firstValue("Referrer-Policy").orElseThrow());
            assertTrue(response.headers().firstValue("Content-Security-Policy").orElseThrow()
                    .startsWith("upgrade-insecure-requests;"));
            assertTrue(response.body().contains("data-key=\"test-key\""));
            assertEquals(404, get(client, page.resolve("/map/")).statusCode());
            assertEquals(404, get(client, page.resolve(page.getPath() + "/unexpected")).statusCode());
        }
    }

    @Test
    void cannotStartWithoutAKeyOrAfterClosing() {
        var server = new LoopbackMapHttpServer(" ");
        try (server) {
            assertEquals(Startup.NO_KEY, server.start(0));
        }
        assertEquals(Startup.FAILED, server.start(0));
    }

    private static HttpResponse<String> get(HttpClient client, URI uri) throws Exception {
        var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
