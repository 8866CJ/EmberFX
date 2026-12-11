package emberfx.ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import emberfx.config.Config;
import emberfx.tiles.Tile;
import emberfx.tiles.TileConfig;
import emberfx.tiles.TileType;
import emberfx.tiles.TileTypes;
import emberfx.topics.FoundTopic;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.css.PseudoClass;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.ImagePattern;
import javafx.scene.transform.Scale;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One user tab: a canvas of tiles that can be dragged (snapping to the grid), resized from their
 * edges, edited, duplicated, moved to another tab or removed. Everything is saved to the tab's
 * entry in config.json: {"name": ..., "tiles": [...]}.
 */
public final class TabPage {
    private static final double RESIZE_EDGE = 10, MIN_W = 120, MIN_H = 80;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final double FAILED_OPACITY = 0.35;
    private static final PseudoClass EDITING = PseudoClass.getPseudoClass("editing"); // dashed outline, see dashboard.css

    private final ObjectNode json;
    private final DashboardView window;
    private final Pane canvas = new Pane();
    private final StackPane root;
    private final List<Tile> tiles = new ArrayList<>();
    private final Set<Tile> failed = new HashSet<>(); // tiles whose update() threw; skipped from then on
    private final Label hint = new Label();
    private final ScrollPane scroll;
    private final Scale scale = new Scale(1, 1, 0, 0);
    private final Deque<ArrayNode> undo = new ArrayDeque<>(); // snapshots of the tiles before each change, newest first
    private ArrayNode dragSnap; // tiles as they were when the current gesture started
    private boolean editing;
    private final javafx.event.EventHandler<KeyEvent> escFilter = e -> {
        if (e.getCode() != KeyCode.ESCAPE) return;
        for (Tile t : tiles) {
            if (!(t.getUserData() instanceof double[] d)) continue;
            t.setUserData(null); // cancels the gesture: later drag/release events are ignored
            t.setLayoutX(d[3]); t.setLayoutY(d[4]); t.setPrefSize(d[5], d[6]);
            e.consume();
        }
    };

    TabPage(ObjectNode json, DashboardView window) {
        this.json = json;
        this.window = window;

        scroll = new ScrollPane(new Group(canvas));
        canvas.getTransforms().add(scale);
        scroll.viewportBoundsProperty().addListener((o, a, b) -> refit());
        scroll.getStyleClass().add("tab-scroll");
        // Let the canvas fill the window (so right-click works anywhere) but grow past it to scroll.
        canvas.minWidthProperty().bind(Bindings.createDoubleBinding(() -> scroll.getViewportBounds().getWidth(), scroll.viewportBoundsProperty()));
        canvas.minHeightProperty().bind(Bindings.createDoubleBinding(() -> scroll.getViewportBounds().getHeight(), scroll.viewportBoundsProperty()));
        canvas.setOnContextMenuRequested(e -> {
            if (e.getTarget() != canvas || Config.locked()) return;
            ObjectNode copied = copiedTile();
            MenuItem paste = Forms.item("Paste tile here", () -> paste(copied, e.getX(), e.getY()));
            paste.setDisable(copied == null);
            new ContextMenu(Forms.item("Add tile here...", () -> addNew(null, e.getX(), e.getY())), paste)
                .show(canvas, e.getScreenX(), e.getScreenY());
        });

        // Topics dragged from the Topics panel become tiles where they're dropped.
        // Tile types dragged from the Tiles panel open the Add tile dialog for that spot.
        canvas.setOnDragOver(e -> {
            if ((TopicList.dragged() != null || SidePanel.dragged() != null) && !Config.locked()) e.acceptTransferModes(TransferMode.COPY);
            e.consume();
        });
        canvas.setOnDragDropped(e -> {
            FoundTopic t = TopicList.dragged();
            TileType type = SidePanel.dragged();
            if (t != null) addTopic(t, e.getX(), e.getY());
            e.setDropCompleted(t != null || type != null);
            e.consume();
            // After the drop finishes, so the dialog doesn't hold up the drag.
            if (type != null) Platform.runLater(() -> addNew(type, e.getX(), e.getY()));
        });

        hint.getStyleClass().add("empty-hint");
        hint.setMouseTransparent(true);
        hint.visibleProperty().bind(Bindings.isEmpty(canvas.getChildren()));
        root = new StackPane(scroll, hint);
        root.sceneProperty().addListener((o, old, now) -> { // Esc cancels a drag; a scene filter works whatever has focus
            if (old != null) old.removeEventFilter(KeyEvent.KEY_PRESSED, escFilter);
            if (now != null) now.addEventFilter(KeyEvent.KEY_PRESSED, escFilter);
        });

        for (JsonNode n : tilesJson()) if (n instanceof ObjectNode o) show(o);
    }

