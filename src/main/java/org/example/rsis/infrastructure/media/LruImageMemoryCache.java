package org.example.rsis.infrastructure.media;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Optional;

/** 크기가 정해진 ARGB 이미지의 접근 순서 LRU. 잠금 안에서는 메모리만 다룬다. */
final class LruImageMemoryCache {
    record Key(String url, int width, int height) { }

    private final LinkedHashMap<Key, BufferedImage> images = new LinkedHashMap<>(16, 0.75f, true);
    private final long limitBytes;
    private long bytes;

    LruImageMemoryCache(long limitBytes) {
        this.limitBytes = limitBytes;
    }

    synchronized Optional<BufferedImage> get(Key key) {
        return Optional.ofNullable(images.get(key));
    }

    synchronized void put(Key key, BufferedImage image) {
        long size = bytesOf(image);
        if (size > limitBytes) {
            return;
        }
        BufferedImage previous = images.put(key, image);
        bytes += previous != null ? size - bytesOf(previous) : size;
        var oldest = images.values().iterator();
        while (bytes > limitBytes) {
            bytes -= bytesOf(oldest.next());
            oldest.remove();
        }
    }

    synchronized void clear() {
        images.clear();
        bytes = 0;
    }

    private static long bytesOf(BufferedImage image) {
        return (long) image.getWidth() * image.getHeight() * Integer.BYTES;
    }
}
