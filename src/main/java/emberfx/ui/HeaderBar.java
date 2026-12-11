package emberfx.ui;

import emberfx.NT;
import emberfx.app.SessionLog;
import emberfx.config.Config;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.List;

/**
 * The bar above the page: the tab's name (with an Editing badge in edit mode), team module items,
 * the REC label while a log file is being written, the robot address picker and the connection pill.
 */
final class HeaderBar extends HBox {
    private static final String LOCALHOST = "127.0.0.1";
    private static final String CUSTOM = "Custom...";
    private static final PseudoClass CONNECTED = PseudoClass.getPseudoClass("connected");
    private static final char RECORD_DOT = (char) 0x25CF;
    private static final String[] KINDS = {"physical", "localhost", "custom"}; // saved in config.json as robotTarget

    private final Label recording = Style.styled(new Label(), "recording");
    private final Label status = Style.styled(new Label("Disconnected"), "status-pill");

    private final Label pageTitle = Style.styled(new Label(), "page-title");
    private final Label editing = Style.styled(new Label("Editing"), "badge");
    private static final PseudoClass REPLAY = PseudoClass.getPseudoClass("replay");
    private final ComboBox<String> target;
    private final TextField customHost;
    private Runnable connect;
    private boolean replaying;
    private boolean selecting; // the picker is being rebuilt or restored: don't connect for each change
    private int team = Config.team();
    private int drops;            // this session; click the pill to reset
    private boolean everConnected; // since the target was last (re)connected
    private long lostAt;           // System.nanoTime() of the drop, 0 while connected

    HeaderBar(Node moduleItems) {
        getStyleClass().add("toolbar-bar");
        recording.setTooltip(new Tooltip("Logs save to " + SessionLog.DIR));
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        TextField customHost = new TextField();
        target = robotPicker(customHost);
        this.customHost = customHost;
        getChildren().addAll(pageTitle, editing, spacer, moduleItems, recording, customHost, target, status);

        status.setOnMouseClicked(e -> {
            drops = 0;
            showStatus(NT.isConnected());
        });
        NT.onConnectionChange(connected -> Platform.runLater(() -> {
            if (connected) {
                everConnected = true;
                lostAt = 0;
            } else if (everConnected && lostAt == 0) {
                lostAt = System.nanoTime();
                if (!replaying) drops++;
            }
            if (replaying) return; // the pill says Replay until the replay ends
            showStatus(connected);
        }));
    }

    private void showStatus(boolean connected) {
        if (replaying) return;
        status.setText(pillText(connected, drops));
        status.setTooltip(drops > 0 ? new Tooltip("Connection drops this session. Click to reset.") : null);
        status.pseudoClassStateChanged(CONNECTED, connected);
    }

    /** "Connected", "Connected \u00b7 3 drops" once the link has dropped, or "Disconnected". */
    static String pillText(boolean connected, int drops) {
        if (!connected) return "Disconnected";
        return drops == 0 ? "Connected" : "Connected \u00b7 " + drops + (drops == 1 ? " drop" : " drops");
    }

