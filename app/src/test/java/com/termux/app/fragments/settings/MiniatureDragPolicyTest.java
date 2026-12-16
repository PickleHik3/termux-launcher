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
        return new PlaceLayout(Edge.TOP, appsRow, azShown, Edge.BOTTOM, RowPlacement.BOTTOM,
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
        for (Bar bar : new Bar[] {Bar.APPS_ROW, Bar.AZ_INDEX, Bar.EXTRA_KEYS}) {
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

    // ---- How much width the canvas keeps --------------------------------------------------------

    private static PlaceLayout sideStack(Edge statusEdge, RowPlacement appsRow, boolean azShown,
                                         Edge azEdge, RowPlacement extraKeys) {
        return new PlaceLayout(statusEdge, appsRow, azShown, azEdge, extraKeys,
            KeyboardMode.RESIZE, KeyboardForm.DOCKED, 4, 5);
    }

    @Test
    public void aCanvasWithNothingDownItsSidesKeepsTheWholeWidth() {
        assertEquals(1f, MiniatureDragPolicy.canvasWidthFraction(layout(RowPlacement.BOTTOM)),
            0.0001f);
        assertFalse(MiniatureDragPolicy.warnsNarrowCanvas(layout(RowPlacement.BOTTOM),
            PlaceOrientation.PORTRAIT));
    }

    @Test
    public void oneColumnDownEachSideIsStillRoomEnoughToSayNothing() {
        // Two rows standing as columns take 15% of what is beside them each: 72% of the width is
        // left, which is above the line the old portrait refusal is replaced by.
        PlaceLayout two = sideStack(Edge.TOP, RowPlacement.LEFT, false, Edge.BOTTOM,
            RowPlacement.RIGHT);
        assertEquals(0.7225f, MiniatureDragPolicy.canvasWidthFraction(two), 0.0001f);
        assertFalse(MiniatureDragPolicy.warnsNarrowCanvas(two, PlaceOrientation.PORTRAIT));
    }

    @Test
    public void aPortraitCanvasUnderThreeFifthsOfTheWidthIsWorthALine() {
        // The status bar, the pinned apps, the extra keys and the A-Z index all standing down the
        // left: 59% of the width left, and the editor says so.
        PlaceLayout four = sideStack(Edge.LEFT, RowPlacement.LEFT, true, Edge.LEFT,
            RowPlacement.LEFT);
        assertTrue(MiniatureDragPolicy.canvasWidthFraction(four)
            < MiniatureDragPolicy.NARROW_CANVAS_FRACTION);
        assertTrue(MiniatureDragPolicy.warnsNarrowCanvas(four, PlaceOrientation.PORTRAIT));
        assertFalse("landscape has the width to spare",
            MiniatureDragPolicy.warnsNarrowCanvas(four, PlaceOrientation.LANDSCAPE));

        // One band fewer and it is not worth a line.
        PlaceLayout three = sideStack(Edge.LEFT, RowPlacement.LEFT, false, Edge.BOTTOM,
            RowPlacement.LEFT);
        assertFalse(MiniatureDragPolicy.warnsNarrowCanvas(three, PlaceOrientation.PORTRAIT));
    }

    @Test
    public void aBandCostsTheSameWhicheverSideItStandsOn() {
        PlaceLayout left = sideStack(Edge.TOP, RowPlacement.LEFT, false, Edge.BOTTOM,
            RowPlacement.HIDDEN);
        PlaceLayout right = sideStack(Edge.TOP, RowPlacement.RIGHT, false, Edge.BOTTOM,
            RowPlacement.HIDDEN);
        assertEquals(MiniatureDragPolicy.canvasWidthFraction(left),
            MiniatureDragPolicy.canvasWidthFraction(right), 0.0001f);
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
