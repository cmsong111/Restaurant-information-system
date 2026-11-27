package org.example.rsis.bootstrap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppExecutorsTest {

    private AppExecutors executors;

    @AfterEach
    void tearDown() throws InterruptedException {
        if (executors != null) {
            executors.awaitShutdown(1, TimeUnit.SECONDS);
        }
    }

    @Test
    void fullReadQueueRejectsInsteadOfSilentlyDropping() throws InterruptedException {
        executors = new AppExecutors(new AppExecutors.Sizes(1, 1, 4, 1, 1));
        var block = new CountDownLatch(1);
        executors.dbRead().submit(() -> awaitQuietly(block));   // 실행 중
        executors.dbRead().submit(() -> { });                    // 큐 1칸

        assertThrows(RejectedExecutionException.class, () -> executors.dbRead().submit(() -> { }));
        block.countDown();
    }

    @Test
    void rejectsNewWorkAfterShutdownBegins() {
        executors = new AppExecutors();
        executors.beginShutdown();

        assertTrue(executors.isShuttingDown());
        assertThrows(RejectedExecutionException.class, () -> executors.dbRead().submit(() -> { }));
        assertThrows(RejectedExecutionException.class, () -> executors.dbWrite().submit(() -> { }));
        assertThrows(RejectedExecutionException.class, () -> executors.http().submit(() -> { }));
    }

    @Test
    void shutdownWaitsForQueuedWrites() throws InterruptedException {
        executors = new AppExecutors();
        var firstStarted = new CountDownLatch(1);
        var secondDone = new AtomicBoolean();
        executors.dbWrite().submit(() -> {
            firstStarted.countDown();
            sleepQuietly(200);
        });
        executors.dbWrite().submit(() -> secondDone.set(true));
        assertTrue(firstStarted.await(5, TimeUnit.SECONDS));

        assertTrue(executors.awaitShutdown(5, TimeUnit.SECONDS));
        assertTrue(secondDone.get(), "큐에 있던 쓰기 작업까지 끝나야 한다");
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
