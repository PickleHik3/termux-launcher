package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;

import org.junit.Test;

/** What the dock draws for one arrangement — the derivation the chrome spec is built from. */
public class PlaceChromePolicyTest {

    private static PlaceLayout layout(RowPlacement appsRow, boolean azRowShown) {
        return layout(appsRow, azRowShown, Edge.BOTTOM);
    }

    private static PlaceLayout layout(RowPlacement appsRow, boolean azRowShown, Edge azBarEdge) {
        return new PlaceLayout(Edge.TOP, appsRow, azRowShown, azBarEdge,
            KeyboardMode.RESIZE, KeyboardForm.DOCKED, 4, 5);
    }

    @Test
    public void aBottomArrangementDrawsBothRows() {
        PlaceLayout l = layout(RowPlacement.BOTTOM, true);
        assertTrue(PlaceChromePolicy.appsRowShown(l));
        assertTrue(PlaceChromePolicy.azRowShown(l));
        assertTrue(PlaceChromePolicy.dockShown(l));
        assertFalse(PlaceChromePolicy.appsRailShown(l));
    }

    @Test
    public void appsOnAnEdgeBecomeTheRailAndLeaveTheLettersStandingAlone() {
        PlaceLayout left = layout(RowPlacement.LEFT, true);
        assertFalse(PlaceChromePolicy.appsRowShown(left));
        assertTrue("the letters are their own index",
            PlaceChromePolicy.azRowShown(left));
        assertTrue("with no row to fill, the matches ride the floating strip",
            PlaceChromePolicy.azIndexStandsAlone(left));
        assertTrue(PlaceChromePolicy.appsRailShown(left));
        assertFalse(PlaceChromePolicy.appsRailOnRight(left));
        // The letters still hold the bottom, so the dock is still drawn.
        assertTrue(PlaceChromePolicy.dockShown(left));

        PlaceLayout right = layout(RowPlacement.RIGHT, true);
        assertTrue(PlaceChromePolicy.appsRailShown(right));
        assertTrue(PlaceChromePolicy.appsRailOnRight(right));
    }

    @Test
    public void theLettersStandAloneWhereverTheAppsRowIsNotOnTheBottom() {
        assertFalse("with the apps row under them the matches land in it",
            PlaceChromePolicy.azIndexStandsAlone(layout(RowPlacement.BOTTOM, true)));
        assertTrue(PlaceChromePolicy.azIndexStandsAlone(
            layout(RowPlacement.HIDDEN, true)));
        assertFalse("the switch is off, so there is no index at all",
            PlaceChromePolicy.azIndexStandsAlone(layout(RowPlacement.HIDDEN, false)));
    }

    @Test
    public void theLettersAloneAreEnoughToDrawTheDock() {
        PlaceLayout l = layout(RowPlacement.LEFT, true);
        assertTrue(PlaceChromePolicy.azRowShown(l));
        assertTrue(PlaceChromePolicy.dockShown(l));
    }

    @Test
    public void hiddenAppsLeaveNeitherRowNorRail() {
        PlaceLayout l = layout(RowPlacement.HIDDEN, false);
        assertFalse(PlaceChromePolicy.appsRowShown(l));
        assertFalse(PlaceChromePolicy.azRowShown(l));
        assertFalse(PlaceChromePolicy.appsRailShown(l));
        assertFalse(PlaceChromePolicy.dockShown(l));
    }

    @Test
    public void hiddenAppsWithTheSwitchOnLeaveTheLettersAsTheWholeDock() {
        PlaceLayout l = layout(RowPlacement.HIDDEN, true);
        assertFalse(PlaceChromePolicy.appsRowShown(l));
        assertFalse(PlaceChromePolicy.appsRailShown(l));
        assertTrue(PlaceChromePolicy.azRowShown(l));
        assertTrue(PlaceChromePolicy.azIndexStandsAlone(l));
        assertTrue(PlaceChromePolicy.dockShown(l));
    }

