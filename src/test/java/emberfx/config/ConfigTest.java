package emberfx.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigTest {
    private static ObjectNode parse(String json) throws Exception { return (ObjectNode) new ObjectMapper().readTree(json); }

    @Test
    void onlyAnEmptyConfigStartsInEditMode() throws Exception {
        assertFalse(Config.hasTiles(parse("{}")));
        assertFalse(Config.hasTiles(parse("{\"tabs\":[{\"name\":\"A\",\"tiles\":[]}]}")));
        assertFalse(Config.hasTiles(parse("{\"locked\":false}"))); // an old saved flag means nothing
        assertTrue(Config.hasTiles(parse("{\"tabs\":[{\"tiles\":[]},{\"tiles\":[{\"type\":\"text\"}]}]}")));
    }
}
