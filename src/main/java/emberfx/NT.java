package emberfx;

import edu.wpi.first.networktables.BooleanPublisher;
import edu.wpi.first.networktables.BooleanSubscriber;
import edu.wpi.first.networktables.DoublePublisher;
import edu.wpi.first.networktables.DoubleSubscriber;
import edu.wpi.first.networktables.NetworkTableEvent;
import edu.wpi.first.networktables.NetworkTableInstance;
import edu.wpi.first.networktables.StringPublisher;
import emberfx.structs.StructRegistry;
import emberfx.structs.StructSubscriber;

import java.util.function.Consumer;

/**
 * The dashboard's NetworkTables connection, plus short helpers for the subscribers and publishers
 * tiles and modules use most. Anything else is available through {@link #instance()}.
 */
public final class NT {
    private static final NetworkTableInstance INSTANCE = NetworkTableInstance.getDefault();
    private static final String CLIENT_NAME = "EmberFX";
    private static final StructRegistry STRUCTS = new StructRegistry();

    static {
        STRUCTS.listen(INSTANCE); // struct schemas, so struct topics (Pose2d, SwerveModuleState[], ...) can be decoded
    }

    private NT() {}

    /** The NetworkTables instance, for anything the helpers below don't cover. */
    public static NetworkTableInstance instance() {
        return INSTANCE;
    }

    /** Connect to a robot or simulator at this address, dropping any current connection. */
    public static void startClient(String server) {
        INSTANCE.stopClient();
        INSTANCE.setServer(server); // no stopDSClient: stopClient drops the client and its DS client with it
        INSTANCE.startClient4(CLIENT_NAME);
    }

    /**
     * Connect to a team's robot: tries 10.TE.AM.2, USB (172.22.11.2) and mDNS (roboRIO-TEAM-FRC.local),
     * and uses the address the Driver Station reports when it's running.
     */
    public static void startClientTeam(int team) {
        INSTANCE.stopClient();
        INSTANCE.setServerTeam(team);
        INSTANCE.startClient4(CLIENT_NAME);
        INSTANCE.startDSClient(); // only acts on an existing client, so after startClient4
    }

    public static void stopClient() {
        INSTANCE.stopClient();
    }

    public static boolean isConnected() {
        return INSTANCE.isConnected();
    }

    /** Called with true on connect and false on disconnect, and right away if already connected. */
    public static void onConnectionChange(Consumer<Boolean> listener) {
        INSTANCE.addConnectionListener(true, event -> listener.accept(event.is(NetworkTableEvent.Kind.kConnected)));
    }

    /** Struct schemas the robot has published, for decoding struct topics. */
    public static StructRegistry structs() {
        return STRUCTS;
    }

    /** Decoded values of a struct topic ("struct:Pose2d", "struct:SwerveModuleState[]", ...). */
    public static StructSubscriber subStruct(String topic) {
        return new StructSubscriber(INSTANCE, STRUCTS, topic);
    }

    public static DoubleSubscriber subDouble(String topic, double defaultValue) {
        return INSTANCE.getDoubleTopic(topic).subscribe(defaultValue);
    }

    public static BooleanSubscriber subBool(String topic, boolean defaultValue) {
        return INSTANCE.getBooleanTopic(topic).subscribe(defaultValue);
    }

    public static DoublePublisher pubDouble(String topic) {
        return INSTANCE.getDoubleTopic(topic).publish();
    }

    public static BooleanPublisher pubBool(String topic) {
        return INSTANCE.getBooleanTopic(topic).publish();
    }

    public static StringPublisher pubString(String topic) {
        return INSTANCE.getStringTopic(topic).publish();
    }
}