    public StackPane root() { return root; }

    public String name() { return json.path("name").asText("Tab"); }

    void rename(String name) { json.put("name", name); }

    ObjectNode json() { return json; }

    /** Undo the last layout change on this tab. False when there is nothing to undo. */
    boolean undo() {
        for (Tile t : tiles) if (t.getUserData() instanceof double[]) return false; // mid-drag: the tile still holds the mouse
        ArrayNode snap = undo.pollFirst();
        if (snap == null) return false;
        json.set("tiles", snap);
        new ArrayList<>(tiles).forEach(this::hide); // closes their NT handles
        for (JsonNode n : snap) if (n instanceof ObjectNode o) show(o);
        Config.save();
        return true;
    }

    /** Remember the tiles as they are now, to undo the change about to be made. */
    private void checkpoint() { push(undo, tilesJson()); }

    static void push(Deque<ArrayNode> stack, ArrayNode tiles) {
        stack.addFirst(tiles.deepCopy());
        if (stack.size() > 20) stack.removeLast();
    }

    /** Fit to window: when on (and not editing) the whole layout is scaled down to fit without scrollbars. */
    boolean fit() { return json.path("fit").asBoolean(false); }

    void setFit(boolean fit) {
        if (fit) json.put("fit", true); else json.remove("fit");
        refit();
        Config.save();
    }

    /** Scale that makes a cw x ch layout fit a vw x vh viewport; never enlarges. */
    static double fitScale(double vw, double vh, double cw, double ch) {
        if (vw <= 0 || vh <= 0 || cw <= 0 || ch <= 0) return 1;
        return Math.min(1, Math.min(vw / cw, vh / ch));
    }

    private void refit() {
        double w = 0, h = 0;
        for (Tile t : tiles) { w = Math.max(w, t.getLayoutX() + t.getPrefWidth()); h = Math.max(h, t.getLayoutY() + t.getPrefHeight()); }
        boolean on = fit() && !editing;
        double s = on ? fitScale(scroll.getViewportBounds().getWidth(), scroll.getViewportBounds().getHeight(), w, h) : 1;
        scale.setX(s);
        scale.setY(s);
        ScrollPane.ScrollBarPolicy p = on ? ScrollPane.ScrollBarPolicy.NEVER : ScrollPane.ScrollBarPolicy.AS_NEEDED;
        scroll.setHbarPolicy(p);
        scroll.setVbarPolicy(p);
    }

    private ArrayNode tilesJson() { return Config.array(json, "tiles"); }

    /** Refresh every tile. A tile that throws is stopped and reported once, the rest keep going. */
    void update() {
        for (Tile t : tiles) {
            if (failed.contains(t)) continue;
            try {
                t.update();
            } catch (RuntimeException | LinkageError | StackOverflowError e) {
                failed.add(t);
                t.setOpacity(FAILED_OPACITY); // so its frozen values don't look live
                window.warn("The \"" + t.config().title() + "\" tile stopped updating: " + e);
            }
        }
    }

    void close() { tiles.forEach(Tile::close); }

    /** In edit mode the canvas shows the snap grid as dots, and the empty-tab hint says how to add tiles. */
    void setEditing(boolean editing) {
        this.editing = editing;
        tiles.forEach(t -> t.pseudoClassStateChanged(EDITING, editing));
        canvas.setBackground(editing ? dots() : null);
        refit();
        hint.setText(editing
            ? "Drag a tile or topic here from the left panel, or right-click to add one.\nRight-click a tile for more; drag its edges to resize."
            : "This tab is empty.\nClick the pencil on the left (or press Ctrl+E) to add tiles.");
    }

    /** Small dots on the snap grid, spaced at least 20 px apart. */
    private static Background dots() {
        int grid = Config.gridSize(), gap = grid * (int) Math.ceil(20.0 / grid);
        WritableImage img = new WritableImage(gap, gap);
        Color dot = Color.web("#334155");
        for (int x = 0; x < 2; x++) for (int y = 0; y < 2; y++) img.getPixelWriter().setColor(x, y, dot);
        return new Background(new BackgroundFill(new ImagePattern(img, 0, 0, gap, gap, false), null, null));
    }

