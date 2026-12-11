package emberfx.app;

import emberfx.NT;
import emberfx.config.Config;
import emberfx.ui.DashboardView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.stage.Screen;
import javafx.stage.Window;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** The JavaFX application: loads config and modules, starts logging, and opens the window. */
public final class MainApp extends Application {
    private static final double WIDTH = 1100, HEIGHT = 700, MIN_WIDTH = 400, MIN_HEIGHT = 300;
    private static FileChannel instanceLock; // held until the process ends

    private Stage stage;

    /** Take the "one dashboard at a time" lock on this file for the rest of the process. False if another process has it. */
    static boolean acquireInstanceLock(Path file) {
        try {
            Files.createDirectories(file.getParent());
            FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            try {
                if (ch.tryLock() != null) {
                    instanceLock = ch;
                    return true;
                }
            } catch (OverlappingFileLockException e) { // held by this process already
            }
            ch.close();
            return false;
        } catch (IOException e) {
            return true; // can't tell; better to run than to refuse
        }
    }

    /** The saved window rectangle moved and shrunk to lie inside the screen. */
    static Rectangle2D fitTo(Rectangle2D saved, Rectangle2D screen) {
        double w = Math.min(Math.max(saved.getWidth(), MIN_WIDTH), screen.getWidth());
        double h = Math.min(Math.max(saved.getHeight(), MIN_HEIGHT), screen.getHeight());
        double x = Math.min(Math.max(saved.getMinX(), screen.getMinX()), screen.getMaxX() - w);
        double y = Math.min(Math.max(saved.getMinY(), screen.getMinY()), screen.getMaxY() - h);
        return new Rectangle2D(x, y, w, h);
    }

    /** Put the stage where it was last time, if that's still on a screen; otherwise leave the default size. */
    private static void restoreBounds(Stage stage) {
        var w = Config.root().path("window");
        stage.setMaximized(w.path("maximized").asBoolean(false));
        if (!w.has("x") || !w.has("y") || !w.has("w") || !w.has("h")) return;
        Rectangle2D saved = new Rectangle2D(w.get("x").asDouble(), w.get("y").asDouble(), w.get("w").asDouble(), w.get("h").asDouble());
        var screens = Screen.getScreensForRectangle(saved);
        if (screens.isEmpty()) return;
        Rectangle2D r = fitTo(saved, screens.get(0).getVisualBounds());
        stage.setX(r.getMinX());
        stage.setY(r.getMinY());
        stage.setWidth(r.getWidth());
        stage.setHeight(r.getHeight());
    }

    @Override
    public void start(Stage stage) {
        if (!acquireInstanceLock(Config.DIR.resolve(".lock"))) {
            new Alert(Alert.AlertType.INFORMATION, "EmberFX is already running.").showAndWait();
            Platform.exit();
            return;
        }
        this.stage = stage;
        List<String> problems = new ArrayList<>();
        if (Config.loadError() != null) problems.add(Config.loadError());
        SessionLog.install();

        DashboardView view = new DashboardView(ModuleLoader.load(problems), problems);
        Scene scene = new Scene(view.root(), WIDTH, HEIGHT);
        Image icon = new Image(Objects.requireNonNull(DashboardView.class.getResource("icon.png"), "icon.png is missing").toExternalForm());
        // Every window gets the dashboard look and icon, including dialogs opened by the dashboard and by modules.
        Window.getWindows().addListener((ListChangeListener<Window>) c -> {
            while (c.next()) {
                for (Window w : c.getAddedSubList()) {
                    Scene s = w.getScene();
                    if (s != null && !s.getStylesheets().contains(DashboardView.STYLESHEET)) s.getStylesheets().add(DashboardView.STYLESHEET);
                    if (w instanceof Stage st && st.getIcons().isEmpty()) st.getIcons().add(icon);
                }
            }
        });
        scene.getStylesheets().add(DashboardView.STYLESHEET);
        stage.setTitle(Config.title());
        stage.getIcons().add(icon);
        stage.setScene(scene);
        restoreBounds(stage);
        stage.show();

        if (!problems.isEmpty()) {
            Platform.runLater(() -> new Alert(Alert.AlertType.WARNING, String.join("\n\n", problems)).show());
        }
    }

    @Override
    public void stop() {
        if (stage != null) { // the maximized rectangle isn't worth keeping; remember the normal one
            var w = Config.obj(Config.root(), "window");
            if (!stage.isMaximized()) w.put("x", stage.getX()).put("y", stage.getY()).put("w", stage.getWidth()).put("h", stage.getHeight());
            w.put("maximized", stage.isMaximized());
            Config.save();
        }
        SessionLog.shutdown(); // finish writing the log file
        NT.stopClient();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
