package org.example.rsis.bootstrap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 앱 종료 단계를 등록 순서대로 한 번만 실행한다.
 *
 * <p>권장 등록 순서: 신규 작업 차단 → 화면 구독·동기화 취소 → HTTP·지도 정리 → 실행기 종료 → DB 종료.
 * 한 단계가 실패해도 다음 단계는 계속 실행한다(특히 마지막 DB 종료가 반드시 실행되게).
 *
 * <p>창 닫기에서는 {@link #startAsync(Runnable)}로 별도 스레드에서 실행한다. EDT에서 대기하지 않는다.
 * JVM 종료 훅은 {@link #installShutdownHook(Runnable)}으로 등록하며, 정상 종료가 이미 시작됐으면 아무것도 하지 않는다.
 */
public final class ShutdownCoordinator {

    @FunctionalInterface
    public interface Step {
        void run() throws Exception;
    }

    private record NamedStep(String name, Step step) {
    }

    private static final Logger log = LoggerFactory.getLogger(ShutdownCoordinator.class);

    private final List<NamedStep> steps = new ArrayList<>();
    private final AtomicBoolean started = new AtomicBoolean();

    public synchronized ShutdownCoordinator register(String name, Step step) {
        if (started.get()) {
            throw new IllegalStateException("종료가 이미 시작되어 단계를 추가할 수 없습니다: " + name);
        }
        steps.add(new NamedStep(name, step));
        return this;
    }

    public boolean isStarted() {
        return started.get();
    }

    /**
     * 등록된 단계를 현재 스레드에서 실행한다. 두 번째 호출부터는 아무것도 하지 않는다.
     *
     * @return 이번 호출에서 실제로 실행했으면 true
     */
    public boolean shutdown() {
        if (!started.compareAndSet(false, true)) {
            return false;
        }
        List<NamedStep> snapshot;
        synchronized (this) {
            snapshot = List.copyOf(steps);
        }
        for (NamedStep step : snapshot) {
            long startedAt = System.nanoTime();
            try {
                step.step().run();
                log.info("종료 단계 완료: {} ({} ms)", step.name(), (System.nanoTime() - startedAt) / 1_000_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("종료 단계 중단됨: {}", step.name(), e);
            } catch (Exception e) {
                log.error("종료 단계 실패, 다음 단계를 계속합니다: {}", step.name(), e);
            }
        }
        return true;
    }

    /** {@code rsis-shutdown} 스레드에서 종료를 실행하고 끝나면 {@code onFinished}를 호출한다. */
    public Thread startAsync(Runnable onFinished) {
        Thread thread = new Thread(() -> {
            shutdown();
            onFinished.run();
        }, "rsis-shutdown");
        thread.start();
        return thread;
    }

    /**
     * OS 종료·콘솔 강제 종료 대비. 정상 종료 경로가 시작되지 않았을 때만 {@code emergencyStep}(DB 종료 등)을 실행한다.
     * 종료 훅에서는 EDT·JavaFX 작업 완료를 기다리지 않는다.
     */
    public void installShutdownHook(Runnable emergencyStep) {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (started.compareAndSet(false, true)) {
                log.warn("정상 종료 절차 없이 JVM이 종료되어 비상 종료 단계를 실행합니다");
                emergencyStep.run();
            }
        }, "rsis-shutdown-hook"));
    }
}
