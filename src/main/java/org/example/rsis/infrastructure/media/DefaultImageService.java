package org.example.rsis.infrastructure.media;

import okhttp3.CacheControl;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import org.example.rsis.application.port.media.ImageService;
import org.example.rsis.domain.common.Subscription;
import org.example.rsis.infrastructure.media.LruImageMemoryCache.Key;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** URL당 다운로드를 한 번만 진행하고 요청한 크기별로 디코딩 결과를 공유한다. */
public final class DefaultImageService implements ImageService, AutoCloseable {
    private static final int WORKERS = 3;
    private static final int MAX_REQUESTS = 64;
    private static final int MAX_DIMENSION = 2_048;
    private static final int MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024;
    private static final long MAX_SOURCE_PIXELS = 48_000_000L;

    private final Object lock = new Object();
    private final Map<String, Load> loads = new HashMap<>();
    private final LruImageMemoryCache memory;
    private final OkHttpClient client;
    private final Executor ui;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(WORKERS, WORKERS, 0L, TimeUnit.MILLISECONDS,
            new PriorityBlockingQueue<>(), task -> new Thread(task, "rsis-image"));
    private volatile boolean accepting = true;
    private long order;

    /** 앱이 이미지 전용으로 생성한 클라이언트를 소유한다. */
    public DefaultImageService(OkHttpClient client, Executor ui, long memoryBytes) {
        this.client = client;
        this.ui = ui;
        memory = new LruImageMemoryCache(memoryBytes);
    }

    @Override
    public Optional<BufferedImage> getCachedSync(String url, int width, int height) {
        return memory.get(new Key(url.strip(), width, height));
    }

    @Override
    public Subscription loadAsync(String url, int width, int height, Priority priority,
                                  Consumer<Optional<BufferedImage>> onReady) {
        var key = new Key(url.strip(), width, height);
        var listener = new Listener(key, onReady);
        Optional<BufferedImage> cached;
        synchronized (lock) {
            cached = memory.get(key);
            if (accepting && cached.isEmpty() && validSize(key) && !key.url().isEmpty()) {
                Load existing = loads.get(key.url());
                if (existing != null) {
                    existing.listeners.add(listener);
                    if (priority.compareTo(existing.priority) < 0 && workers.remove(existing)) {
                        existing.priority = priority;
                        workers.execute(existing);
                    }
                    return () -> cancel(existing, listener);
                }
                // 큐에는 이 맵에 등록된 작업만 남는다. 취소된 대기 작업은 즉시 큐에서 뺀다.
                if (loads.size() < MAX_REQUESTS) {
                    var load = new Load(key.url(), priority, order++);
                    load.listeners.add(listener);
                    loads.put(key.url(), load);
                    workers.execute(load);
                    return () -> cancel(load, listener);
                }
            }
        }
        deliver(listener, cached);
        return () -> listener.cancelled.set(true);
    }

    private static boolean validSize(Key key) {
        return key.width() > 0 && key.width() <= MAX_DIMENSION && key.height() > 0 && key.height() <= MAX_DIMENSION;
    }

    private void cancel(Load load, Listener listener) {
        listener.cancelled.set(true);
        Call call = null;
        synchronized (lock) {
            load.listeners.remove(listener);
            if (load.listeners.isEmpty() && loads.remove(load.url, load)) {
                workers.remove(load);
                call = load.call;
            }
        }
        if (call != null) {
            call.cancel();
        }
    }

    private void deliver(Listener listener, Optional<BufferedImage> image) {
        ui.execute(() -> {
            if (accepting && !listener.cancelled.get()) {
                listener.callback.accept(image);
            }
        });
    }

    private Optional<byte[]> download(Load load) {
        HttpUrl url = HttpUrl.parse(load.url);
        if (url == null || !url.username().isEmpty() || !url.password().isEmpty()) {
            return Optional.empty();
        }
        Request request = new Request.Builder().url(url).build();
        try {
            return fetch(load, request);
        } catch (IOException e) {
            try {
                return fetch(load, request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build());
            } catch (IOException unavailable) {
                return Optional.empty();
            }
        }
    }

