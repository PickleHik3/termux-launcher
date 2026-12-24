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
        assertTrue(PlaceChromePolicy.appsRailShown(left));
        // The letters still hold the bottom, so the dock is still drawn.
        assertTrue(PlaceChromePolicy.dockShown(left));

        PlaceLayout right = layout(RowPlacement.RIGHT, true);
        assertTrue(PlaceChromePolicy.appsRailShown(right));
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
        assertTrue(PlaceChromePolicy.dockShown(l));
    }

    @Test
    public void everythingOnAnEdgeAndNoLettersLeavesNoDockAtAll() {
        PlaceLayout l = layout(RowPlacement.LEFT, false);
        assertFalse(PlaceChromePolicy.dockShown(l));
        assertTrue(PlaceChromePolicy.appsRailShown(l));
    }

    @Test
    public void theLettersStandOnTheirOwnStoredEdge() {
        PlaceLayout apart = layout(RowPlacement.BOTTOM, true, Edge.LEFT);
        assertEquals(Edge.LEFT, PlaceChromePolicy.azBarEdge(apart));

        for (Edge edge : Edge.values()) {
            PlaceLayout standalone = layout(RowPlacement.HIDDEN, true, edge);
            assertEquals(edge, PlaceChromePolicy.azBarEdge(standalone));
        }

        // The switch off: there is no index to place.
        PlaceLayout off = layout(RowPlacement.BOTTOM, false, Edge.BOTTOM);
        assertFalse(PlaceChromePolicy.azRowShown(off));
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
