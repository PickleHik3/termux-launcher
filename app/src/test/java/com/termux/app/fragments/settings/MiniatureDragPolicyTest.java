package com.termux.app.fragments.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.fragments.settings.MiniatureDragPolicy.Bar;
import com.termux.app.fragments.settings.MiniatureDragPolicy.Slot;
import com.termux.app.fragments.settings.MiniatureDragPolicy.Targets;
import com.termux.app.page.PageKind;
import com.termux.app.place.Element;
import com.termux.app.place.PlaceLayout;
import com.termux.app.place.PlaceLayout.Edge;
import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.app.place.PlaceLayout.KeyboardMode;
import com.termux.app.place.PlaceLayout.RowPlacement;
import com.termux.app.place.PlaceOrientation;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where a bar lifted off the layout canvas may be dropped: every bar, both
 * orientations, and both states of the pinned apps row, which is what decides whether the
 * A&#8211;Z index has an edge of its own to be dragged to at all.
 *
 * <p>The expected sets are the edge-stack model's own table, so a drift here is a drag that offers
 * a placement the picture does not draw — or withholds one it does. The gap counts are the same
 * question asked of one edge: a stack of bands has one more gap than it has bands.
 */
public class MiniatureDragPolicyTest {

    private static PlaceLayout layout(RowPlacement appsRow) {
        return layout(appsRow, true);
    }

    private static PlaceLayout layout(RowPlacement appsRow, boolean azShown) {
        return new PlaceLayout(Edge.TOP, appsRow, azShown, Edge.BOTTOM,
            KeyboardMode.RESIZE, KeyboardForm.DOCKED, 4, 5);
    }

    private static Targets targets(Bar bar, PlaceOrientation orientation, PlaceLayout layout) {
        return MiniatureDragPolicy.targets(PageKind.TERMINAL, orientation, layout, bar);
    }

    private static List<Edge> edges(Targets targets) {
        return new ArrayList<>(targets.edges());
    }

    private static final List<Edge> EVERY_EDGE =
        Arrays.asList(Edge.TOP, Edge.BOTTOM, Edge.LEFT, Edge.RIGHT);

    @Test
    public void theDocksRowsAreOfferedTheSideUnderTheKeyboardAndTheStatusBarIsNot() {
        PlaceLayout layout = layout(RowPlacement.BOTTOM);
        for (Bar bar : new Bar[] {Bar.APPS_ROW, Bar.AZ_INDEX}) {
            Targets offered = targets(bar, PlaceOrientation.PORTRAIT, layout);
            assertEquals(bar + ": nothing stands under it yet, so one gap", 1,
                offered.gapsUnderKeyboard());
            assertTrue(offered.underKeyboardDrops.get(0).underKeyboard);
        }
        assertEquals(0, targets(Bar.STATUS_BAR, PlaceOrientation.PORTRAIT, layout)
            .gapsUnderKeyboard());
    }

    @Test
    public void aGapUnderTheKeyboardIsOneRegionAndTheBottomsOwnGapsAnother() {
        Slot over = new Slot(Edge.BOTTOM, 0, 10f, 0f, 0f, 10f, 10f);
        Slot under = new Slot(Edge.BOTTOM, 0, 20f, 0f, 15f, 10f, 20f, true);
        Slot top = new Slot(Edge.TOP, 0, 0f, 0f, 0f, 10f, 5f, true);
        assertFalse(over.sameGroup(under));
        assertTrue(under.sameGroup(new Slot(Edge.BOTTOM, 1, 18f, 0f, 16f, 10f, 20f, true)));
        assertFalse("only the bottom has an under side", top.underKeyboard);
    }

    @Test
    public void everyBarIsNamedForAnElementAndBackAgain() {
        for (Bar bar : Bar.values()) assertSame(bar, Bar.of(bar.element()));
        assertSame(Element.AZ, Bar.AZ_INDEX.element());
    }

