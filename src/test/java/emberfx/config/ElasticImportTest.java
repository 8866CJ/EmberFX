package emberfx.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ElasticImportTest {
    private static ArrayNode load() throws Exception {
        try (var in = ElasticImportTest.class.getResourceAsStream("elastic-layout.json")) {
            return Layouts.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static JsonNode tile(ArrayNode tabs, int tab, String title, String type) {
        for (JsonNode t : tabs.get(tab).path("tiles"))
            if (t.path("title").asText().equals(title) && t.path("type").asText().equals(type)) return t;
        throw new AssertionError(title + "/" + type + " not found");
    }

    @Test
    void convertsTheRealElasticExample() throws Exception {
        ArrayNode tabs = load();
        assertEquals("Teleoperated", tabs.get(0).path("name").asText());
        assertEquals("Autonomous", tabs.get(1).path("name").asText());
        assertEquals(12, tabs.get(0).path("tiles").size());
        assertEquals(14, tabs.get(1).path("tiles").size());
        JsonNode box = tile(tabs, 0, "Test Boolean", "boolean");
        assertEquals(128, box.path("x").asInt());
        assertEquals("/Telemetry/Test Boolean", box.path("topic").asText());
        assertEquals("#4caf50", box.path("options").path("trueColor").asText());
        assertEquals("#f44336", box.path("options").path("falseColor").asText());
        assertEquals("5.0", tile(tabs, 1, "Voltage", "graph").path("options").path("seconds").asText());
        assertEquals("-1.0", tile(tabs, 1, "Test Number", "slider").path("options").path("min").asText());
    }

    @Test
    void listLayoutChildrenAreStackedInTheLayoutRectangle() throws Exception {
        ArrayNode tabs = load();
        JsonNode drive = tile(tabs, 0, "Differential Drive", "diffdrive");
        JsonNode bool = tile(tabs, 0, "List Layout Boolean", "boolean");
        assertEquals(1280, drive.path("x").asInt());
        assertEquals(0, drive.path("y").asInt());
        assertEquals(192, bool.path("y").asInt());
        assertEquals(256, bool.path("w").asInt());
    }

    @Test
    void unknownWidgetsBecomeTextOnTheSameTopic() throws Exception {
        JsonNode t = tile(load(), 1, "Voltage", "text"); // Elastic "Voltage View"
        assertEquals("/Telemetry/Voltage", t.path("topic").asText());
    }

    @Test
    void aBadContainerIsSkipped() throws Exception {
        ArrayNode tabs = Layouts.parse("""
            {"tabs": [{"name": "A", "grid_layout": {"containers": [5, {"title": "ok", "type": "Gyro", "properties": {"topic": "/g"}}]}}]}""");
        assertEquals(1, tabs.get(0).path("tiles").size());
    }

    @Test
    void layoutsWithoutAnyTilesListAreRejected() {
        assertThrows(IOException.class, () -> Layouts.parse("{\"tabs\": [{\"name\": \"X\"}]}"));
        assertThrows(IOException.class, () -> Layouts.parse("{\"tabs\": []}"));
    }
}