    @Test
    public void everythingOnAnEdgeAndNoLettersLeavesNoDockAtAll() {
        PlaceLayout l = layout(RowPlacement.LEFT, false);
        assertFalse(PlaceChromePolicy.dockShown(l));
        assertTrue(PlaceChromePolicy.appsRailShown(l));
    }

    @Test
    public void theIndexRidesTheAppsRowOnlyWhereTheyShareAnEdge() {
        // The apps row along the bottom with the index stored on the left: it does not ride the
        // row, it stands on the left, and moving the row alone never drags it across the screen.
        PlaceLayout apart = layout(RowPlacement.BOTTOM, true, Edge.LEFT);
        assertFalse(PlaceChromePolicy.azRidesAppsRow(apart));
        assertTrue(PlaceChromePolicy.azIndexStandsAlone(apart));
        assertEquals(Edge.LEFT, PlaceChromePolicy.azBarEdge(apart));

        // Both along the bottom — the shipped arrangement — is riding, and is unchanged.
        PlaceLayout riding = layout(RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertTrue(PlaceChromePolicy.azRidesAppsRow(riding));
        assertFalse(PlaceChromePolicy.azIndexStandsAlone(riding));
        assertEquals(Edge.BOTTOM, PlaceChromePolicy.azBarEdge(riding));

        // A rail is a column with no slots to fill, so an index sharing that edge stands alone.
        PlaceLayout rail = layout(RowPlacement.LEFT, true, Edge.LEFT);
        assertFalse(PlaceChromePolicy.azRidesAppsRow(rail));
        assertTrue(PlaceChromePolicy.azIndexStandsAlone(rail));

        // Standing alone: the stored edge is honoured, on every edge.
        for (Edge edge : Edge.values()) {
            PlaceLayout standalone = layout(RowPlacement.HIDDEN, true, edge);
            assertTrue(PlaceChromePolicy.azIndexStandsAlone(standalone));
            assertEquals(edge, PlaceChromePolicy.azBarEdge(standalone));
        }

        // The switch off: there is no index to place, and nothing rides anything.
        PlaceLayout off = layout(RowPlacement.BOTTOM, false, Edge.BOTTOM);
        assertFalse(PlaceChromePolicy.azRowShown(off));
        assertFalse(PlaceChromePolicy.azRidesAppsRow(off));
    }

    /**
     * A bar standing on another edge gives the dock nothing: it has a host and a glass sheet of
     * its own, so the dock reserves no row for it and goes altogether when it was the only thing
     * that would have been on it.
     */
    @Test
    public void aBarOnAnotherEdgeIsNotOnTheDock() {
        PlaceLayout onDock = layout(RowPlacement.HIDDEN, true, Edge.BOTTOM);
        assertTrue(PlaceChromePolicy.azRowOnDock(onDock));
        assertTrue(PlaceChromePolicy.dockShown(onDock));

        for (Edge edge : new Edge[]{Edge.TOP, Edge.LEFT, Edge.RIGHT}) {
            PlaceLayout elsewhere = layout(RowPlacement.HIDDEN, true, edge);
            // The letters are still shown — just not here.
            assertTrue(PlaceChromePolicy.azRowShown(elsewhere));
            assertFalse(PlaceChromePolicy.azRowOnDock(elsewhere));
            assertFalse(PlaceChromePolicy.dockShown(elsewhere));
        }

        // Riding the apps row along the bottom is on the dock; stored on another edge it is not,
        // even with that row on the dock under it.
        PlaceLayout riding = layout(RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertTrue(PlaceChromePolicy.azRowOnDock(riding));
        assertTrue(PlaceChromePolicy.dockShown(riding));

        PlaceLayout indexAside = layout(RowPlacement.BOTTOM, true, Edge.RIGHT);
        assertFalse(PlaceChromePolicy.azRowOnDock(indexAside));
        assertTrue("the apps row still holds the dock", PlaceChromePolicy.dockShown(indexAside));
    }
}
