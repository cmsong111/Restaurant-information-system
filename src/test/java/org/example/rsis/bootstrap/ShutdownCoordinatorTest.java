package org.example.rsis.bootstrap;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShutdownCoordinatorTest {

    @Test
    void runsStepsInOrderOnceAndContinuesAfterFailure() {
        List<String> ran = new ArrayList<>();
        var coordinator = new ShutdownCoordinator()
                .register("block", () -> ran.add("block"))
                .register("http", () -> {
                    ran.add("http");
                    throw new IllegalStateException("boom");
                })
                .register("executors", () -> ran.add("executors"))
                .register("db", () -> ran.add("db"));

        assertTrue(coordinator.shutdown());
        assertFalse(coordinator.shutdown(), "두 번째 호출은 아무것도 하지 않는다");

        assertEquals(List.of("block", "http", "executors", "db"), ran);
    }

    @Test
    void cannotRegisterAfterShutdownStarted() {
        var coordinator = new ShutdownCoordinator();
        coordinator.shutdown();

        assertThrows(IllegalStateException.class, () -> coordinator.register("late", () -> { }));
    }
}
