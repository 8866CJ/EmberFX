package emberfx.topics;

import emberfx.config.Config;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Every topic the user can pick: live ones from the robot plus ones found in the linked robot project. */
public final class Topics {
    private static final System.Logger LOG = System.getLogger(Topics.class.getName());
    private static final long SCAN_REUSE_MS = 10_000;
    private static String scannedProject = "";
    private static long scannedAt;
    private static List<FoundTopic> scanned = List.of();
    private static boolean scanning; // a cachedFromProject() scan thread is running
    private static int rescans;
    private static final Object SCAN = new Object();

    private Topics() {}

    /** One entry per path, sorted. Live data wins for the type; the code tells whether the robot reads it. */
    public static List<FoundTopic> all() { return merge(fromProject(), LiveTopics.list()); }

    /** Only what the robot publishes right now: instant, never touches the project folder. */
    public static List<FoundTopic> live() { return merge(List.of(), LiveTopics.list()); }

    static List<FoundTopic> merge(List<FoundTopic> project, List<FoundTopic> liveTopics) {
        Map<String, FoundTopic> byPath = new TreeMap<>();
        for (FoundTopic t : project) byPath.put(t.path(), t);
        for (FoundTopic live : liveTopics) {
            FoundTopic code = byPath.get(live.path());
            byPath.put(live.path(), code == null ? live
                : new FoundTopic(live.path(), live.type(), "robot, " + code.source(), code.robotReads()));
        }
        return new ArrayList<>(byPath.values());
    }

    /**
     * Topics in the linked robot project's code, or none if no project is linked or it can't be read.
     * A scan is reused for a few seconds, because the Topics panel and Browse ask often and a big folder is slow.
     * Waits for a scan in progress, so call it off the FX thread; the FX thread uses {@link #cachedFromProject()}.
     */
    public static List<FoundTopic> fromProject() {
        String project = Config.robotProject();
        if (project.isEmpty()) return List.of();
        synchronized (SCAN) { // one scan at a time; a caller that waited reuses its result
            synchronized (Topics.class) {
                if (fresh(project)) return scanned;
            }
            int epoch;
            synchronized (Topics.class) { epoch = rescans; }
            List<FoundTopic> found;
            try {
                found = List.copyOf(ProjectScanner.scan(Path.of(project))); // outside the class lock: readers never wait on the walk
            } catch (IOException | RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Couldn't scan the robot project at " + project, e);
                found = List.of();
            }
            synchronized (Topics.class) {
                scanned = found;
                scannedProject = project;
                scannedAt = epoch == rescans ? System.currentTimeMillis() : 0; // a rescan asked for mid-walk still counts
            }
            return found;
        }
    }

    /**
     * The last known project topics, right away (none until the first scan finishes). Starts a background scan
     * when they're stale, so the next call has fresh ones. Safe on the FX thread.
     */
    public static List<FoundTopic> cachedFromProject() {
        String project = Config.robotProject();
        if (project.isEmpty()) return List.of();
        synchronized (Topics.class) {
            if (!fresh(project) && !scanning) {
                scanning = true;
                Thread t = new Thread(() -> {
                    try {
                        fromProject();
                    } finally {
                        synchronized (Topics.class) { scanning = false; }
                    }
                }, "topic-scan");
                t.setDaemon(true);
                t.start();
            }
            return project.equals(scannedProject) ? scanned : List.of();
        }
    }

    /** {@link #all()} without waiting for a scan, for the FX thread. */
    public static List<FoundTopic> allCached() { return merge(cachedFromProject(), LiveTopics.list()); }

    private static boolean fresh(String project) {
        return project.equals(scannedProject) && System.currentTimeMillis() - scannedAt < SCAN_REUSE_MS;
    }

    /** Scan the project again on the next request, e.g. after Refresh or linking a project. */
    public static synchronized void rescanProject() {
        scannedAt = 0;
        rescans++;
    }
}