    // ---- adding, editing, removing ----

    /** Ask for a new tile (of the given type, or any when null) and put it at (x, y), or the first free spot when x is NaN. */
    void addNew(TileType type, double x, double y) {
        checkpoint();
        ObjectNode t = tilesJson().addObject();
        if (type != null) t.put("type", type.id());
        if (!TileDialog.edit(t, true)) {
            removeJson(t);
            undo.pollFirst();
            return;
        }
        place(t, TileTypes.find(t.path("type").asText()), x, y);
    }

    /** Add a tile for a topic right away, with the tile type that suits it. Same placement as addNew. */
    void addTopic(FoundTopic topic, double x, double y) {
        checkpoint();
        TileType type = TileTypes.suggest(topic);
        ObjectNode t = tilesJson().addObject().put("type", type.id()).put("topic", topic.path()).put("title", topic.name());
        place(t, type, x, y);
    }

    private void place(ObjectNode t, TileType type, double x, double y) {
        double[] spot = Double.isNaN(x) ? freeSpot(type.width(), type.height()) : nearestFree(snap(x), snap(y), type.width(), type.height());
        new TileConfig(t, type).setBounds(spot[0], spot[1], type.width(), type.height());
        show(t);
        Config.save();
    }

    private void edit(Tile tile) {
        checkpoint();
        if (!TileDialog.edit(tile.config().json(), false)) {
            undo.pollFirst();
            return;
        }
        replace(tile);
        Config.save();
    }

    private void duplicate(Tile tile) {
        checkpoint();
        ObjectNode copy = tile.config().json().deepCopy();
        double step = Math.max(20, Config.gridSize() * 2);
        copy.put("x", copy.path("x").asDouble() + step).put("y", copy.path("y").asDouble() + step);
        tilesJson().add(copy);
        show(copy);
        Config.save();
    }

    private void remove(Tile tile) {
        if (!Forms.confirm("Remove the \"" + tile.config().title() + "\" tile?")) return;
        checkpoint();
        removeJson(tile.config().json());
        hide(tile);
        Config.save();
    }

    /** Put a tile's settings on the clipboard as JSON, so it can be pasted on any tab, or sent to another computer. */
    private static void copy(Tile tile) {
        ClipboardContent content = new ClipboardContent();
        content.putString(tile.config().json().toString());
        Clipboard.getSystemClipboard().setContent(content);
    }

    /** The tile on the clipboard, or null when the clipboard holds something else. */
    private static ObjectNode copiedTile() {
        String text = Clipboard.getSystemClipboard().getString();
        return text == null ? null : tileFromJson(text);
    }

    /** A tile's settings from copied text: a JSON object with at least a type and a topic. Null otherwise. */
    static ObjectNode tileFromJson(String text) {
        try {
            JsonNode n = JSON.readTree(text);
            return n instanceof ObjectNode o && o.path("type").isTextual() && o.path("topic").isTextual() ? o : null;
        } catch (IOException e) { // not JSON: the clipboard holds ordinary text
            return null;
        }
    }

    private void paste(ObjectNode copied, double x, double y) {
        checkpoint();
        ObjectNode t = copied.deepCopy();
        tilesJson().add(t);
        TileType type = TileTypes.find(t.path("type").asText());
        double w = t.path("w").asDouble(type == null ? MIN_W : type.width()), h = t.path("h").asDouble(type == null ? MIN_H : type.height());
        double[] spot = nearestFree(snap(x), snap(y), w, h);
        t.put("x", spot[0]).put("y", spot[1]).put("w", w).put("h", h);
        show(t);
        Config.save();
    }

    private void moveTo(Tile tile, TabPage other) {
        ObjectNode t = tile.config().json();
        // no checkpoint: undoing on one tab would duplicate the tile that now lives on the other
        removeJson(t);
        hide(tile);
        double[] spot = other.freeSpot(tile.config().width(), tile.config().height());
        t.put("x", spot[0]).put("y", spot[1]);
        other.tilesJson().add(t);
        other.show(t);
        Config.save();
    }