    @Test
    public void theStatusBarMovesBetweenEdgesAndMayHideLikeTheRest() {
        // Paging is the border drag, so nothing rides the status bar's swipe any more and the
        // tray is one of its targets like any other bar's.
        for (RowPlacement appsRow : RowPlacement.values()) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                Targets offered = targets(Bar.STATUS_BAR, orientation, layout(appsRow));
                assertEquals(orientation + ": a column down the side is allowed in both",
                    EVERY_EDGE, edges(offered));
                assertTrue("the status bar may be put away", offered.tray);
            }
        }
    }

    @Test
    public void aRowStandsOnAnyEdgeInEitherOrientationAndMayHide() {
        for (Bar bar : new Bar[]{Bar.APPS_ROW}) {
            for (RowPlacement appsRow : RowPlacement.values()) {
                for (PlaceOrientation orientation : PlaceOrientation.values()) {
                    Targets offered = targets(bar, orientation, layout(appsRow));
                    assertEquals(bar + " " + orientation, EVERY_EDGE, edges(offered));
                    assertTrue(bar + " may hide", offered.tray);
                    assertFalse(offered.isEmpty());
                }
            }
        }
    }

    @Test
    public void anEdgeOffersOneMoreGapThanItHasBandsTheLiftedBarIsNot() {
        // The status bar along the top, and the A-Z index and the pinned apps stacked along the
        // bottom.
        PlaceLayout layout = layout(RowPlacement.BOTTOM);

        Targets letters = targets(Bar.AZ_INDEX, PlaceOrientation.PORTRAIT, layout);
        assertEquals("lifting the letters leaves one band down there, so two gaps",
            2, letters.gapsOn(Edge.BOTTOM));
        assertEquals("the status bar is the top's only band", 2, letters.gapsOn(Edge.TOP));
        assertEquals("both sides are bare", 1, letters.gapsOn(Edge.LEFT));
        assertEquals(1, letters.gapsOn(Edge.RIGHT));

        Targets status = targets(Bar.STATUS_BAR, PlaceOrientation.PORTRAIT, layout);
        assertEquals("two bands down there and the status bar is neither of them",
            3, status.gapsOn(Edge.BOTTOM));
        assertEquals("its own edge holds only itself", 1, status.gapsOn(Edge.TOP));
        assertTrue(status.offers(Edge.LEFT));
    }

    @Test
    public void theAzIndexRidingThePinnedAppsCanBeDraggedOffTheRow() {
        // Riding is the two of them sharing an edge, so the index is lifted and dropped like any
        // other band: every edge is offered, and one of them is the row's own.
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            Targets riding = targets(Bar.AZ_INDEX, orientation, layout(RowPlacement.BOTTOM));
            assertEquals(orientation.toString(), EVERY_EDGE, edges(riding));
            assertTrue("hiding it is still a drag's other answer", riding.tray);
            assertFalse(riding.isEmpty());
        }
    }

    @Test
    public void aHiddenAzIndexUnderThePinnedAppsComesBackToAnyEdge() {
        // Its chip in the tray is lifted like any other bar and lands wherever it is
        // dropped; the bottom is simply where it rejoins the row.
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            Targets hidden = targets(Bar.AZ_INDEX, orientation, layout(RowPlacement.BOTTOM, false));
            assertEquals(orientation.toString(), EVERY_EDGE, edges(hidden));
            assertTrue(hidden.tray);
        }
    }

    @Test
    public void theAzIndexGetsEdgesOfItsOwnOnceThePinnedAppsAreOffTheBottom() {
        for (RowPlacement standingAlone
            : new RowPlacement[]{RowPlacement.HIDDEN, RowPlacement.LEFT, RowPlacement.RIGHT}) {
            for (PlaceOrientation orientation : PlaceOrientation.values()) {
                Targets offered =
                    targets(Bar.AZ_INDEX, orientation, layout(standingAlone));
                assertEquals("apps row " + standingAlone + ", " + orientation,
                    EVERY_EDGE, edges(offered));
                assertTrue(offered.tray);
            }
        }
    }

    @Test
    public void anAlreadyHiddenAzIndexIsOfferedTheSameEdgesItWouldStandOn() {
        // A chip in the tray is lifted like any bar and dropped on the same slots; the stored
        // shown/hidden switch is not what decides where it may go.
        Targets hidden = targets(Bar.AZ_INDEX, PlaceOrientation.LANDSCAPE,
            layout(RowPlacement.HIDDEN, false));
        assertEquals(EVERY_EDGE, edges(hidden));
        assertTrue(hidden.tray);
    }

    // ---- Hit-testing ---------------------------------------------------------------------------

    private static final Slot TOP = new Slot(Edge.TOP, 0f, 0f, 100f, 20f);
    private static final Slot BOTTOM = new Slot(Edge.BOTTOM, 0f, 80f, 100f, 100f);
    private static final Slot LEFT = new Slot(Edge.LEFT, 0f, 0f, 20f, 100f);
    private static final Slot TRAY = new Slot(null, 0f, 120f, 100f, 150f);

    private static List<Slot> slots() {
        return Arrays.asList(TOP, BOTTOM, LEFT, TRAY);
    }

    @Test
    public void theSlotUnderTheFingerIsTheOneItIsInside() {
        assertSame(TOP, MiniatureDragPolicy.slotUnder(slots(), 60f, 10f));
        assertSame(BOTTOM, MiniatureDragPolicy.slotUnder(slots(), 60f, 90f));
        assertSame(LEFT, MiniatureDragPolicy.slotUnder(slots(), 10f, 50f));
        assertSame(TRAY, MiniatureDragPolicy.slotUnder(slots(), 50f, 130f));
        assertTrue("the tray is what hides a bar", TRAY.isTray());
        assertFalse(TOP.isTray());
    }

    @Test
    public void aFingerInTheCornerTwoSlotsShareTakesTheNearerOne() {
        // (10, 10) is inside both the top strip and the left column; the top strip's centre is
        // nearer, so that is what a drop there means.
        assertSame(TOP, MiniatureDragPolicy.slotUnder(slots(), 10f, 5f));
        assertSame(LEFT, MiniatureDragPolicy.slotUnder(slots(), 5f, 14f));
    }

    @Test
    public void aFingerOnNoSlotIsADropOnNothing() {
        assertNull(MiniatureDragPolicy.slotUnder(slots(), 60f, 50f));
        assertNull(MiniatureDragPolicy.slotUnder(slots(), 60f, 110f));
        assertNull(MiniatureDragPolicy.slotUnder(new ArrayList<>(), 60f, 10f));
    }

    @Test
    public void aGapKnowsWhichBandItWouldPutTheBarAbove() {
        // The rectangle is what a finger is tested against; the line is where the band would land.
        Slot gap = new Slot(Edge.BOTTOM, 2, 88f, 0f, 80f, 100f, 96f);
        assertEquals(2, gap.index);
        assertEquals(88f, gap.line, 0.0001f);
        assertFalse(gap.isTray());
    }

    // ---- The trash and its popup ---------------------------------------------------------------

    @Test
    public void theTrashIsOutlinedWhileNothingIsHiddenAndFilledOnceSomethingIs() {
        assertSame(MiniatureDragPolicy.TrashState.EMPTY, MiniatureDragPolicy.trashState(0));
        assertSame(MiniatureDragPolicy.TrashState.FILLED, MiniatureDragPolicy.trashState(1));
        assertSame(MiniatureDragPolicy.TrashState.FILLED, MiniatureDragPolicy.trashState(5));
        assertEquals("3", MiniatureDragPolicy.badgeText(3));
        assertEquals("a count that outgrows the disc is capped", "9+",
            MiniatureDragPolicy.badgeText(12));
    }
}
