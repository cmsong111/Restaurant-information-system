package org.example.rsis.bootstrap;

import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseBootstrapTest {

    @TempDir
    Path tempDir;

    @Test
    void opensNewFileDatabaseAndReopensIt() {
        AppPaths paths = new AppPaths(tempDir.resolve("h2").resolve("rsis-test"), tempDir.resolve("home"));

        EntityManagerFactory first = new DatabaseBootstrap(paths, List.of()).open();
        try {
            assertTrue(first.isOpen());
        } finally {
            first.close();
        }
        assertTrue(Files.exists(paths.databaseFile()), "H2 파일이 생성되어야 한다");

        EntityManagerFactory second = new DatabaseBootstrap(paths, List.of()).open();
        try {
            assertTrue(second.isOpen());
        } finally {
            second.close();
        }
    }

    @Test
    void classifiesH2LockErrorCode() {
        var locked = new RuntimeException("wrap", new SQLException("locked", "HY000", 90020));
        var other = new RuntimeException("wrap", new SQLException("syntax", "42000", 42001));

        assertTrue(DatabaseBootstrap.isLockedOrReadOnly(locked));
        assertFalse(DatabaseBootstrap.isLockedOrReadOnly(other));
    }
}
