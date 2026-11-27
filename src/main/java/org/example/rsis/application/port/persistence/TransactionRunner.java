package org.example.rsis.application.port.persistence;

import java.util.function.Supplier;

/**
 * 작업 단위마다 영속성 컨텍스트를 열고 닫는다. 저장소 포트는 이 안에서만 호출한다.
 * 원격 HTTP 응답을 기다리는 코드를 {@link #writeTx} 안에 넣지 않는다.
 */
public interface TransactionRunner {

    /** 읽기 전용 작업. 끝나면 롤백한다. */
    <T> T readOnly(Supplier<T> work);

    /** 쓰기 트랜잭션. 예외가 나면 롤백하고 다시 던진다. */
    <T> T writeTx(Supplier<T> work);

    default void writeTxVoid(Runnable work) {
        writeTx(() -> {
            work.run();
            return null;
        });
    }
}
