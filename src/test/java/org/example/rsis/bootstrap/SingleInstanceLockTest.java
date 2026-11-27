package org.example.rsis.bootstrap;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SingleInstanceLockTest {

    @TempDir
    Path tempDir;

    @Test
    void secondAcquireFailsUntilFirstIsReleased() throws IOException {
        Path lockFile = tempDir.resolve("home").resolve("app.lock");

        var first = SingleInstanceLock.tryAcquire(lockFile);
        assertTrue(first.isPresent());
        assertTrue(SingleInstanceLock.tryAcquire(lockFile).isEmpty(), "이미 잠긴 동안에는 두 번째 획득이 실패해야 한다");

        first.get().close();
        var again = SingleInstanceLock.tryAcquire(lockFile);
        assertTrue(again.isPresent(), "해제 후에는 다시 획득할 수 있어야 한다");
        again.get().close();
    }
}
