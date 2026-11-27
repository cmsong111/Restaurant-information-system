package org.example.rsis.ui.state;

import org.example.rsis.domain.common.Subscription;

import java.util.ArrayList;
import java.util.List;

/**
 * 화면 하나가 등록한 구독을 모아 {@code onLeave()}에서 한 번에 해제한다. 해제 후 다시 사용할 수 있다.
 */
public final class CompositeSubscription implements Subscription {

    private final List<Subscription> subscriptions = new ArrayList<>();

    public <T extends Subscription> T add(T subscription) {
        subscriptions.add(subscription);
        return subscription;
    }

    public boolean isEmpty() {
        return subscriptions.isEmpty();
    }

    /** 등록 역순으로 해제한다. 하나가 실패해도 나머지는 해제한다. */
    @Override
    public void close() {
        RuntimeException first = null;
        for (int i = subscriptions.size() - 1; i >= 0; i--) {
            try {
                subscriptions.get(i).close();
            } catch (RuntimeException e) {
                if (first == null) {
                    first = e;
                } else {
                    first.addSuppressed(e);
                }
            }
        }
        subscriptions.clear();
        if (first != null) {
            throw first;
        }
    }
}