    /** Rebuild a tile after its config changed. */
    private void replace(Tile tile) {
        hide(tile);
        show(tile.config().json());
    }

    private void show(ObjectNode t) {
        Tile tile = TileTypes.create(t);
        TileConfig c = tile.config();
        tile.setLayoutX(c.x());
        tile.setLayoutY(c.y());
        tile.setPrefSize(c.width(), c.height());
        tile.setMinSize(MIN_W, MIN_H);
        makeDraggable(tile);
        tile.setOnContextMenuRequested(e -> {
            if (Config.locked()) return;
            menuFor(tile).show(tile, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        tile.pseudoClassStateChanged(EDITING, editing);
        tiles.add(tile);
        canvas.getChildren().add(tile);
        refit();
    }

    private void hide(Tile tile) {
        tile.close();
        tiles.remove(tile);
        failed.remove(tile);
        canvas.getChildren().remove(tile);
        refit();
    }

    private void removeJson(ObjectNode t) {
        ArrayNode a = tilesJson();
        for (int i = 0; i < a.size(); i++) if (a.get(i) == t) { a.remove(i); return; }
    }

    private ContextMenu menuFor(Tile tile) {
        Menu move = new Menu("Move to tab");
        for (TabPage other : window.tabs()) if (other != this) move.getItems().add(Forms.item(other.name(), () -> moveTo(tile, other)));
        move.setDisable(move.getItems().isEmpty());
        return new ContextMenu(
            Forms.item("Edit...", () -> edit(tile)),
            Forms.item("Duplicate", () -> duplicate(tile)),
            Forms.item("Copy", () -> copy(tile)),
            move,
            Forms.item("Remove", () -> remove(tile)));
    }

    // ---- layout ----

    private static double snap(double v) {
        int g = Config.gridSize();
        return Math.max(0, Math.round(v / g) * g);
    }

    /** First spot, scanning rows from the top left, where a w x h tile overlaps nothing. */
    double[] freeSpot(double w, double h) {
        double step = Math.max(10, Config.gridSize());
        double maxX = Math.max(canvas.getWidth(), 1000) - w;
        for (double y = 0; y < 5000; y += step) {
            for (double x = 0; x <= maxX; x += step) if (!overlaps(x, y, w, h)) return new double[] {x, y};
        }
        return new double[] {0, 0};
    }

    private boolean overlaps(double x, double y, double w, double h) {
        for (Tile t : tiles) {
            if (overlapping(x, y, w, h, t.getLayoutX(), t.getLayoutY(), t.getPrefWidth(), t.getPrefHeight())) return true;
        }
        return false;
    }

    static boolean overlapping(double x, double y, double w, double h, double tx, double ty, double tw, double th) {
        return x < tx + tw && tx < x + w && y < ty + th && ty < y + h;
    }

    /** (x, y) if a w x h tile fits there, else the free grid spot nearest to it. */
    private double[] nearestFree(double x, double y, double w, double h) {
        List<double[]> rects = new ArrayList<>();
        for (Tile t : tiles) rects.add(new double[] {t.getLayoutX(), t.getLayoutY(), t.getPrefWidth(), t.getPrefHeight()});
        return nearestFree(rects, x, y, w, h, Math.max(10, Config.gridSize()), Math.max(canvas.getWidth(), 1000) - w);
    }

    /** Pure form of nearestFree: rects are {x, y, w, h}; scans the grid and keeps the closest non-overlapping spot. */
    static double[] nearestFree(List<double[]> rects, double x, double y, double w, double h, double step, double maxX) {
        double[] best = {x, y};
        boolean fits = true;
        for (double[] r : rects) if (overlapping(x, y, w, h, r[0], r[1], r[2], r[3])) { fits = false; break; }
        if (fits) return best;
        double bestD = Double.MAX_VALUE;
        for (double cy = 0; cy < 5000; cy += step) {
            for (double cx = 0; cx <= Math.max(maxX, x); cx += step) {
                double d = (cx - x) * (cx - x) + (cy - y) * (cy - y);
                if (d >= bestD) continue;
                boolean free = true;
                for (double[] r : rects) if (overlapping(cx, cy, w, h, r[0], r[1], r[2], r[3])) { free = false; break; }
                if (free) { best = new double[] {cx, cy}; bestD = d; }
            }
        }
        return bestD == Double.MAX_VALUE ? new double[] {x, y} : best;
    }

    // Drag to move, drag within RESIZE_EDGE px of an edge to resize. Saved on release.
    // Presses on a control inside the tile (button, slider, text box) go to the control instead.
    private void makeDraggable(Tile tile) {
        tile.setOnMousePressed(e -> {
            if (e.getButton() != MouseButton.PRIMARY || Config.locked() || onControl(e, tile)) {
                tile.setUserData(null);
                return;
            }
            dragSnap = tilesJson().deepCopy();
            tile.setUserData(new double[] {
                resizeMask(tile, e.getX(), e.getY()), e.getSceneX(), e.getSceneY(),
                tile.getLayoutX(), tile.getLayoutY(), tile.getPrefWidth(), tile.getPrefHeight()
            });
        });
        tile.setOnMouseDragged(e -> {
            if (!(tile.getUserData() instanceof double[] d)) return;
            int mask = (int) d[0];
            double dx = e.getSceneX() - d[1], dy = e.getSceneY() - d[2];
            if (mask == 0) {
                tile.setLayoutX(snap(d[3] + dx));
                tile.setLayoutY(snap(d[4] + dy));
                return;
            }
            if ((mask & 1) != 0) {
                double left = Math.min(snap(d[3] + dx), d[3] + d[5] - MIN_W);
                tile.setPrefWidth(d[3] + d[5] - left);
                tile.setLayoutX(left);
            }
            if ((mask & 2) != 0) tile.setPrefWidth(Math.max(MIN_W, snap(d[3] + d[5] + dx) - d[3]));
            if ((mask & 4) != 0) {
                double top = Math.min(snap(d[4] + dy), d[4] + d[6] - MIN_H);
                tile.setPrefHeight(d[4] + d[6] - top);
                tile.setLayoutY(top);
            }
            if ((mask & 8) != 0) tile.setPrefHeight(Math.max(MIN_H, snap(d[4] + d[6] + dy) - d[4]));
        });
        tile.setOnMouseReleased(e -> {
            if (!(tile.getUserData() instanceof double[] d)) return;
            tile.setUserData(null);
            if (d[3] == tile.getLayoutX() && d[4] == tile.getLayoutY() && d[5] == tile.getPrefWidth() && d[6] == tile.getPrefHeight()) return; // a click
            undo.addFirst(dragSnap); // one undo step per gesture
            if (undo.size() > 20) undo.removeLast();
            tile.config().setBounds(tile.getLayoutX(), tile.getLayoutY(), tile.getPrefWidth(), tile.getPrefHeight());
            refit();
            Config.save();
        });
        tile.setOnMouseClicked(e -> { // double-click edits, like the context menu
            if (editing && !Config.locked() && e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !onControl(e, tile)) edit(tile);
        });
        tile.setOnMouseMoved(e -> tile.setCursor(Config.locked() || onControl(e, tile) ? Cursor.DEFAULT
            : cursorFor(resizeMask(tile, e.getX(), e.getY()))));
        tile.setOnMouseExited(e -> tile.setCursor(Cursor.DEFAULT));
    }

    private static boolean onControl(MouseEvent e, Node tile) {
        for (Node n = e.getPickResult().getIntersectedNode(); n != null && n != tile; n = n.getParent()) {
            if (n instanceof ButtonBase || n instanceof Slider || n instanceof TextInputControl || n instanceof ComboBoxBase) return true;
        }
        return false;
    }

    private static int resizeMask(Tile tile, double x, double y) {
        int mask = 0;
        if (x <= RESIZE_EDGE) mask |= 1;
        if (x >= tile.getWidth() - RESIZE_EDGE) mask |= 2;
        if (y <= RESIZE_EDGE) mask |= 4;
        if (y >= tile.getHeight() - RESIZE_EDGE) mask |= 8;
        return mask;
    }

    private static Cursor cursorFor(int mask) {
        boolean l = (mask & 1) != 0, r = (mask & 2) != 0, t = (mask & 4) != 0, b = (mask & 8) != 0;
        if (l && t) return Cursor.NW_RESIZE;
        if (r && t) return Cursor.NE_RESIZE;
        if (l && b) return Cursor.SW_RESIZE;
        if (r && b) return Cursor.SE_RESIZE;
        if (l || r) return Cursor.H_RESIZE;
        if (t || b) return Cursor.V_RESIZE;
        return Cursor.MOVE;
    }
}
