package emberfx.app;

import javafx.geometry.Rectangle2D;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MainAppTest {
    @Test
    void secondInstanceIsRefused(@TempDir Path dir) {
        Path lock = dir.resolve(".lock");
        assertTrue(MainApp.acquireInstanceLock(lock));
        assertFalse(MainApp.acquireInstanceLock(lock));
    }

    @Test
    void savedWindowIsPulledOntoTheScreen() {
        Rectangle2D screen = new Rectangle2D(0, 0, 1920, 1040);
        assertEquals(new Rectangle2D(100, 50, 800, 600), MainApp.fitTo(new Rectangle2D(100, 50, 800, 600), screen));
        assertEquals(new Rectangle2D(1120, 440, 800, 600), MainApp.fitTo(new Rectangle2D(1800, 900, 800, 600), screen)); // hanging off the corner
        assertEquals(new Rectangle2D(0, 0, 1920, 1040), MainApp.fitTo(new Rectangle2D(-5, -5, 5000, 5000), screen));     // bigger than the screen
    }
}
