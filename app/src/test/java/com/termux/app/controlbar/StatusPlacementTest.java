package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.StatusItems;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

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
    public void theTopBarIsItsItemsTallAndAtLeast32dpAnd8dpBelowTheStatusBarOrTheCutout() {
        int statusBar = 66;
        assertEquals(66 + Math.round(8 * DENSITY), StatusPlacement.topBarTopPx(statusBar, 0, DENSITY));
        // A camera cutout reaching lower than the status bar pushes it down: it never sits under the cutout.
        assertEquals(90 + Math.round(8 * DENSITY), StatusPlacement.topBarTopPx(statusBar, 90, DENSITY));
        // The bar is its row: 32 dp less the Dock card's inside air above and below, 24 dp.
        assertEquals(Math.round(24 * DENSITY), StatusPlacement.topBarHeightPx(StatusPlacement.MIN_TOP_BAR_DP, DENSITY));
        // The bar is as tall as the tallest item's kind asks, held to 32..91 dp; a status-only bar is 32.
        assertEquals(32f, StatusPlacement.topBarDp(java.util.Collections.<DockRow>emptyList()), 0f);
        DockItem cpu = DockItem.block(DockBlock.CPU, 0, 420);
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 840);
        assertEquals(32f, StatusPlacement.topBarDp(rows(cpu)), 0f);
        assertEquals(44f, StatusPlacement.topBarDp(rows(DockItem.button(DockButton.of(DockAct.key("esc")), 0, 420))), 0f);
        assertEquals(68f, StatusPlacement.topBarDp(rows(apps)), 0f);
        assertEquals(91f, StatusPlacement.MAX_TOP_BAR_DP, 0f);
    }

    private static java.util.List<DockRow> rows(DockItem... items) {
        return StatusItems.topRows(StatusItems.withTop(DockLayout.of(java.util.Collections.<DockRow>emptyList()),
            java.util.Arrays.asList(items)), false);
    }

    /** Each row on top is as tall as its own items, so a row of readings is 24 dp whatever stands under it. */
    @Test
    public void rowsOnTopStandEachAtItsOwnHeight() {
        DockItem cpu = DockItem.block(DockBlock.CPU, 0, 420);
        DockItem weather = DockItem.block(DockBlock.WEATHER, 0, 420).withLine(1);
        DockItem battery = DockItem.block(DockBlock.BATTERY, 0, 420).withLine(2);
        assertEquals(Math.round(48 * DENSITY), StatusPlacement.topBarHeightPx(StatusPlacement.topBarDp(rows(cpu, weather)), DENSITY));
        assertEquals(Math.round(72 * DENSITY),
            StatusPlacement.topBarHeightPx(StatusPlacement.topBarDp(rows(cpu, weather, battery)), DENSITY));
        // Now playing with its buttons is 48 dp, the readings under it still 24.
        DockItem media = DockItem.block(DockBlock.MEDIA, 0, 840);
        assertEquals(Math.round(72 * DENSITY), StatusPlacement.topBarHeightPx(StatusPlacement.topBarDp(rows(media, weather)), DENSITY));
        // An item two rows tall takes the height of the two rows beside it, and no more.
        DockItem clock = DockItem.block(DockBlock.CLOCK, 1680, 840).withHeight(2);
        assertEquals(Math.round(48 * DENSITY),
            StatusPlacement.topBarHeightPx(StatusPlacement.topBarDp(rows(cpu, weather, clock)), DENSITY));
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
        assertEquals(ControlBarPlacement.HOME_HEIGHT_DP, ControlBarPlacement.thicknessDp(
            ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME, false, true), 0f);
        assertEquals(2 * ControlBarPlacement.PAD_DP + 68f, ControlBarPlacement.thicknessDp(
            ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME, false, false), 0f);
        // A Workspace and the Workspace's rows are untouched by status's place.
        assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.WORKSPACE),
            ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.WORKSPACE, false, false), 0f);
    }
}
