package emberfx.tiles;

import edu.wpi.first.networktables.BooleanSubscriber;
import emberfx.NT;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;

/** A box that fills with one color when true and another when false. */
public final class BooleanTile extends Tile {
    private final BooleanSubscriber sub;
    private final Label box = new Label();

    public BooleanTile(TileConfig config) {
        super(config);
        sub = track(NT.subBool(config.topic(), false));
        box.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        box.getStyleClass().add("boolean-box");
        box.setAlignment(Pos.CENTER);
        setCenter(box);
    }

    @Override
    public void update() {
        if (noData(sub)) { // never published: neither true nor false
            box.setText("--");
            box.setStyle("-fx-background-color: #475569;");
            return;
        }
        boolean on = sub.get();
        box.setText(config.option(on ? "trueText" : "falseText"));
        box.setStyle("-fx-background-color: " + color(config.option(on ? "trueColor" : "falseColor"), on ? "#22c55e" : "#ef4444") + ";"); // colors are tile options
    }

    /** The color if it parses, else the fallback: a typo shows a default, not an invisible box. */
    static String color(String text, String fallback) {
        try {
            Color.web(text.trim());
            return text.trim();
        } catch (IllegalArgumentException | NullPointerException e) {
            return fallback;
        }
    }
}
