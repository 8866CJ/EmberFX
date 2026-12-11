package emberfx.app;

import edu.wpi.first.networktables.MultiSubscriber;
import edu.wpi.first.networktables.NetworkTableEvent;
import edu.wpi.first.networktables.NetworkTableInstance;
import edu.wpi.first.networktables.PubSubOption;
import edu.wpi.first.util.datalog.DataLogBackgroundWriter;
import emberfx.NT;
import emberfx.config.Config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Records everything the robot publishes to a .wpilog file (opens in AdvantageScope).
 * A new file starts on a connection, but a drop shorter than {@link #REJOIN_SECONDS} keeps writing to
 * the same file (a flaky match stays one log). When the Field Management System was attached, the
 * file is renamed after it closes to carry the event and match, e.g. frc1234_20260314_101500_casj_Q12.wpilog.
 * Old logs beyond {@link #MAX_BYTES} are deleted, oldest first.
 */
public final class SessionLog {
    public static final Path DIR = Config.DIR.resolve("logs");
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final double FLUSH_PERIOD_SECONDS = 0.25;
    private static final long REJOIN_SECONDS = 60;
    /** Total size of the log folder kept; a full-rate log is tens of MB per match. */
    private static final long MAX_BYTES = 2L << 30;
    private static final int FMS_ATTACHED = 0x10; // FMSControlData bit
    private static final String[] MATCH_TYPES = {"", "P", "Q", "E"}; // as in MatchTimerTile
    private static final System.Logger LOG = System.getLogger(SessionLog.class.getName());

    /** All file work runs here, one task at a time, so a close never blocks the NetworkTables listener thread and stays ordered with the next start. */
    private static final ScheduledThreadPoolExecutor IO = new ScheduledThreadPoolExecutor(1, r -> {
        Thread t = new Thread(r, "session-log");
        t.setDaemon(true);
        return t;
    });

    static {
        IO.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
    }

    private static MultiSubscriber everything;
    private static int entryLogger, connectionLogger, fmsListener;
    private static volatile String currentFile; // null when not recording (also while dropped)
    // Touched on the IO thread only:
    private static DataLogBackgroundWriter writer;
    private static String openFile;
    private static LocalDateTime openedAt;
    private static ScheduledFuture<?> pendingClose;
    // FMS info latched while connected (NT forgets the robot's topics on disconnect); reset per file.
    private static volatile String fmsEvent = "";
    private static volatile int fmsType, fmsNumber, fmsControl;

    private SessionLog() {}

    /** Start logging on every connection. Call once at startup, before connecting. */
    public static synchronized void install() {
        // sendAll: receive every value the robot publishes, not just the latest one per update.
        everything = new MultiSubscriber(NT.instance(), new String[] {""},
            PubSubOption.sendAll(true), PubSubOption.keepDuplicates(true));
        fmsListener = NT.instance().addListener(new String[] {"/FMSInfo/"},
            EnumSet.of(NetworkTableEvent.Kind.kValueAll, NetworkTableEvent.Kind.kImmediate), event -> {
                if (event.valueData == null || !NT.isConnected()) return; // not a replay's values
                var v = event.valueData.value;
                String topic = event.valueData.getTopic().getName();
                if (topic.endsWith("/EventName") && v.isString()) fmsEvent = v.getString();
                else if (v.isInteger()) {
                    if (topic.endsWith("/MatchType")) fmsType = (int) v.getInteger();
                    else if (topic.endsWith("/MatchNumber")) fmsNumber = (int) v.getInteger();
                    else if (topic.endsWith("/FMSControlData")) fmsControl |= (int) v.getInteger() & FMS_ATTACHED;
                }
            });
        NT.instance().addConnectionListener(true, event -> {
            if (event.is(NetworkTableEvent.Kind.kConnected)) run(SessionLog::start);
            else if (event.is(NetworkTableEvent.Kind.kDisconnected)) run(SessionLog::dropped);
        });
    }

    /** Name of the file being written, or null when not connected. */
    public static String currentFile() {
        return currentFile;
    }

    /** Close the file now instead of waiting out the rejoin window (a replay is about to publish locally). */
    public static void endNow() {
        run(SessionLog::stop);
    }

    /** The team's file prefix, read when a file starts so a team saved in Settings applies to the next one. */
    private static String prefix() {
        return Config.team() > 0 ? "frc" + Config.team() : "emberfx";
    }

    private static void run(Runnable r) {
        try {
            IO.execute(r);
        } catch (RejectedExecutionException e) {
            // exiting: shutdown() closes the file
        }
    }

    /** Finish the current file. Call on exit. */
    public static void shutdown() {
        IO.execute(SessionLog::stop);
        IO.shutdown(); // runs the stop above; a waiting rejoin timer is dropped
        try {
            IO.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (everything != null) everything.close();
        if (fmsListener != 0) NT.instance().removeListener(fmsListener);
    }

    private static void start() {
        if (pendingClose != null) pendingClose.cancel(false);
        pendingClose = null;
        if (writer != null) { // back within the rejoin window: same file
            currentFile = openFile;
            return;
        }
        try {
            Files.createDirectories(DIR);
        } catch (IOException e) {
            LOG.log(System.Logger.Level.ERROR, "Can't create " + DIR + "; not logging this session", e);
            return;
        }
        openedAt = LocalDateTime.now();
        fmsEvent = "";
        fmsType = fmsNumber = fmsControl = 0;
        openFile = fileName(prefix(), openedAt, null, 0, 0);
        writer = new DataLogBackgroundWriter(DIR.toString(), openFile, FLUSH_PERIOD_SECONDS);
        entryLogger = NT.instance().startEntryDataLog(writer, "", "NT:");
        connectionLogger = NT.instance().startConnectionDataLog(writer, "NTConnection");
        currentFile = openFile;
        prune(DIR, DIR.resolve(openFile), MAX_BYTES);
    }

    /** The robot went away: stop showing REC, and close the file unless it comes back soon. */
    private static void dropped() {
        currentFile = null;
        if (writer != null && pendingClose == null)
            pendingClose = IO.schedule(SessionLog::stop, REJOIN_SECONDS, TimeUnit.SECONDS);
    }

    private static void stop() {
        if (pendingClose != null) pendingClose.cancel(false);
        pendingClose = null;
        currentFile = null;
        if (writer == null) return;
        NetworkTableInstance.stopEntryDataLog(entryLogger);
        NetworkTableInstance.stopConnectionDataLog(connectionLogger);
        writer.close();
        writer = null;
        boolean fms = (fmsControl & FMS_ATTACHED) != 0;
        String name = fileName(prefix(), openedAt, fms ? fmsEvent : null, fms ? fmsType : 0, fms ? fmsNumber : 0);
        if (name.equals(openFile)) return;
        try {
            Files.move(DIR.resolve(openFile), DIR.resolve(name));
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Couldn't rename " + openFile + " to " + name, e);
        }
    }

    /** prefix_time.wpilog, or prefix_time_event_Q12.wpilog when the match is known (type 1 P, 2 Q, 3 E). Public for tests. */
    public static String fileName(String prefix, LocalDateTime time, String event, int matchType, int matchNumber) {
        StringBuilder sb = new StringBuilder(prefix).append('_').append(time.format(FILE_TIME));
        if (matchType > 0 && matchType < MATCH_TYPES.length && matchNumber > 0) {
            String e = event == null ? "" : event.replaceAll("[^A-Za-z0-9-]", "");
            if (e.length() > 24) e = e.substring(0, 24);
            if (!e.isEmpty()) sb.append('_').append(e);
            sb.append('_').append(MATCH_TYPES[matchType]).append(matchNumber);
        }
        return sb.append(".wpilog").toString();
    }

    /** Delete the oldest .wpilog files in dir until they total at most maxBytes; never the file keep. Public for tests. */
    public static void prune(Path dir, Path keep, long maxBytes) {
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> logs = files.filter(p -> p.getFileName().toString().endsWith(".wpilog"))
                .sorted(Comparator.comparingLong(SessionLog::modified)).toList(); // oldest first
            long total = logs.stream().mapToLong(SessionLog::size).sum();
            for (Path p : logs) {
                if (total <= maxBytes) break;
                if (p.equals(keep)) continue;
                long size = size(p);
                try {
                    Files.delete(p);
                    total -= size;
                } catch (IOException e) {
                    LOG.log(System.Logger.Level.WARNING, "Couldn't delete old log " + p, e);
                }
            }
        } catch (IOException e) {
            LOG.log(System.Logger.Level.WARNING, "Couldn't prune old logs in " + dir, e);
        }
    }

    private static long size(Path p) {
        try {
            return Files.size(p);
        } catch (IOException e) {
            return 0;
        }
    }

    private static long modified(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
