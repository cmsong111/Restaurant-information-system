package org.example.rsis.ui.state;

import org.example.rsis.domain.common.Subscription;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EdtStateStoreTest {

    record SearchState(String query, int page, boolean refreshing) {
        SearchState withQuery(String q) { return new SearchState(q, page, refreshing); }
        SearchState withPage(int p) { return new SearchState(query, p, refreshing); }
        SearchState withRefreshing(boolean r) { return new SearchState(query, page, r); }
    }

    @Test
    void deliversInitialValueThenOnlySelectedChanges() throws Exception {
        onEdt(() -> {
            var store = new EdtStateStore<>(new SearchState("", 1, false));
            List<String> queries = new ArrayList<>();
            store.subscribe(SearchState::query, queries::add);

            store.update(s -> s.withQuery("국밥"));
            store.update(s -> s.withPage(2));            // 선택하지 않은 값 변경 → 알림 없음
            store.update(s -> s.withQuery("국밥"));       // 같은 상태 재발행 → 알림 없음
            store.update(s -> s.withQuery("밀면"));

            assertEquals(List.of("", "국밥", "밀면"), queries);
        });
    }

    @Test
    void closedSubscriptionReceivesNothing() throws Exception {
        onEdt(() -> {
            var store = new EdtStateStore<>(new SearchState("", 1, false));
            List<Integer> pages = new ArrayList<>();
            Subscription sub = store.subscribe(SearchState::page, pages::add);

            store.update(s -> s.withPage(2));
            sub.close();
            sub.close(); // 여러 번 닫아도 안전
            store.update(s -> s.withPage(3));

            assertEquals(List.of(1, 2), pages);
            assertEquals(0, store.subscriberCount());
        });
    }

    @Test
    void subscriptionClosedDuringNotificationIsSkipped() throws Exception {
        onEdt(() -> {
            var store = new EdtStateStore<>(new SearchState("", 1, false));
            List<String> second = new ArrayList<>();
            Subscription[] secondSub = new Subscription[1];
            store.subscribe(SearchState::query, q -> {
                if (q.equals("close")) secondSub[0].close();
            });
            secondSub[0] = store.subscribe(SearchState::query, second::add);

            store.update(s -> s.withQuery("close"));

            assertEquals(List.of(""), second);
        });
    }

    @Test
    void updateFromListenerRunsAfterCurrentNotification() throws Exception {
        onEdt(() -> {
            var store = new EdtStateStore<>(new SearchState("", 1, false));
            List<String> log = new ArrayList<>();
            store.subscribe(SearchState::query, q -> {
                log.add("A:" + q);
                if (q.equals("x")) store.update(s -> s.withRefreshing(true));
            });
            store.subscribe(s -> s.query() + "/" + s.refreshing(), v -> log.add("B:" + v));

            store.update(s -> s.withQuery("x"));

            // B는 중첩 update 전에 "x/false"를 먼저 받고, 그다음 "x/true"를 받는다.
            assertEquals(List.of("A:", "B:/false", "A:x", "B:x/false", "B:x/true"), log);
        });
    }

    @Test
    void rejectsAccessOutsideEdt() throws Exception {
        EdtStateStore<SearchState>[] holder = new EdtStateStore[1];
        onEdt(() -> holder[0] = new EdtStateStore<>(new SearchState("", 1, false)));

        assertThrows(IllegalStateException.class, () -> holder[0].current());
        assertThrows(IllegalStateException.class, () -> holder[0].update(s -> s));
    }

    static void onEdt(Runnable body) throws Exception {
        Throwable[] error = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                body.run();
            } catch (Throwable t) {
                error[0] = t;
            }
        });
        if (error[0] instanceof Error e) throw e;
        if (error[0] instanceof Exception e) throw e;
    }
}