    private Optional<byte[]> fetch(Load load, Request request) throws IOException {
        Call call;
        synchronized (lock) {
            if (!accepting || loads.get(load.url) != load) {
                return Optional.empty();
            }
            call = client.newCall(request);
            load.call = call;
        }
        try (var response = call.execute()) {
            var body = response.body();
            if (!response.isSuccessful() || body == null || body.contentLength() > MAX_DOWNLOAD_BYTES) {
                return Optional.empty();
            }
            byte[] bytes = body.byteStream().readNBytes(MAX_DOWNLOAD_BYTES + 1);
            return bytes.length <= MAX_DOWNLOAD_BYTES ? Optional.of(bytes) : Optional.empty();
        } finally {
            synchronized (lock) {
                load.call = null;
            }
        }
    }

    private static Optional<BufferedImage> decode(byte[] bytes, Key key) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return Optional.empty();
            }
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_SOURCE_PIXELS) {
                    return Optional.empty();
                }
                int cropWidth = (int) Math.min(width, Math.max(1L, (long) height * key.width() / key.height()));
                int cropHeight = (int) Math.min(height, Math.max(1L, (long) width * key.height() / key.width()));
                int sample = Math.max(1, Math.min(cropWidth / key.width(), cropHeight / key.height()));
                var param = reader.getDefaultReadParam();
                param.setSourceRegion(new Rectangle((width - cropWidth) / 2, (height - cropHeight) / 2, cropWidth, cropHeight));
                param.setSourceSubsampling(sample, sample, 0, 0);
                return Optional.of(cropToSize(reader.read(0, param), key));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static BufferedImage cropToSize(BufferedImage source, Key key) {
        var target = new BufferedImage(key.width(), key.height(), BufferedImage.TYPE_INT_ARGB);
        double factor = Math.max((double) key.width() / source.getWidth(), (double) key.height() / source.getHeight());
        int width = (int) Math.ceil(source.getWidth() * factor);
        int height = (int) Math.ceil(source.getHeight() * factor);
        var graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, (key.width() - width) / 2, (key.height() - height) / 2, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    public void stopAccepting() {
        synchronized (lock) {
            accepting = false;
        }
    }

    @Override
    public void close() throws IOException {
        stopAccepting();
        client.dispatcher().cancelAll();
        workers.shutdownNow();
        try {
            workers.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (lock) {
            loads.clear();
            memory.clear();
        }
        client.connectionPool().evictAll();
        if (client.cache() != null) {
            client.cache().close();
        }
    }

    private record Listener(Key key, Consumer<Optional<BufferedImage>> callback, AtomicBoolean cancelled) {
        Listener(Key key, Consumer<Optional<BufferedImage>> callback) {
            this(key, callback, new AtomicBoolean());
        }
    }

    private final class Load implements Runnable, Comparable<Load> {
        private final String url;
        private final long order;
        private final List<Listener> listeners = new ArrayList<>();
        private Priority priority;
        private Call call;

        private Load(String url, Priority priority, long order) {
            this.url = url;
            this.priority = priority;
            this.order = order;
        }

        @Override
        public int compareTo(Load other) {
            int byPriority = priority.compareTo(other.priority);
            return byPriority == 0 ? Long.compare(order, other.order) : byPriority;
        }

        @Override
        public void run() {
            try {
                Optional<byte[]> bytes = download(this);
                Key key;
                while ((key = nextKey()) != null) {
                    Key requested = key;
                    Optional<BufferedImage> result = bytes.flatMap(data -> decode(data, requested));
                    publish(requested, result);
                }
            } catch (RuntimeException e) {
                // 손상된 응답이나 캐시 오류는 사진 없음으로 처리한다. 요청 URL은 남기지 않는다.
            } finally {
                // 예외로 중단된 경우에도 나머지 구독을 해제한다.
                List<Listener> remaining;
                synchronized (lock) {
                    loads.remove(url, this);
                    remaining = List.copyOf(listeners);
                    listeners.clear();
                }
                remaining.forEach(listener -> deliver(listener, Optional.empty()));
            }
        }

        private Key nextKey() {
            synchronized (lock) {
                if (!accepting || listeners.isEmpty()) {
                    loads.remove(url, this);
                    return null;
                }
                return listeners.get(0).key;
            }
        }

        private void publish(Key key, Optional<BufferedImage> image) {
            List<Listener> ready = new ArrayList<>();
            synchronized (lock) {
                if (!accepting || loads.get(url) != this) {
                    return;
                }
                image.ifPresent(value -> memory.put(key, value));
                listeners.removeIf(listener -> {
                    if (key.equals(listener.key)) {
                        ready.add(listener);
                        return true;
                    }
                    return false;
                });
            }
            ready.forEach(listener -> deliver(listener, image));
        }
    }
}
