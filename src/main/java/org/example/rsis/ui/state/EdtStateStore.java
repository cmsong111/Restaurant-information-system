package org.example.rsis.ui.state;

import org.example.rsis.domain.common.Subscription;

import javax.swing.SwingUtilities;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Swing EDT에서만 읽고 쓰는 {@link StateStore}. 상태 변경과 알림이 EDT에서 직렬화되므로 잠금이 필요 없다.
 *
 * <ul>
 *   <li>reducer가 같은(equals) 상태를 돌려주면 아무에게도 알리지 않는다.</li>
 *   <li>알림 도중 리스너가 {@link #update}를 호출하면 현재 알림이 끝난 뒤 순서대로 처리한다.</li>
 *   <li>알림 도중 해제된 구독에는 이후 알림을 보내지 않는다.</li>
 * </ul>
 */
public final class EdtStateStore<S> implements StateStore<S> {

    private final List<Entry<S, ?>> entries = new ArrayList<>();
    private final Deque<UnaryOperator<S>> pending = new ArrayDeque<>();
    private S state;
    private boolean notifying;

    public EdtStateStore(S initialState) {
        this.state = Objects.requireNonNull(initialState, "initialState");
    }

    @Override
    public S current() {
        requireEdt();
        return state;
    }

    @Override
    public void update(UnaryOperator<S> reducer) {
        requireEdt();
        Objects.requireNonNull(reducer, "reducer");
        if (notifying) {
            pending.addLast(reducer);
            return;
        }
        apply(reducer);
        while (!pending.isEmpty()) {
            apply(pending.pollFirst());
        }
    }

    @Override
    public <T> Subscription subscribe(Function<? super S, ? extends T> selector, Consumer<? super T> listener) {
        requireEdt();
        Entry<S, T> entry = new Entry<>(selector, listener, selector.apply(state));
        entries.add(entry);
        listener.accept(entry.lastValue);
        return () -> {
            requireEdt();
            entry.active = false;
            entries.remove(entry);
        };
    }

    /** 테스트·진단용: 현재 등록된 구독 수. */
    int subscriberCount() {
        requireEdt();
        return entries.size();
    }

    private void apply(UnaryOperator<S> reducer) {
        S next = Objects.requireNonNull(reducer.apply(state), "reducer가 null 상태를 반환했습니다");
        if (next.equals(state)) {
            return;
        }
        state = next;
        notifying = true;
        try {
            for (Entry<S, ?> entry : List.copyOf(entries)) {
                if (entry.active) {
                    entry.notifyIfChanged(next);
                }
            }
        } finally {
            notifying = false;
        }
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("StateStore는 Swing EDT에서만 사용할 수 있습니다: " + Thread.currentThread().getName());
        }
    }

    private static final class Entry<S, T> {
        private final Function<? super S, ? extends T> selector;
        private final Consumer<? super T> listener;
        private T lastValue;
        private boolean active = true;

        Entry(Function<? super S, ? extends T> selector, Consumer<? super T> listener, T initialValue) {
            this.selector = selector;
            this.listener = listener;
            this.lastValue = initialValue;
        }

        void notifyIfChanged(S state) {
            T value = selector.apply(state);
            if (!Objects.equals(value, lastValue)) {
                lastValue = value;
                listener.accept(value);
            }
        }
    }
}
