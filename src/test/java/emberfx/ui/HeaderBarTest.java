package emberfx.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HeaderBarTest {
    @Test
    void elapsedCountsUp() {
        assertEquals("0:07", HeaderBar.elapsed(7));
        assertEquals("2:05", HeaderBar.elapsed(125));
        assertEquals("1:01:01", HeaderBar.elapsed(3661));
        assertEquals("0:00", HeaderBar.elapsed(-3));
    }

    @Test
    void pillCountsDropsOnlyWhileConnected() {
        assertEquals("Connected", HeaderBar.pillText(true, 0));
        assertEquals("Connected \u00b7 1 drop", HeaderBar.pillText(true, 1));
        assertEquals("Connected \u00b7 3 drops", HeaderBar.pillText(true, 3));
        assertEquals("Disconnected", HeaderBar.pillText(false, 3));
    }

    @Test
    void bannerPicksTheRightMessage() {
        assertNull(HeaderBar.bannerText(true, false, false, true, 0, "x"));
        assertNull(HeaderBar.bannerText(false, true, false, true, 5, "x")); // replay
        assertEquals("No team number set \u2014 open Settings", HeaderBar.bannerText(false, false, true, false, 0, "x"));
        assertEquals("Not connected to team 254", HeaderBar.bannerText(false, false, false, false, 0, "team 254"));
        assertEquals("NO ROBOT DATA 0:07", HeaderBar.bannerText(false, false, false, true, 7, "x"));
    }

    @Test
    void savedTargetKindMapsToPickerEntry() {
        assertEquals(0, HeaderBar.kindIndex("physical"));
        assertEquals(1, HeaderBar.kindIndex("localhost"));
        assertEquals(2, HeaderBar.kindIndex("custom"));
        assertEquals(0, HeaderBar.kindIndex(""));
        assertEquals(0, HeaderBar.kindIndex("bogus"));
    }
}
