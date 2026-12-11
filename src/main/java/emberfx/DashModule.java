package emberfx;

import java.util.List;

/**
 * A team plugin, loaded from a jar in ~/.emberfx/modules/. It can add tile types, tabs,
 * header items and menu entries through the ModuleContext it gets in start().
 *
 * The jar lists its class in META-INF/services/emberfx.DashModule. See MODULES.md and examples/.
 */
public interface DashModule {
    /** The module API this app offers. Raised only when a change would break modules built before it. */
    int API_VERSION = 1;

    /** Stable id, used as the config key. Lowercase with dashes, e.g. "shooter-tuning". */
    String id();

    /** Shown in Settings. */
    String name();

    /**
     * The API version this module was built against. Override it as
     * {@code return DashModule.API_VERSION;}: javac copies the constant into the module, so it records
     * the version at build time. A module that doesn't override this counts as version 1.
     */
    default int apiVersion() { return 1; }

    /** Whether the module is on before the user changes it in Settings. */
    default boolean enabledByDefault() { return true; }

    /** Topics the module reads or writes, plus its other settings. Edited in Menu > Module settings. */
    default List<Setting> settings() { return List.of(); }

    /**
     * Register tile types and build UI. Called once, on the JavaFX thread, only when the module is enabled.
     * Anything written to the robot must be safe to lose: publish a safe value first, and expect the
     * topic to disappear when the dashboard disconnects.
     */
    void start(ModuleContext ctx);
}
