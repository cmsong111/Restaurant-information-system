package org.example.rsis.application.port.media;

import org.example.rsis.domain.common.Subscription;

import java.awt.image.BufferedImage;
import java.util.Optional;
import java.util.function.Consumer;

public interface ImageService {
    enum Priority { DETAIL, VISIBLE }

    ImageService NONE = new ImageService() {
        @Override
        public Optional<BufferedImage> getCachedSync(String url, int width, int height) {
            return Optional.empty();
        }

        @Override
        public Subscription loadAsync(String url, int width, int height, Priority priority,
                                      Consumer<Optional<BufferedImage>> onReady) {
            onReady.accept(Optional.empty());
            return Subscription.NONE;
        }
    };

    /** EDT에서 호출할 수 있는 메모리 조회. 반환된 이미지는 읽기 전용으로 사용한다. */
    Optional<BufferedImage> getCachedSync(String url, int width, int height);

    /** 다운로드와 디코딩은 백그라운드에서 수행하고 결과는 UI 실행기로 전달한다. */
    Subscription loadAsync(String url, int width, int height, Priority priority,
                           Consumer<Optional<BufferedImage>> onReady);
}
