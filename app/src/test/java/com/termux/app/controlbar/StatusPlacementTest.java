package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Status in the dock, on top or hidden (#492): the pure answers the views apply. */
public class StatusPlacementTest {

    private static final float DENSITY = 2.75f;

    @Test
    public void unknownPlacesReadAsInTheDock() {
        assertEquals(StatusPlacement.DOCK, StatusPlacement.of(null));
        assertEquals(StatusPlacement.DOCK, StatusPlacement.of("sideways"));
        assertTrue(StatusPlacement.inDock(null));
        assertFalse(StatusPlacement.inDock(StatusPlacement.TOP));
        assertFalse(StatusPlacement.inDock(StatusPlacement.HIDDEN));
    }

    /** The upgrade from the Reading switch (#492, #500): off is Hidden, on is In the dock. */
    @Test
    public void anInstallFromBeforeTheStatusRowKeepsItsReadingSwitch() {
        assertEquals(StatusPlacement.HIDDEN, StatusPlacement.resolve(null, false));
        assertEquals(StatusPlacement.DOCK, StatusPlacement.resolve(null, true));
        // A stored place wins over the old switch.
        assertEquals(StatusPlacement.TOP, StatusPlacement.resolve(StatusPlacement.TOP, false));
        assertEquals(StatusPlacement.DOCK, StatusPlacement.resolve(StatusPlacement.DOCK, false));
        assertTrue(StatusPlacement.shown(StatusPlacement.TOP));
        assertFalse(StatusPlacement.shown(StatusPlacement.HIDDEN));
    }

    @Test
    public void hiddenKeepsTheLastPlaceShown() {
        assertEquals(StatusPlacement.TOP, StatusPlacement.lastShown(StatusPlacement.HIDDEN, StatusPlacement.TOP));
        assertEquals(StatusPlacement.DOCK, StatusPlacement.lastShown(StatusPlacement.HIDDEN, null));
        assertEquals(StatusPlacement.DOCK, StatusPlacement.lastShown(StatusPlacement.HIDDEN, StatusPlacement.HIDDEN));
        assertEquals(StatusPlacement.TOP, StatusPlacement.lastShown(StatusPlacement.TOP, StatusPlacement.DOCK));
    }

    @Test
    public void theTopBarIs44dpAnd8dpBelowTheStatusBarOrTheCutout() {
        int statusBar = 66;
        assertEquals(66 + Math.round(8 * DENSITY), StatusPlacement.topBarTopPx(statusBar, 0, DENSITY));
        // A camera cutout reaching lower than the status bar pushes it down: it never sits under the cutout.
        assertEquals(90 + Math.round(8 * DENSITY), StatusPlacement.topBarTopPx(statusBar, 90, DENSITY));
        assertEquals(Math.round(44 * DENSITY), StatusPlacement.topBarHeightPx(DENSITY));
    }

    @Test
    public void onTopTheDockIsItsAppRowAlone() {
        assertEquals(ControlBarPlacement.HOME_HEIGHT_DP, StatusPlacement.homeDockThicknessDp(true), 0f);
        assertEquals(76f, StatusPlacement.homeDockThicknessDp(false), 0f);
        assertEquals(68f, ControlBarPlacement.HOME_BOTTOM_ROW_DP, 0f);
    }

    /** At 412 dp with the default 6 dp margin, the app row beside move and search holds 6 apps. */
    @Test
    public void onTopTheAppRowHoldsSixAppsAt412dp() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        float width = (412f - 2 * ControlBarPlacement.DEFAULT_MARGIN_DP) * DENSITY;
        float side = ControlBarView.SIDE_PAD_DP * DENSITY;
        g.place(side, width - side, 0f, 68f * DENSITY, ControlBarView.TOOL_DP * DENSITY,
            ControlBarView.INNER_GAP_DP * DENSITY, 2, 12, DENSITY);
        assertEquals(6, g.perPage);
    }

    /** In Top or Hidden, Home's dock is its app row alone: one 68 dp row in its padding (#492). */
    @Test
    public void withoutStatusHomesDockIsItsAppRowAlone() {
        java.util.List<java.util.List<ControlBarRows.Zone>> two =
            ControlBarRows.lines(ControlBarForm.TWO_ROWS, true, true, true);
        java.util.List<java.util.List<ControlBarRows.Zone>> one =
            ControlBarRows.lines(ControlBarForm.TWO_ROWS, true, true, false);
        assertEquals(2, two.size());
        assertEquals(1, one.size());
        assertEquals(two.get(1), one.get(0));
        assertFalse(one.get(0).contains(ControlBarRows.Zone.MARKS));
        assertEquals(ControlBarPlacement.HOME_HEIGHT_DP, ControlBarPlacement.thicknessDp(
            ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME, false, true), 0f);
        assertEquals(2 * ControlBarPlacement.PAD_DP + 68f, ControlBarPlacement.thicknessDp(
            ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME, false, false), 0f);
        // A Workspace and the Workspace's rows are untouched by status's place.
        assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.WORKSPACE),
            ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.WORKSPACE, false, false), 0f);
        assertEquals(ControlBarRows.lines(ControlBarForm.TWO_ROWS, true, false),
            ControlBarRows.lines(ControlBarForm.TWO_ROWS, true, false, false));
    }
}
