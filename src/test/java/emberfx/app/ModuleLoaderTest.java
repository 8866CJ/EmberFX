package emberfx.app;

import emberfx.DashModule;
import emberfx.ModuleContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModuleLoaderTest {
    private static DashModule version(int v) {
        return new DashModule() {
            public String id() { return "m"; }
            public String name() { return "M"; }
            public int apiVersion() { return v; }
            public void start(ModuleContext ctx) {}
        };
    }

    @Test void olderAndCurrentLoad() {
        assertNull(ModuleLoader.incompatible(version(DashModule.API_VERSION)));
        assertNull(ModuleLoader.incompatible(version(0)));
    }

    @Test void newerIsSkippedWithMessage() {
        String why = ModuleLoader.incompatible(version(DashModule.API_VERSION + 1));
        assertNotNull(why);
        assertTrue(why.contains("\"m\""));
    }
}
