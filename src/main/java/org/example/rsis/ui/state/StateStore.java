package org.example.rsis.ui.state;

import org.example.rsis.domain.common.Subscription;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * 불변 상태 하나를 보관하고, 선택한 값이 바뀔 때만 구독자에게 알린다.
 * 상태에는 Swing 컴포넌트, JPA 엔티티, API 토큰을 넣지 않는다.
 */
public interface StateStore<S> {

    S current();

    /** 현재 상태에 reducer를 적용한다. 반드시 Swing EDT에서 호출한다. */
    void update(UnaryOperator<S> reducer);

    /**
     * 구독 즉시 현재 선택 값을 한 번 전달하고, 이후 선택 값이 {@link java.util.Objects#equals}로 달라질 때만 알린다.
     */
    <T> Subscription subscribe(Function<? super S, ? extends T> selector, Consumer<? super T> listener);
}
