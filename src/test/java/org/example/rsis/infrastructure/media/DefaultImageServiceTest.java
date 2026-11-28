package org.example.rsis.infrastructure.media;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import okhttp3.Cache;
import okhttp3.OkHttpClient;
import okio.Buffer;
import org.example.rsis.application.port.media.ImageService.Priority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultImageServiceTest {
    @TempDir
    Path cacheDirectory;

    @Test
    void joinsTheSameUrlAcrossSizesAndOnlyNotifiesActiveSubscribersOnEdt() throws Exception {
        try (var server = new MockWebServer()) {
            server.start();
            server.enqueue(png("no-store"));
            var started = new CountDownLatch(1);
            var continueRequest = new CountDownLatch(1);
            var client = client().addInterceptor(chain -> {
                started.countDown();
                try {
                    if (!continueRequest.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("test request timed out");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(e);
                }
                return chain.proceed(chain.request());
            }).build();
            try (var service = new DefaultImageService(client, SwingUtilities::invokeLater, 1_000_000)) {
                String url = server.url("/image").toString();
                var thumbnail = load(service, url, 44, 44);
                assertTrue(started.await(5, TimeUnit.SECONDS));
                var detail = load(service, url, 112, 112);
                var cancelled = new CompletableFuture<Optional<BufferedImage>>();
                service.loadAsync(url, 44, 44, Priority.VISIBLE, cancelled::complete).close();
                continueRequest.countDown();

                assertEquals(44, thumbnail.get(5, TimeUnit.SECONDS).orElseThrow().getWidth());
                assertEquals(112, detail.get(5, TimeUnit.SECONDS).orElseThrow().getHeight());
                assertEquals(Color.BLUE.getRGB(), service.getCachedSync(url, 44, 44).orElseThrow().getRGB(0, 0));
                assertEquals(1, server.getRequestCount());
                SwingUtilities.invokeAndWait(() -> assertFalse(cancelled.isDone()));
            }
        }
    }

    @Test
    void revalidatesOnDiskAndReusesAnEligibleResponseWhenOffline() throws Exception {
        String url;
        try (var server = new MockWebServer()) {
            server.start();
            server.enqueue(png("max-age=0"));
            server.enqueue(new MockResponse.Builder().code(304).addHeader("ETag", "\"photo\"").build());
            url = server.url("/revalidate").toString();
            try (var service = diskService()) {
                assertTrue(load(service, url, 44, 44).get(5, TimeUnit.SECONDS).isPresent());
            }
            assertNotNull(server.takeRequest(2, TimeUnit.SECONDS));
            try (var service = diskService()) {
                assertTrue(load(service, url, 112, 112).get(5, TimeUnit.SECONDS).isPresent());
            }
            var validation = server.takeRequest(2, TimeUnit.SECONDS);
            assertNotNull(validation);
            assertEquals("\"photo\"", validation.getHeaders().get("If-None-Match"));
        }
        try (var service = diskService()) {
            assertTrue(load(service, url, 44, 44).get(5, TimeUnit.SECONDS).isPresent());
        }
    }

    @Test
    void doesNotPersistNoStoreAndUsesThePlaceholderForInvalidData() throws Exception {
        String url;
        try (var server = new MockWebServer()) {
            server.start();
            server.enqueue(png("no-store"));
            server.enqueue(new MockResponse.Builder().body("invalid image").build());
            url = server.url("/no-store").toString();
            try (var service = diskService()) {
                assertTrue(load(service, url, 44, 44).get(5, TimeUnit.SECONDS).isPresent());
                assertTrue(load(service, server.url("/invalid").toString(), 44, 44).get(5, TimeUnit.SECONDS).isEmpty());
            }
        }
        try (var service = diskService()) {
            assertTrue(load(service, url, 44, 44).get(5, TimeUnit.SECONDS).isEmpty());
        }
    }

    @Test
    void memoryCacheEvictsTheLeastRecentlyUsedImageByBytes() {
        var memory = new LruImageMemoryCache(32);
        var a = new LruImageMemoryCache.Key("a", 2, 2);
        var b = new LruImageMemoryCache.Key("b", 2, 2);
        var c = new LruImageMemoryCache.Key("c", 2, 2);
        var large = new LruImageMemoryCache.Key("large", 4, 4);
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        memory.put(a, image);
        memory.put(b, image);
        assertTrue(memory.get(a).isPresent());
        memory.put(c, image);
        memory.put(large, new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB));

        assertTrue(memory.get(a).isPresent());
        assertTrue(memory.get(b).isEmpty());
        assertTrue(memory.get(c).isPresent());
        assertTrue(memory.get(large).isEmpty());
    }

    @Test
    void diskCacheEvictsImagesToStayUnderItsConfiguredLimit() throws Exception {
        final long maxBytes = 1_200;
        try (var server = new MockWebServer()) {
            server.start();
            var disk = new Cache(cacheDirectory.toFile(), maxBytes);
            var http = client().cache(disk).build();
            try (var service = new DefaultImageService(http, SwingUtilities::invokeLater, 1_000_000)) {
                for (int i = 0; i < 6; i++) {
                    server.enqueue(png("max-age=600"));
                    var url = server.url("/photo-" + i).toString();
                    assertTrue(load(service, url, 44, 44).get(5, TimeUnit.SECONDS).isPresent());
                }
                disk.flush();
                assertTrue(disk.size() > 0 && disk.size() <= maxBytes);
                int retained = 0;
                for (var urls = disk.urls(); urls.hasNext(); ) {
                    urls.next();
                    retained++;
                }
                assertTrue(retained > 0 && retained < server.getRequestCount(), "상한을 넘긴 응답은 일부 제거한다");
            }
        }
    }

    private DefaultImageService diskService() {
        var client = client().cache(new Cache(cacheDirectory.toFile(), 1_000_000)).build();
        return new DefaultImageService(client, SwingUtilities::invokeLater, 1_000_000);
    }

    private static OkHttpClient.Builder client() {
        return new OkHttpClient.Builder().callTimeout(Duration.ofSeconds(3)).connectTimeout(Duration.ofSeconds(1));
    }

    private static CompletableFuture<Optional<BufferedImage>> load(DefaultImageService service, String url, int w, int h) {
        var done = new CompletableFuture<Optional<BufferedImage>>();
        service.loadAsync(url, w, h, Priority.DETAIL, result -> {
            if (SwingUtilities.isEventDispatchThread()) {
                done.complete(result);
            } else {
                done.completeExceptionally(new IllegalStateException("image callback outside EDT"));
            }
        });
        return done;
    }

    private static MockResponse png(String cacheControl) throws IOException {
        var sample = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
        var graphics = sample.createGraphics();
        try {
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 0, sample.getWidth(), sample.getHeight());
        } finally {
            graphics.dispose();
        }
        var encoded = new ByteArrayOutputStream();
        ImageIO.write(sample, "PNG", encoded);
        return new MockResponse.Builder().addHeader("Content-Type", "image/png")
                .addHeader("Cache-Control", cacheControl).addHeader("ETag", "\"photo\"")
                .body(new Buffer().write(encoded.toByteArray())).build();
    }
}
