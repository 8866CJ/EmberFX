package emberfx.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionLogTest {
    private static final LocalDateTime T = LocalDateTime.of(2026, 3, 14, 10, 15, 0);

    @Test
    void namesCarryTheMatchOnlyWhenKnown() {
        assertEquals("frc1_20260314_101500.wpilog", SessionLog.fileName("frc1", T, null, 0, 0));
        assertEquals("frc1_20260314_101500.wpilog", SessionLog.fileName("frc1", T, "casj", 2, 0));
        assertEquals("frc1_20260314_101500_casj_Q12.wpilog", SessionLog.fileName("frc1", T, "casj", 2, 12));
        assertEquals("frc1_20260314_101500_P3.wpilog", SessionLog.fileName("frc1", T, "", 1, 3));
        assertEquals("frc1_20260314_101500_E1.wpilog", SessionLog.fileName("frc1", T, "///", 3, 1));
    }

    @Test
    void eventNamesAreMadeFilesystemSafe() {
        assertEquals("frc1_20260314_101500_SiliconValleyRegional_Q5.wpilog",
            SessionLog.fileName("frc1", T, "Silicon Valley: <Regional>/\\*?", 2, 5));
    }

    @Test
    void pruneDeletesOldestFirstAndNeverTheKeptFile(@TempDir Path dir) throws IOException {
        Path a = log(dir, "a.wpilog", 100, 1000), b = log(dir, "b.wpilog", 100, 2000), c = log(dir, "c.wpilog", 100, 3000);
        Path other = log(dir, "notes.txt", 100, 0);
        SessionLog.prune(dir, c, 150);
        assertFalse(Files.exists(a));
        assertFalse(Files.exists(b));
        assertTrue(Files.exists(c));
        assertTrue(Files.exists(other));
    }

    @Test
    void pruneSparesTheKeptFileEvenWhenOldest(@TempDir Path dir) throws IOException {
        Path old = log(dir, "old.wpilog", 100, 1000), mid = log(dir, "mid.wpilog", 100, 2000);
        SessionLog.prune(dir, old, 100);
        assertTrue(Files.exists(old));
        assertFalse(Files.exists(mid));
    }

    private static Path log(Path dir, String name, int bytes, long modified) throws IOException {
        Path p = dir.resolve(name);
        Files.write(p, new byte[bytes]);
        Files.setLastModifiedTime(p, FileTime.fromMillis(modified));
        return p;
    }
}
