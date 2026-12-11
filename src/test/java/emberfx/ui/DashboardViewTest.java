package emberfx.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DashboardViewTest {
    @Test
    void robotHostIsTenTeAmTwo() {
        assertEquals("10.12.34.2", DashboardView.robotHost(1234));
        assertEquals("10.2.54.2", DashboardView.robotHost(254));
        assertEquals("10.0.1.2", DashboardView.robotHost(1));
    }

    @Test
    void noTeamMeansNoRobotHost() {
        assertEquals("", DashboardView.robotHost(0));
    }

    @Test
    void robotSelectsTabsByNameThenIndex() {
        var names = java.util.List.of("Auto", "Teleop", "0");
        assertEquals(1, DashboardView.tabIndex("teleop", names));
        assertEquals(2, DashboardView.tabIndex("0", names)); // a tab named "0" wins over index 0
        assertEquals(1, DashboardView.tabIndex(" 1 ", names));
        assertEquals(-1, DashboardView.tabIndex("5", names));
        assertEquals(-1, DashboardView.tabIndex("Endgame", names));
    }

    @Test
    void switchesTabOnlyOnAModeChange() {
        var when = java.util.List.of("", "auto", "teleop", "teleop");
        assertEquals(1, DashboardView.autoSwitch("disabled", "auto", when, false));
        assertEquals(2, DashboardView.autoSwitch("auto", "teleop", when, false)); // the first match wins
        assertEquals(-1, DashboardView.autoSwitch("teleop", "disabled", when, false)); // none set to disabled
        assertEquals(-1, DashboardView.autoSwitch(null, "auto", when, false));  // first reading is not a change
        assertEquals(-1, DashboardView.autoSwitch("auto", "auto", when, false)); // so a manual choice sticks
        assertEquals(-1, DashboardView.autoSwitch("disabled", "auto", when, true)); // never while editing
    }

    @Test
    void robotModeFromControlBits() {
        assertEquals("disabled", DashboardView.robotMode(0));
        assertEquals("disabled", DashboardView.robotMode(1 | 8));
        assertEquals("auto", DashboardView.robotMode(1 | 2));
        assertEquals("teleop", DashboardView.robotMode(1));
        assertEquals(null, DashboardView.robotMode(1 | 4));
    }
}
