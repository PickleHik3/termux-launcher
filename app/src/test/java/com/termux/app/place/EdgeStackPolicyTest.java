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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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

    // ------------------------------------------------------------------ drop targets

    private static List<Edge> edgesOffered(List<EdgeStackPolicy.Drop> drops) {
        List<Edge> edges = new ArrayList<>(4);
        for (EdgeStackPolicy.Drop drop : drops)
            if (!edges.contains(drop.edge)) edges.add(drop.edge);
        return edges;
    }

    private static int indicesFor(List<EdgeStackPolicy.Drop> drops, Edge edge) {
        int count = 0;
        for (EdgeStackPolicy.Drop drop : drops) if (drop.edge == edge) count++;
        return count;
    }

    @Test
    public void portraitOffersTheSideColumnsToo() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        for (Element element : new Element[] {Element.STATUS, Element.APPS}) {
            assertEquals(element + " portrait",
                Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT),
                edgesOffered(EdgeStackPolicy.targets(layout, element, PlaceOrientation.PORTRAIT)));
            assertEquals(element + " landscape",
                Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT),
                edgesOffered(EdgeStackPolicy.targets(layout, element,
                    PlaceOrientation.LANDSCAPE)));
        }
    }

    @Test
    public void everyElementMayBePutAway() {
        // The status bar was the one that could not, while the wall's pager rode its swipe.
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        for (Element element : Element.values())
            for (EdgeStackPolicy.Drop drop
                : EdgeStackPolicy.targets(layout, element, PlaceOrientation.PORTRAIT))
                assertTrue(element + " " + drop, drop.hideAllowed);
    }

    @Test
    public void aHiddenStatusBarIsOffItsEdge() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        PlaceLayout away = EdgeStackPolicy.withAway(layout, Element.STATUS);
        assertTrue(away.slot(Element.STATUS).hidden);
        assertFalse(EdgeStackPolicy.isShown(away, Element.STATUS));
        assertTrue("the top is bare", EdgeStackPolicy.stack(away, Edge.TOP).isEmpty());
        assertEquals("the bottom is untouched", EdgeStackPolicy.stack(layout, Edge.BOTTOM),
            EdgeStackPolicy.stack(away, Edge.BOTTOM));
        // It keeps the edge and the position it comes back to.
        assertEquals(Edge.TOP, away.slot(Element.STATUS).edge);
        assertEquals(layout.slot(Element.STATUS).order, away.slot(Element.STATUS).order);
    }

    @Test
    public void anEdgeOffersOneMoreIndexThanItHasBands() {
        PlaceLayout layout = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        // The bottom holds A-Z and the apps row. Lifting the status bar off the top leaves two
        // bands there, so there are three places to drop it into.
        List<EdgeStackPolicy.Drop> status =
            EdgeStackPolicy.targets(layout, Element.STATUS, PlaceOrientation.PORTRAIT);
        assertEquals(3, indicesFor(status, Edge.BOTTOM));
        // Its own edge holds only itself, so lifting it leaves one place to put it back.
        assertEquals(1, indicesFor(status, Edge.TOP));
        assertEquals(1, indicesFor(status, Edge.LEFT));

        // The letters lift out of the bottom, leaving one band and two places.
        List<EdgeStackPolicy.Drop> letters =
            EdgeStackPolicy.targets(layout, Element.AZ, PlaceOrientation.PORTRAIT);
        assertEquals(2, indicesFor(letters, Edge.BOTTOM));
        assertEquals(2, indicesFor(letters, Edge.TOP));
    }

    @Test
    public void theAzBarRidingTheAppsRowCanStillBeDraggedOffIt() {
        // Riding is not a cage: the index is a band of its edge like any other, so every edge is
        // offered and the drag that takes it off the row is a drop on one of the others.
        PlaceLayout riding = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT),
            edgesOffered(EdgeStackPolicy.targets(riding, Element.AZ, PlaceOrientation.PORTRAIT)));

        // Away, it is offered every edge too — the row's among them, which is how it comes back.
        PlaceLayout away = layout(Edge.TOP, RowPlacement.BOTTOM, false, Edge.BOTTOM);
        assertEquals(Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT),
            edgesOffered(EdgeStackPolicy.targets(away, Element.AZ, PlaceOrientation.PORTRAIT)));

        // Standing alone it picks its own edge like anything else.
        PlaceLayout alone = layout(Edge.TOP, RowPlacement.HIDDEN, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT),
            edgesOffered(EdgeStackPolicy.targets(alone, Element.AZ, PlaceOrientation.PORTRAIT)));
    }

    // ------------------------------------------------------------------ what a drop leaves

    @Test
    public void aDropNumbersEveryBandOnTheEdgeItLandedOn() {
        PlaceLayout stacked = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(stacked, Edge.BOTTOM));

        PlaceLayout dropped = EdgeStackPolicy.withDrop(stacked, Element.APPS, Edge.BOTTOM, 0);
        assertEquals(Arrays.asList(Element.APPS, Element.AZ),
            EdgeStackPolicy.stack(dropped, Edge.BOTTOM));
        // Every band on the edge carries its new number, since a stack is read by comparing them.
        assertEquals(0, dropped.slot(Element.APPS).order);
        assertEquals(1, dropped.slot(Element.AZ).order);
    }

    @Test
    public void aDropOnAnotherEdgeLeavesTheEdgeItCameFromAlone() {
        PlaceLayout stacked = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        PlaceLayout moved = EdgeStackPolicy.withDrop(stacked, Element.APPS, Edge.LEFT, 0);
        assertEquals(Arrays.asList(Element.APPS), EdgeStackPolicy.stack(moved, Edge.LEFT));
        assertEquals("what is left of the bottom stays",
            Arrays.asList(Element.AZ), EdgeStackPolicy.stack(moved, Edge.BOTTOM));
        assertEquals(Arrays.asList(Element.STATUS), EdgeStackPolicy.stack(moved, Edge.TOP));
    }

    @Test
    public void anIndexPastTheEndOfAStackIsTheInnermostBand() {
        PlaceLayout stacked = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        PlaceLayout innermost = EdgeStackPolicy.withDrop(stacked, Element.STATUS, Edge.BOTTOM, 99);
        assertEquals(Arrays.asList(Element.AZ, Element.APPS, Element.STATUS),
            EdgeStackPolicy.stack(innermost, Edge.BOTTOM));
        assertTrue("and the top it left is bare", EdgeStackPolicy.stack(innermost, Edge.TOP)
            .isEmpty());
    }

    @Test
    public void aDropBringsAHiddenBarBackWithoutTouchingWhatWasAlreadyThere() {
        PlaceLayout away = layout(Edge.TOP, RowPlacement.HIDDEN, true, Edge.BOTTOM)
            .withSlot(Element.STATUS, Slot.on(Edge.BOTTOM, 0));
        assertEquals(Arrays.asList(Element.STATUS, Element.AZ),
            EdgeStackPolicy.stack(away, Edge.BOTTOM));

        PlaceLayout back = EdgeStackPolicy.withDrop(away, Element.APPS, Edge.BOTTOM, 1);
        assertEquals(Arrays.asList(Element.STATUS, Element.APPS, Element.AZ),
            EdgeStackPolicy.stack(back, Edge.BOTTOM));
        assertFalse("a bar dropped on an edge is a bar on screen", back.slot(Element.APPS).hidden);
    }

    @Test
    public void aReOrderedEdgeReNumbersTheRidingIndexWithEverythingElseOnIt() {
        PlaceLayout riding = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        assertEquals(Arrays.asList(Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(riding, Edge.BOTTOM));

        PlaceLayout dropped = EdgeStackPolicy.withDrop(riding, Element.AZ, Edge.BOTTOM, 1);
        assertEquals(Arrays.asList(Element.APPS, Element.AZ),
            EdgeStackPolicy.stack(dropped, Edge.BOTTOM));
        assertEquals(Edge.BOTTOM, dropped.slot(Element.AZ).edge);
    }

    /**
     * The decision behind the same-edge rule: dragging the row alone is dragging the row alone.
     * The index keeps the edge the user left it on and stands there with a bar of its own, and
     * dropping it on the row's edge is what puts it back under the row.
     */
    @Test
    public void aRowDroppedOnAnotherEdgeLeavesTheIndexWhereItWas() {
        PlaceLayout riding = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);

        PlaceLayout rowOnTop = EdgeStackPolicy.withDrop(riding, Element.APPS, Edge.TOP, 1);
        assertEquals(Edge.TOP, rowOnTop.slot(Element.APPS).edge);
        assertEquals("the index did not follow", Edge.BOTTOM, rowOnTop.slot(Element.AZ).edge);
        assertEquals(Arrays.asList(Element.STATUS, Element.APPS),
            EdgeStackPolicy.stack(rowOnTop, Edge.TOP));
        assertEquals(Arrays.asList(Element.AZ),
            EdgeStackPolicy.stack(rowOnTop, Edge.BOTTOM));

        // Dropped onto the row's edge the index rides it again.
        PlaceLayout rejoined = EdgeStackPolicy.withDrop(rowOnTop, Element.AZ, Edge.TOP, 1);
        assertEquals(Arrays.asList(Element.STATUS, Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(rejoined, Edge.TOP));
    }

    // ---------------------------------------------------------------- the seams

    // ------------------------------------------------------------------ under the keyboard

    /** The shipped layout with the A-Z index standing under the keyboard. */
    private static PlaceLayout lettersUnderKeyboard() {
        PlaceLayout shipped = layout(Edge.TOP, RowPlacement.BOTTOM, true, Edge.BOTTOM);
        return shipped.withSlot(Element.AZ, new Slot(false, Edge.BOTTOM, 0, true));
    }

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
    public void theStatusBarNeverStandsUnderTheKeyboard() {
        PlaceLayout layout = layout(Edge.BOTTOM, RowPlacement.BOTTOM, true, Edge.BOTTOM)
            .withSlot(Element.STATUS, new Slot(false, Edge.BOTTOM, 3, true));
        assertFalse(EdgeStackPolicy.standsUnderKeyboard(layout, Element.STATUS));
        assertFalse(EdgeStackPolicy.underKeyboard(layout).contains(Element.STATUS));
        assertTrue(EdgeStackPolicy.underKeyboardTargets(layout, Element.STATUS).isEmpty());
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

    @Test
    public void theGapsOverAndUnderTheKeyboardAreCountedApart() {
        PlaceLayout layout = lettersUnderKeyboard();
        // Lifting the status bar: one band over the keyboard and one under it.
        assertEquals(2, indicesFor(
            EdgeStackPolicy.targets(layout, Element.STATUS, PlaceOrientation.PORTRAIT),
            Edge.BOTTOM));
        // Lifting the apps row: nothing over, the letters under.
        assertEquals(1, indicesFor(
            EdgeStackPolicy.targets(layout, Element.APPS, PlaceOrientation.PORTRAIT),
            Edge.BOTTOM));
        List<EdgeStackPolicy.Drop> under = EdgeStackPolicy.underKeyboardTargets(layout,
            Element.APPS);
        assertEquals("outside the letters and between them and the keyboard", 2, under.size());
        for (EdgeStackPolicy.Drop drop : under) {
            assertTrue(drop.underKeyboard);
            assertEquals(Edge.BOTTOM, drop.edge);
        }
        // The letters lifted off their own side leave it bare: one gap.
        assertEquals(1, EdgeStackPolicy.underKeyboardTargets(layout, Element.AZ).size());
    }

    @Test
    public void aDropUnderTheKeyboardNumbersOnlyThatSide() {
        PlaceLayout layout = lettersUnderKeyboard();
        PlaceLayout dropped = EdgeStackPolicy.withDrop(layout, Element.APPS, Edge.BOTTOM, 0, true);
        assertEquals(Arrays.asList(Element.APPS, Element.AZ),
            EdgeStackPolicy.underKeyboard(dropped));
        assertTrue(EdgeStackPolicy.overKeyboard(dropped).isEmpty());
        assertEquals(new Slot(false, Edge.BOTTOM, 0, true), dropped.slot(Element.APPS));
        assertEquals(new Slot(false, Edge.BOTTOM, 1, true), dropped.slot(Element.AZ));
        assertEquals("the rest is left as it was", layout.slot(Element.STATUS),
            dropped.slot(Element.STATUS));
    }

    @Test
    public void aDropOverTheKeyboardTakesABandBackFromUnderIt() {
        PlaceLayout back = EdgeStackPolicy.withDrop(lettersUnderKeyboard(), Element.AZ,
            Edge.BOTTOM, 0);
        assertTrue(EdgeStackPolicy.underKeyboard(back).isEmpty());
        assertEquals(Arrays.asList(Element.AZ, Element.APPS),
            EdgeStackPolicy.stack(back, Edge.BOTTOM));
        assertFalse(back.slot(Element.AZ).underKeyboard);

        // The status bar asked to stand under it lands over it.
        PlaceLayout status = EdgeStackPolicy.withDrop(lettersUnderKeyboard(), Element.STATUS,
            Edge.BOTTOM, 0, true);
        assertFalse(status.slot(Element.STATUS).underKeyboard);
        assertTrue(EdgeStackPolicy.overKeyboard(status).contains(Element.STATUS));
    }

    @Test
    public void aBandTakenToAnotherEdgeLeavesTheUnderSide() {
        PlaceLayout moved = EdgeStackPolicy.withDrop(lettersUnderKeyboard(), Element.AZ,
            Edge.LEFT, 0);
        assertTrue(EdgeStackPolicy.underKeyboard(moved).isEmpty());
        assertFalse(moved.slot(Element.AZ).underKeyboard);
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
