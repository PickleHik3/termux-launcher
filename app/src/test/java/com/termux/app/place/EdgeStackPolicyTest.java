package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.Element;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;

import org.junit.Test;

import java.util.Arrays;

/**
 * The edge stacks: what stands on each edge, and where a lifted bar may land.
 */
public class EdgeStackPolicyTest {

    private static PlaceLayout layout(Edge status, RowPlacement apps, boolean azShown, Edge azEdge) {
        return new PlaceLayout(status, apps, azShown, azEdge, KeyboardMode.RESIZE,
            KeyboardForm.DOCKED, 4, 5);
    }

    // ------------------------------------------------------------------ the stack itself

    @Test
    public void aBottomStatusBarIsTheInnermostBandOfTheBottomStack() {
        PlaceLayout bottom = layout(Edge.BOTTOM, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Element.AZ, Element.APPS, Element.STATUS),
            EdgeStackPolicy.stack(bottom, Edge.BOTTOM));
    }

    @Test
    public void tiedOrdersFallBackToTheShippedStack() {
        // Every element keeps its own number, so two can hold the same one. The default stack
        // breaks the tie, which makes a stack deterministic whatever was stored.
        PlaceLayout tied = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM)
            .withSlot(Element.APPS, Slot.on(Edge.BOTTOM, 0))
            .withSlot(Element.AZ, Slot.on(Edge.BOTTOM, 0));
        assertEquals(Arrays.asList(Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(tied, Edge.BOTTOM));
    }

    @Test
    public void theAzBarStandsWhereItsOwnSlotSaysEvenUnderAnAppsRow() {
        // Its stored edge says LEFT and the pinned apps stand along the bottom: it does not ride
        // them, because riding is the two of them sharing an edge rather than a row that drags the
        // index about.
        PlaceLayout apart = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.LEFT);
        assertEquals(Edge.LEFT, apart.slot(Element.AZ).edge);
        assertEquals(Edge.LEFT, EdgeStackPolicy.edgeOf(apart, Element.AZ));
        assertEquals(Arrays.asList(Element.AZ), EdgeStackPolicy.stack(apart, Edge.LEFT));
        assertEquals(Arrays.asList(Element.APPS), EdgeStackPolicy.stack(apart, Edge.BOTTOM));

        // Standing on the row's own edge it rides it, and is the band under it as it always was.
        PlaceLayout riding = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(riding, Edge.BOTTOM));
    }

    // ------------------------------------------------------------------ under the keyboard

    @Test
    public void theShippedLayoutHasNothingUnderTheKeyboard() {
        PlaceLayout shipped = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertTrue(EdgeStackPolicy.underKeyboard(shipped).isEmpty());
        assertEquals(EdgeStackPolicy.stack(shipped, Edge.BOTTOM),
            EdgeStackPolicy.overKeyboard(shipped));
    }

    @Test
    public void bandsUnderTheKeyboardAreTheBottomStacksOutermost() {
        // Even numbered after the others, the band under the keyboard is nearer the screen's edge.
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM)
            .withSlot(Element.APPS, new Slot(false, Edge.BOTTOM, 5, true));
        assertEquals(Arrays.asList(Element.APPS, Element.AZ),
            EdgeStackPolicy.stack(layout, Edge.BOTTOM));
        assertEquals(Arrays.asList(Element.APPS), EdgeStackPolicy.underKeyboard(layout));
        assertEquals(Arrays.asList(Element.AZ), EdgeStackPolicy.overKeyboard(layout));
    }

    @Test
    public void onlyTheBottomHasAnUnderSide() {
        Slot top = new Slot(false, Edge.TOP, 0, true);
        assertFalse("off the bottom the flag cannot stand", top.underKeyboard);
        Slot moved = new Slot(false, Edge.BOTTOM, 0, true).withEdge(Edge.LEFT);
        assertFalse(moved.underKeyboard);
        Slot away = new Slot(false, Edge.BOTTOM, 1, true).withHidden(true);
        assertTrue("put away it keeps the side it comes back to", away.underKeyboard);
        assertNotEquals(new Slot(false, Edge.BOTTOM, 0, true), new Slot(false, Edge.BOTTOM, 0));
    }

    // ------------------------------------------------------------------ the dock overlaying Home

    /**
     * The Surface (2736x1824 landscape, 320 dpi) at b5b19ef99: the A-Z rail on the right, the dock
     * rows (0,1623)-(2736,1748) with 12px under them, the canvas band down to 1760 under the dock,
     * the side stack's frame inset 16. The rail ran to 1744 behind the dock; with the dock's reach
     * taken off it ends at 1607, the frame's 16 above the dock's top, as on the Terminal.
     */
    @Test
    public void aSideRailOnHomeEndsAboveTheDockByTheFrameGap() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.RIGHT);
        int dockTop = 1623, dockBottom = 1748, canvasBottom = 1760, frameInset = 16;
        int reach = (dockBottom - dockTop) + (canvasBottom - dockBottom);
        int inset = EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.RIGHT, true, reach);
        assertEquals(137, inset);
        int railBottom = canvasBottom - frameInset - inset;
        assertEquals(1607, railBottom);
        assertEquals(frameInset, dockTop - railBottom);
    }

    @Test
    public void onlyASideThatHoldsSomethingAndOnlyWhileTheDockOverlays() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.RIGHT);
        // The Terminal: the dock takes its own row, so the canvas never reaches under it.
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.RIGHT, false, 137));
        // The other side stands empty.
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.LEFT, true, 137));
        // The top and bottom are not side stacks.
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.BOTTOM, true, 137));
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.RIGHT, true, -5));
    }

    /**
     * A phone in portrait (1080x2400): the A-Z row lies under the dock, both sides are empty, and
     * nothing changes however far the canvas reaches under the dock.
     */
    @Test
    public void aPhoneInPortraitKeepsItsRowAndTheSidesHoldNothing() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.LEFT, true, 400));
        assertEquals(0, EdgeStackPolicy.sideStackBottomInsetPx(layout, Edge.RIGHT, true, 400));
    }

}
