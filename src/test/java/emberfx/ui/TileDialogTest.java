package emberfx.ui;

import emberfx.Setting;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class TileDialogTest {
    private static final List<Setting> OPTS = List.of(Setting.number("min", "Min", 0), Setting.number("max", "Max", 100),
        Setting.text("trueColor", "Color when true", "#22c55e"));

    @Test
    void acceptsGoodValues() {
        assertNull(TileDialog.check(OPTS, List.of("0", "100", "red")));
        assertNull(TileDialog.check(OPTS, List.of("", "", "")));
    }

    @Test
    void rejectsBadValues() {
        assertEquals("Min must be less than max.", TileDialog.check(OPTS, List.of("5", "5", "red")));
        assertEquals("Min must be less than max.", TileDialog.check(OPTS, List.of("9", "5", "")));
        assertNotNull(TileDialog.check(OPTS, List.of("0", "x", "")));
        assertNotNull(TileDialog.check(OPTS, List.of("0", "1", "notacolor")));
    }
}
