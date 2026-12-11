package emberfx.ui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TabPageTest {
    @Test
    void pastesOnlyCopiedTiles() {
        assertEquals("gauge", TabPage.tileFromJson("{\"type\":\"gauge\",\"topic\":\"/SmartDashboard/RPM\",\"w\":200}").path("type").asText());
        assertNull(TabPage.tileFromJson("hello"));
        assertNull(TabPage.tileFromJson("{\"type\":\"gauge\"}"));   // no topic
        assertNull(TabPage.tileFromJson("[\"type\"]"));
    }

    @Test
    void undoStackKeepsDeepCopiesAndIsBounded() {
        ObjectMapper m = new ObjectMapper();
        ArrayNode tiles = m.createArrayNode();
        ArrayDeque<ArrayNode> stack = new ArrayDeque<>();
        TabPage.push(stack, tiles);
        tiles.addObject().put("x", 1);
        assertEquals(0, stack.peekFirst().size()); // snapshot unaffected by later edits
        for (int i = 0; i < 30; i++) TabPage.push(stack, tiles);
        assertEquals(20, stack.size());
    }

    @Test
    void overlappingDropMovesToNearestFreeSpot() {
        List<double[]> rects = List.of(new double[] {0, 0, 100, 100});
        assertArrayEquals(new double[] {200, 0}, TabPage.nearestFree(rects, 200, 0, 100, 100, 10, 900)); // free: unchanged
        assertArrayEquals(new double[] {100, 20}, TabPage.nearestFree(rects, 60, 20, 100, 100, 10, 900)); // pushed right, not to the origin
    }

    @Test
    void fitScaleShrinksOnlyAndStaysSane() {
        assertEquals(0.5, TabPage.fitScale(1000, 800, 2000, 400), 1e-9);
        assertEquals(0.5, TabPage.fitScale(1000, 400, 1000, 800), 1e-9);
        assertEquals(1, TabPage.fitScale(1000, 800, 500, 400), 1e-9);
        assertEquals(1, TabPage.fitScale(0, 0, 500, 400), 1e-9);
        assertEquals(1, TabPage.fitScale(1000, 800, 0, 0), 1e-9);
    }
}
