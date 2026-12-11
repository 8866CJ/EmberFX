package emberfx.tiles;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import emberfx.topics.FoundTopic;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TileTypesTest {
    private static String suggest(String type, boolean robotReads) {
        return TileTypes.suggest(new FoundTopic("/a", type, "robot", robotReads)).id();
    }

    @Test
    void valuesTheRobotPublishesGetADisplay() {
        assertEquals("boolean", suggest("boolean", false));
        assertEquals("text", suggest("double", false));
        assertEquals("text", suggest("", false));
    }

    @Test
    void valuesTheRobotReadsGetAControl() {
        assertEquals("toggle", suggest("boolean", true));
        assertEquals("input", suggest("double", true));
        assertEquals("input", suggest("string", true));
    }

    @Test
    void tuningValuesGetAControl() {
        assertEquals("input", TileTypes.suggest(new FoundTopic("/Tuning/Drive/kP", "double", "robot", false)).id());
        assertEquals("toggle", TileTypes.suggest(new FoundTopic("/Tunable/UseVision", "boolean", "robot", false)).id());
        assertEquals("text", TileTypes.suggest(new FoundTopic("/SmartDashboard/Tuning", "double", "robot", false)).id());
    }

    @Test
    void sendablesGetTheirOwnTile() {
        assertEquals("chooser", suggest("String Chooser", false));
        assertEquals("button", suggest("Command", false));
        assertEquals("camera", suggest("Camera", false));
        assertEquals("field", suggest("Field2d", false));
    }

    @Test
    void aTileThatFailsToStartKeepsItsConfig() throws Exception {
        TileTypes.register(new TileType("boom", "Boom", "", List.of(), 100, 100, Set.of(), c -> { throw new NoSuchMethodError("old"); }));
        ObjectNode json = new ObjectMapper().createObjectNode().put("type", "boom").put("title", "T").put("topic", "/a");
        Tile[] tile = new Tile[1];
        runOnFx(() -> tile[0] = TileTypes.create(json));
        assertEquals("/a", tile[0].config().topic());
        assertEquals("boom", tile[0].config().json().path("type").asText());
    }

    private static void runOnFx(Runnable r) throws Exception {
        java.util.concurrent.CompletableFuture<Void> done = new java.util.concurrent.CompletableFuture<>();
        Runnable task = () -> { try { r.run(); done.complete(null); } catch (Throwable t) { done.completeExceptionally(t); } };
        try {
            javafx.application.Platform.startup(task);
        } catch (IllegalStateException alreadyRunning) {
            javafx.application.Platform.runLater(task);
        }
        done.get(10, java.util.concurrent.TimeUnit.SECONDS);
    }
}