    /** M:SS, or H:MM:SS from an hour. */
    static String elapsed(long seconds) {
        long s = Math.max(0, seconds);
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    /** The text of the banner over the page, or null when it's hidden (connected, or replaying). */
    static String bannerText(boolean connected, boolean replay, boolean noTeam, boolean everConnected, long lostSeconds, String target) {
        if (connected || replay) return null;
        if (noTeam) return "No team number set \u2014 open Settings";
        return everConnected ? "NO ROBOT DATA " + elapsed(lostSeconds) : "Not connected to " + target;
    }

    /** What the banner says right now; null to hide it. */
    String bannerText() {
        long lost = lostAt == 0 ? 0 : (System.nanoTime() - lostAt) / 1_000_000_000L;
        return bannerText(NT.isConnected(), replaying, noTeam(), everConnected, lost, targetName());
    }

    /** True when the connection dropped, not just never came up: the banner turns red. */
    boolean connectionLost() { return everConnected && !noTeam(); }

    /** Physical Robot is picked but Settings has no team number. */
    boolean noTeam() { return selected() == 0 && team <= 0; }

    private String targetName() {
        int i = selected();
        return i == 0 ? "team " + team : i == 1 ? LOCALHOST : customHost.getText().trim();
    }

    private int selected() { return Math.max(0, target.getSelectionModel().getSelectedIndex()); }

    /** Show which tab is up and whether the layout can be edited. */
    void setPage(String name, boolean editable) {
        pageTitle.setText(name);
        editing.setVisible(editable);
    }

    /**
     * Replay mode on (with the log's name) or off (null). While on, the robot picker is disabled and the
     * pill says Replay; turning it off reconnects to the robot picked in the picker.
     */
    void setReplay(String source) {
        replaying = source != null;
        target.setDisable(replaying);
        customHost.setDisable(replaying);
        status.pseudoClassStateChanged(REPLAY, replaying);
        status.pseudoClassStateChanged(CONNECTED, false);
        status.setText(replaying ? "Replay" : "Disconnected");
        status.setTooltip(replaying ? new Tooltip("Replaying " + source) : null);
        if (!replaying) connect.run();
    }

    /** Refresh the REC label. Called every frame. */
    void update() {
        String file = SessionLog.currentFile();
        recording.setText(file == null ? "" : RECORD_DOT + " REC " + file);
    }

    /** The picker entry for the saved target kind (physical, localhost, custom); physical when unknown. */
    static int kindIndex(String kind) {
        for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(kind)) return i;
        return 0;
    }

    private List<String> entries() {
        return List.of(team > 0 ? "Physical Robot (team " + team + ")" : "Physical Robot (set team in Settings)",
            "Localhost (" + LOCALHOST + ")", CUSTOM);
    }

    /** Settings saved a team number: rebuild the picker's labels, and reconnect if the robot is what's picked. */
    void refreshTeam() {
        if (team == Config.team()) return;
        team = Config.team();
        int i = selected();
        selecting = true;
        target.getItems().setAll(entries());
        target.getSelectionModel().select(i);
        selecting = false;
        customHost.setPromptText(hostPrompt());
        if (i == 0 && !replaying) connect.run(); // while replaying, the new team is used when the replay ends
    }

    private String hostPrompt() { return "Enter host, ex: " + (team > 0 ? DashboardView.robotHost(team) : "10.0.0.2"); }

    /**
     * The robot address picker: the team's roboRIO (found by team number, USB, mDNS or the Driver Station),
     * the local simulator, or a typed address. Choosing an entry connects right away; a custom address
     * connects when Enter is pressed. The choice is remembered.
     */
    private ComboBox<String> robotPicker(TextField customHost) {
        ComboBox<String> target = new ComboBox<>(FXCollections.observableArrayList(entries()));
        target.setPrefWidth(230);
        customHost.setPromptText(hostPrompt());
        customHost.setPrefWidth(200);
        customHost.managedProperty().bind(customHost.visibleProperty());
        customHost.setVisible(false);

        connect = () -> {
            everConnected = false; // a new target starts fresh: "Not connected", not "NO ROBOT DATA"
            lostAt = 0;
            int i = target.getSelectionModel().getSelectedIndex();
            remember(i, customHost.getText().trim());
            if (i == 0) {
                if (team > 0) NT.startClientTeam(team);
            } else {
                String host = i == 1 ? LOCALHOST : customHost.getText().trim();
                if (!host.isEmpty()) NT.startClient(host);
            }
        };
        target.valueProperty().addListener((obs, oldValue, newValue) -> {
            if (selecting) return;
            customHost.setVisible(CUSTOM.equals(newValue));
            if (customHost.isVisible()) customHost.requestFocus(); // type the address, then Enter connects
            else connect.run();
        });
        customHost.setOnAction(e -> connect.run());
        customHost.setText(Config.root().path("robotHost").asText(""));
        selecting = true;
        target.getSelectionModel().select(kindIndex(Config.root().path("robotTarget").asText()));
        selecting = false;
        customHost.setVisible(target.getSelectionModel().getSelectedIndex() == 2);
        connect.run();
        return target;
    }

    /** Save the picker's choice, only when it changed. */
    private static void remember(int kind, String host) {
        var root = Config.root();
        if (KINDS[kind].equals(root.path("robotTarget").asText()) && host.equals(root.path("robotHost").asText())) return;
        root.put("robotTarget", KINDS[kind]).put("robotHost", host);
        Config.save();
    }
}
