package emberfx.topics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TopicsTest {
    @Test void liveWinsTypeAndCodeAddsSource() {
        var code = List.of(new FoundTopic("/a", "", "X.java:1", true), new FoundTopic("/b", "double", "X.java:2", false));
        var live = List.of(new FoundTopic("/a", "boolean", "robot", false), new FoundTopic("/c", "double", "robot", false));
        var all = Topics.merge(code, live);
        assertEquals(List.of("/a", "/b", "/c"), all.stream().map(FoundTopic::path).toList());
        assertEquals("boolean", all.get(0).type());
        assertEquals(true, all.get(0).robotReads());
        assertEquals(List.of(live.get(0), live.get(1)), Topics.merge(List.of(), live).stream().toList());
    }
}
