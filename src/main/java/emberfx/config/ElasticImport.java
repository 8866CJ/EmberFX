package emberfx.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.Map;

/**
 * Converts an Elastic (Gold872/elastic-dashboard) elastic-layout.json to EmberFX tabs.
 * Elastic: {"grid_size": 128, "tabs": [{"name", "grid_layout": {"layouts": [...], "containers": [...]}}]}
 * where a container is {"title", "x", "y", "width", "height" (pixels), "type", "properties": {"topic", ...}}.
 * Pixel geometry is kept as is. Only properties with an obvious EmberFX equivalent are carried over;
 * widgets EmberFX has no tile for become a Text tile on the same topic.
 */
final class ElasticImport {
    /** Elastic widget type -> EmberFX tile type id. */
    private static final Map<String, String> TYPES = Map.ofEntries(
        Map.entry("Text Display", "text"), Map.entry("Large Text Display", "text"),
        Map.entry("Boolean Box", "boolean"), Map.entry("Toggle Switch", "toggle"), Map.entry("Toggle Button", "toggle"),
        Map.entry("Graph", "graph"), Map.entry("Number Bar", "bar"), Map.entry("Number Slider", "slider"),
        Map.entry("Radial Gauge", "gauge"), Map.entry("Simple Dial", "gauge"),
        Map.entry("Match Time", "matchtime"), Map.entry("DSInfo", "matchtime"), Map.entry("FMSInfo", "matchtime"),
        Map.entry("Dropdown Chooser", "chooser"), Map.entry("Split Button Chooser", "chooser"),
        Map.entry("Field", "field"), Map.entry("SwerveDrive", "swerve"), Map.entry("DifferentialDrive", "diffdrive"),
        Map.entry("Gyro", "gyro"), Map.entry("Camera Stream", "camera"), Map.entry("Command", "button"),
        Map.entry("Alerts", "alerts"), Map.entry("PowerDistribution", "pdp"), Map.entry("Subsystem", "subsystem"),
        Map.entry("Scheduler", "scheduler"), Map.entry("PIDController", "pid"), Map.entry("RobotPreferences", "preferences"),
        Map.entry("Encoder", "encoder"));

    private ElasticImport() {}

    static boolean isElastic(ArrayNode tabs) {
        for (JsonNode tab : tabs) if (tab.has("grid_layout")) return true;
        return false;
    }

    static ArrayNode convert(ArrayNode tabs) {
        ArrayNode out = new ObjectMapper().createArrayNode();
        for (JsonNode tab : tabs) {
            ObjectNode t = out.addObject().put("name", tab.path("name").asText("Tab " + out.size()));
            ArrayNode tiles = t.putArray("tiles");
            JsonNode grid = tab.path("grid_layout");
            for (JsonNode c : grid.path("containers")) add(tiles, c, null);
            for (JsonNode l : grid.path("layouts")) { // list layouts: children stacked in the layout's rectangle
                JsonNode kids = l.path("children");
                for (int i = 0; i < kids.size(); i++) {
                    double h = l.path("height").asDouble(128) / kids.size();
                    add(tiles, kids.get(i), new double[] {l.path("x").asDouble(), l.path("y").asDouble() + i * h, l.path("width").asDouble(128), h});
                }
            }
        }
        return out;
    }

    /** Adds one tile; a malformed container is skipped. box = {x, y, w, h} overriding the container's own. */
    private static void add(ArrayNode tiles, JsonNode c, double[] box) {
        try {
            if (!(c instanceof ObjectNode)) return;
            String elastic = c.path("type").asText("");
            String id = TYPES.getOrDefault(elastic, "text");
            JsonNode p = c.path("properties");
            if (box == null) box = new double[] {c.path("x").asDouble(), c.path("y").asDouble(), c.path("width").asDouble(128), c.path("height").asDouble(128)};
            ObjectNode tile = tiles.objectNode().put("type", id).put("title", c.path("title").asText(""))
                .put("topic", p.path("topic").asText("")).put("x", box[0]).put("y", box[1]).put("w", box[2]).put("h", box[3]);
            ObjectNode o = tile.putObject("options");
            switch (elastic) {
                case "Large Text Display" -> o.put("fontSize", "48");
                case "Boolean Box" -> { color(o, "trueColor", p.get("true_color")); color(o, "falseColor", p.get("false_color")); }
                case "Graph" -> copy(o, "seconds", p.get("time_displayed"));
                case "Number Bar", "Radial Gauge", "Simple Dial" -> { copy(o, "min", p.get("min_value")); copy(o, "max", p.get("max_value")); }
                case "Number Slider" -> {
                    copy(o, "min", p.get("min_value")); copy(o, "max", p.get("max_value"));
                    double div = p.path("divisions").asDouble(0), span = p.path("max_value").asDouble(1) - p.path("min_value").asDouble(-1);
                    if (div > 0 && span > 0) o.put("step", Double.toString(span / div));
                }
                case "Match Time" -> { copy(o, "caution", p.get("yellow_start_time")); copy(o, "danger", p.get("red_start_time")); }
                case "DSInfo", "FMSInfo" -> { if (!tile.path("topic").asText().isEmpty()) o.put("fmsTable", tile.path("topic").asText()); }
                case "SwerveDrive" -> { if (p.has("rotation_unit")) o.put("angleUnits", p.path("rotation_unit").asText().startsWith("Deg") ? "Degrees" : "Radians"); }
                case "Gyro" -> copy(o, "counterclockwise", p.get("counter_clockwise_positive"));
                case "Field" -> copy(o, "robotSize", p.get("robot_length"));
                case "Camera Stream" -> {
                    copy(o, "fps", p.get("fps")); copy(o, "compression", p.get("compression"));
                    JsonNode r = p.path("resolution");
                    if (r.size() == 2) o.put("resolution", r.get(0).asInt() + "x" + r.get(1).asInt());
                }
                default -> {}
            }
            if (id.equals("matchtime")) tile.put("topic", ""); // the match timer reads the FMS table, not one topic
            tiles.add(tile);
        } catch (RuntimeException e) {
            // skip this container, keep the rest
        }
    }

    private static void copy(ObjectNode o, String key, JsonNode v) {
        if (v != null && v.isValueNode() && !v.isNull()) o.put(key, v.asText());
    }

    /** Elastic stores colors as ARGB ints. */
    private static void color(ObjectNode o, String key, JsonNode v) {
        if (v != null && v.canConvertToLong()) o.put(key, String.format("#%06x", v.asLong() & 0xFFFFFF));
    }
}
