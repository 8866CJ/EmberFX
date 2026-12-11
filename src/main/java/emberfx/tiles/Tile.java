package emberfx.tiles;

import edu.wpi.first.networktables.Subscriber;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

import java.util.ArrayList;
import java.util.List;

/**
 * Base class for every tile: a rounded card with a title on top and the tile's content in the center.
 *
 * To make a new kind of tile, extend this, build your controls in the constructor, put them in
 * setCenter(...), and refresh them in update(). Wrap every NetworkTables subscriber and publisher
 * in track(...) so they are closed when the tile is removed. See TextTile for the smallest example.
 */
public abstract class Tile extends BorderPane {
    private static final System.Logger LOG = System.getLogger(Tile.class.getName());

    protected final TileConfig config;
    private final List<AutoCloseable> handles = new ArrayList<>();
    private final Label headerValue = new Label();

    protected Tile(TileConfig config) {
        this.config = config;
        Label title = new Label(config.title());
        title.getStyleClass().add("card-title");
        title.setMinWidth(0);
        headerValue.getStyleClass().add("card-value");
        headerValue.setMinWidth(Region.USE_PREF_SIZE);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(8, title, spacer, headerValue);
        header.setAlignment(Pos.CENTER_LEFT);
        setTop(header);
        BorderPane.setMargin(header, new Insets(0, 0, 8, 0));
        setPadding(new Insets(10, 12, 12, 12));
        getStyleClass().add("card");
    }

    /** This tile's saved settings. */
    public final TileConfig config() { return config; }

    /** Called every frame while the tile's tab is showing. Read subscribers and refresh the controls here. */
    public abstract void update();

    /** Small monospace text at the right of the title, e.g. a graph's latest value. */
    protected void setHeaderValue(String text) { headerValue.setText(text); }

    /**
     * A number that changes whenever any of these subscribers gets a new value: the sum of their
     * last-change times. Compare it with the previous frame's to skip work when nothing changed.
     */
    protected static long changeStamp(Subscriber... subs) {
        long sum = 0;
        for (Subscriber s : subs) sum += s.getLastChange();
        return sum;
    }

    /** True until the topic has a value, so a tile can show "no data" instead of a made-up default. */
    protected static boolean noData(Subscriber sub) { return !sub.exists(); }

    /** Remember a subscriber or publisher so it's closed with the tile. Returns it for chaining. */
    protected <T extends AutoCloseable> T track(T handle) {
        handles.add(handle);
        return handle;
    }

    /** Release NetworkTables handles. Called when the tile is removed, edited or its tab closes. */
    public void close() {
        for (AutoCloseable h : handles) {
            try {
                h.close();
            } catch (Exception e) { // keep closing the rest
                LOG.log(System.Logger.Level.DEBUG, "Couldn't close " + h, e);
            }
        }
        handles.clear();
    }

    /** Shown in place of a tile whose type no longer exists (e.g. a team module was removed). Keeps its config. */
    static Tile missing(TileConfig config, String typeId) {
        return notice(config, "Unknown tile type \"" + typeId + "\".\nIs its module installed?");
    }

    /** Shown in place of a tile whose constructor failed (e.g. a module built for an older version). Keeps its config. */
    static Tile failed(TileConfig config, Throwable error) {
        return notice(config, "This tile couldn't start:\n" + error);
    }

    private static Tile notice(TileConfig config, String text) {
        return new Tile(config) {
            {
                Label l = new Label(text);
                l.setWrapText(true);
                l.getStyleClass().add("warning-text");
                setCenter(l);
            }

            @Override public void update() {}
        };
    }
}
