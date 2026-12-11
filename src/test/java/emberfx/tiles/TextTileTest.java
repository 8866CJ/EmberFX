package emberfx.tiles;

import edu.wpi.first.networktables.NetworkTableValue;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TextTileTest {
    @Test
    void numbersUseTheFormat() {
        assertEquals("12.35 V", TextTile.text(NetworkTableValue.makeDouble(12.345), "%.2f V", "T", "F"));
        assertEquals("7", TextTile.text(NetworkTableValue.makeInteger(7), "%.0f", "T", "F"));
    }

    @Test
    void aBadFormatFallsBackToThePlainNumber() {
        assertEquals("1.5", TextTile.text(NetworkTableValue.makeDouble(1.5), "%d", "T", "F"));
    }

    @Test
    void booleansUseTheirTexts() {
        assertEquals("Seen", TextTile.text(NetworkTableValue.makeBoolean(true), "%.2f", "Seen", "Not seen"));
        assertEquals("Not seen", TextTile.text(NetworkTableValue.makeBoolean(false), "%.2f", "Seen", "Not seen"));
    }

    @Test
    void blankAndUnshowableValuesShowDashes() {
        assertEquals("--", TextTile.text(NetworkTableValue.makeString(" "), "%.2f", "T", "F"));
        assertEquals("--", TextTile.text(NetworkTableValue.makeRaw(new byte[0]), "%.2f", "T", "F"));
    }

    @Test
    void missingNumbersShowDashes() {
        assertEquals("--", TextTile.number(Double.NaN, "%.1f"));
    }

    @Test
    void colorRulesMatchTextOrNumbersFirstWins() {
        var rules = TextTile.parseRules("READY=#22c55e, >50=#ef4444, <=10=#f59e0b, junk, >x=red, A=notacolor, >5=#000000");
        assertEquals(4, rules.size()); // junk, bad number and bad color dropped
        assertEquals("#22c55e", TextTile.color(rules, "READY", Double.NaN));
        assertEquals("#ef4444", TextTile.color(rules, "51.00 V", 51));
        assertEquals("#f59e0b", TextTile.color(rules, "10", 10));
        assertEquals("#000000", TextTile.color(rules, "20", 20));
        assertNull(TextTile.color(rules, "IDLE", Double.NaN));
        assertNull(TextTile.color(TextTile.parseRules(""), "x", 1));
    }

    @Test
    void booleanColorFallsBackWhenInvalid() {
        assertEquals("#22c55e", BooleanTile.color(" #22c55e ", "#000"));
        assertEquals("#ef4444", BooleanTile.color("greeen", "#ef4444"));
    }
}
