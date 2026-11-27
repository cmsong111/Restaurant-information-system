package org.example.rsis.domain.common;

/**
 * 구독·비동기 요청의 해제 핸들. 체크 예외 없이 닫히며, 여러 번 닫아도 안전해야 한다.
 * {@code ui.state}와 {@code application} 포트가 함께 쓰므로 {@code domain.common}에 둔다.
 */
@FunctionalInterface
public interface Subscription extends AutoCloseable {

    Subscription NONE = () -> { };

    @Override
    void close();
}
