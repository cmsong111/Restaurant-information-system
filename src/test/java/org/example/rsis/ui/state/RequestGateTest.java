package org.example.rsis.ui.state;

import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestGateTest {

    /** 출시 체크리스트: 검색 A보다 늦게 시작한 검색 B가 먼저 끝나도 B의 결과를 유지한다. */
    @Test
    void laterRequestWinsEvenIfEarlierFinishesLast() throws Exception {
        var gate = RequestGate.forDatabase();
        var store = onEdtGet(() -> new EdtStateStore<>(List.<String>of()));
        var releaseA = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            long tokenA = gate.nextToken();
            var doneA = CompletableFuture.runAsync(() -> {
                await(releaseA);
                SwingUtilities.invokeLater(() -> {
                    if (gate.isLatest(tokenA)) store.update(s -> List.of("A"));
                });
            }, pool);

            long tokenB = gate.nextToken();
            CompletableFuture.runAsync(() -> SwingUtilities.invokeLater(() -> {
                if (gate.isLatest(tokenB)) store.update(s -> List.of("B"));
            }), pool).get(5, TimeUnit.SECONDS);

            releaseA.countDown();
            doneA.get(5, TimeUnit.SECONDS);
            SwingUtilities.invokeAndWait(() -> { }); // 대기 중인 EDT 작업 비우기

            assertEquals(List.of("B"), onEdtGet(store::current));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void databaseGateCancelsWithoutInterrupt() throws Exception {
        assertCancelInterrupts(RequestGate.forDatabase(), false);
    }

    @Test
    void networkGateCancelsWithInterrupt() throws Exception {
        assertCancelInterrupts(RequestGate.forNetwork(), true);
    }

    @Test
    void cancelCurrentInvalidatesOutstandingToken() {
        var gate = RequestGate.forDatabase();
        long token = gate.nextToken();
        gate.cancelCurrent();
        assertFalse(gate.isLatest(token));
    }

    private static void assertCancelInterrupts(RequestGate gate, boolean expectInterrupt) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        var started = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        var interrupted = new AtomicBoolean();
        try {
            gate.nextToken();
            Future<?> running = pool.submit(() -> {
                started.countDown();
                try {
                    Thread.sleep(2_000);
                } catch (InterruptedException e) {
                    interrupted.set(true);
                }
                finished.countDown();
            });
            gate.track(running);
            assertTrue(started.await(5, TimeUnit.SECONDS));

            gate.nextToken();

            assertTrue(running.isCancelled());
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            assertEquals(expectInterrupt, interrupted.get());
        } finally {
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static <T> T onEdtGet(java.util.function.Supplier<T> supplier) throws Exception {
        List<T> box = new ArrayList<>(1);
        SwingUtilities.invokeAndWait(() -> box.add(supplier.get()));
        return box.get(0);
    }
}
