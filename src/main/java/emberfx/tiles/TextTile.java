package emberfx.tiles;

import edu.wpi.first.networktables.GenericSubscriber;
import edu.wpi.first.networktables.NetworkTableValue;
import edu.wpi.first.networktables.NetworkTableType;
import emberfx.NT;
import emberfx.structs.StructFormat;
import emberfx.structs.StructSubscriber;
import emberfx.structs.StructValue;
import emberfx.ui.Style;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;

import java.util.Arrays;
import java.util.IllegalFormatException;
import java.util.ArrayList;
import java.util.List;

/** Shows one topic of any type: numbers through a format, booleans as two texts, strings as-is. */
public final class TextTile extends Tile {
    private static final double MIN_FONT_SIZE = 8;

    private final GenericSubscriber sub;
    private final StructSubscriber structSub; // the same topic, decoded, for struct topics such as Pose2d
    private long shownChange = -1;
    private final Label value;
    private final String baseStyle;
    private final List<ColorRule> rules;

    public TextTile(TileConfig config) {
        super(config);
        rules = parseRules(config.option("colors"));
        sub = track(NT.instance().getTopic(config.topic()).genericSubscribe());
        structSub = track(NT.subStruct(config.topic()));
        value = Style.value("--", Math.max(MIN_FONT_SIZE, config.optionDouble("fontSize")));
        baseStyle = value.getStyle();
        setCenter(value);
    }

    @Override
    public void update() {
        long change = sub.getLastChange();
        if (change == shownChange && change != 0) return; // formatting every frame is wasted work
        NetworkTableValue v = sub.get();
        if (v.getType() == NetworkTableType.kRaw) {
            StructValue s = structSub.get();
            List<StructValue> list = s == null ? structSub.getArray() : null;
            if (s == null && list == null) return; // schema not here yet: try again next frame
            value.setText(s != null ? StructFormat.toText(s) : StructFormat.toText(list));
        } else {
            String text = text(v, config.option("format"), config.option("trueText"), config.option("falseText"));
            value.setText(text);
            boolean numeric = v.getType() == NetworkTableType.kDouble || v.getType() == NetworkTableType.kFloat || v.getType() == NetworkTableType.kInteger;
            String color = color(rules, text, numeric ? ((Number) v.getValue()).doubleValue() : Double.NaN);
            value.setStyle(color == null ? baseStyle : baseStyle + "-fx-text-fill: " + color + ";"); // text, not fill: stays readable on the dark card
        }
        shownChange = change;
    }

    /** How a value is shown. Public for tests and for other tiles that show text. */
    public static String text(NetworkTableValue v, String format, String trueText, String falseText) {
        return switch (v.getType()) {
            case kBoolean -> v.getBoolean() ? trueText : falseText;
            case kDouble, kFloat, kInteger -> number(((Number) v.getValue()).doubleValue(), format);
            case kString -> v.getString().isBlank() ? "--" : v.getString();
            case kDoubleArray -> Arrays.toString(v.getDoubleArray());
            case kFloatArray -> Arrays.toString(v.getFloatArray());
            case kIntegerArray -> Arrays.toString(v.getIntegerArray());
            case kBooleanArray -> Arrays.toString(v.getBooleanArray());
            case kStringArray -> String.join(", ", v.getStringArray());
            default -> "--"; // not published yet, or raw bytes
        };
    }

    /** One "match=color" rule: op is "" for the exact displayed text, else one of > >= < <= against the number. */
    record ColorRule(String op, String text, double number, String color) {}

    /** Rules from "READY=#22c55e, >50=#ef4444". Malformed ones (no =, bad color, bad number) are skipped. */
    static List<ColorRule> parseRules(String spec) {
        List<ColorRule> rules = new ArrayList<>();
        for (String part : spec.split(",")) {
            int eq = part.lastIndexOf('=');
            if (eq < 0) continue;
            String key = part.substring(0, eq).trim(), color = part.substring(eq + 1).trim();
            try {
                Color.web(color);
            } catch (IllegalArgumentException | NullPointerException e) {
                continue;
            }
            String op = key.startsWith(">=") || key.startsWith("<=") ? key.substring(0, 2) : key.startsWith(">") || key.startsWith("<") ? key.substring(0, 1) : "";
            double n = NumText.parse(key.substring(op.length()));
            if (key.isEmpty() || !op.isEmpty() && Double.isNaN(n)) continue;
            rules.add(new ColorRule(op, key, n, color));
        }
        return rules;
    }

    /** The first matching rule's color, or null. number is NaN when the value isn't numeric. */
    static String color(List<ColorRule> rules, String shown, double number) {
        for (ColorRule r : rules) {
            boolean hit = switch (r.op()) {
                case "" -> r.text().equals(shown);
                case ">" -> number > r.number();
                case ">=" -> number >= r.number();
                case "<" -> number < r.number();
                default -> number <= r.number();
            };
            if (hit) return r.color();
        }
        return null;
    }

    public static String number(double d, String format) {
        if (Double.isNaN(d)) return "--"; // no value yet, or not a number
        try {
            return String.format(format, d);
        } catch (IllegalFormatException e) { // e.g. "%d" typed for a double
            return String.valueOf(d);
        }
    }
}
