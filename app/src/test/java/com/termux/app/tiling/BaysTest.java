package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Workspace is a row of bays (spec "The tiling wall", ADR 0048, ADR 0050): new windows split the
 * focused one along its longer side up to the bay's cap, then a new bay; Auto tile off; closing, wide views, push
 * resize with its anchor and home, navigation by the layout's shape, and the saved form.
 */
public class BaysTest {

    private static final float EPS = 0.01f;
    /** A portrait phone's room at density 1: 400 x 800, gap 8. */
    private static final float W = 400f;
    private static final float H = 800f;
    private static final float GAP = 8f;
    private static final Bays.Metrics PHONE = new Bays.Metrics(W, H, GAP, 1f, 0f, 0f);

    private static List<long[]> tiles(long... ids) {
        List<long[]> out = new ArrayList<>();
        for (long id : ids) out.add(new long[] {id});
        return out;
    }

    /** Opens {@code ids} one by one, each focused as it opens, as the stack does. */
    private static Bays.State open(long... ids) {
        Bays.State state = null;
        for (int i = 0; i < ids.length; i++) {
            state = Bays.sync(tiles(Arrays.copyOf(ids, i + 1)), state, ids[i], PHONE);
        }
        return state;
    }

    private static Bays.Placed at(Bays.Arranged arranged, long id) {
        for (Bays.Placed p : arranged.placed) if (p.id == id) return p;
        throw new AssertionError("no window " + id);
    }

    private static void assertRect(Bays.Placed p, float l, float t, float r, float b) {
        assertEquals("left of " + p.id, l, p.left, EPS);
        assertEquals("top of " + p.id, t, p.top, EPS);
        assertEquals("right of " + p.id, r, p.right, EPS);
        assertEquals("bottom of " + p.id, b, p.bottom, EPS);
    }

    // ---- new windows split where you are (ADR 0050) ----------------------------------------------

    @Test
    public void theFirstWindowFillsTheBay() {
        Bays.Arranged a = Bays.arrange(open(1), PHONE);
        assertRect(at(a, 1), 0, 0, W, H);
        assertEquals(1, a.bays.size());
    }

    @Test
    public void theSecondSplitsItIntoTwoRows() {
        Bays.Arranged a = Bays.arrange(open(1, 2), PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 2), 0, 404, W, H);
    }

    @Test
    public void theThirdSplitsTheBottomRowSideBySideIntoAT() {
        Bays.Arranged a = Bays.arrange(open(1, 2, 3), PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 2), 0, 404, 196, H);
        assertRect(at(a, 3), 204, 404, W, H);
    }

    @Test
    public void theFourthOpensANewBayToTheRightAndSplittingStartsAgain() {
        Bays.State state = open(1, 2, 3, 4, 5);
        assertEquals(2, state.bays.size());
        Bays.Arranged a = Bays.arrange(state, PHONE);
        // The view rests on the new bay.
        assertEquals(W + GAP, a.scroll, EPS);
        assertRect(at(a, 4), W + GAP, 0, 2 * W + GAP, 396);
        assertRect(at(a, 5), W + GAP, 404, 2 * W + GAP, H);
    }

    @Test
    public void aNewWindowSplitsTheFocusedOneWhereverItIs() {
        // Window 1 (the top) keeps focus while two more open: the second goes under it, the third
        // splits the top row, the wider of its sides.
        Bays.State state = Bays.sync(tiles(1), null, 1, PHONE);
        state = Bays.sync(tiles(1, 2), state, 1, PHONE);
        state = Bays.sync(tiles(1, 2, 3), state, 1, PHONE);
        Bays.Arranged a = Bays.arrange(state, PHONE);
        assertRect(at(a, 1), 0, 0, 196, 396);
        assertRect(at(a, 3), 204, 0, W, 396);
        assertRect(at(a, 2), 0, 404, W, H);
        assertEquals(1, state.bays.size());
    }

    @Test
    public void aBayWiderThanTallSplitsSideBySideFirstAndHoldsFour() {
        Bays.Metrics wide = new Bays.Metrics(800f, 400f, GAP, 1f, 0f, 0f);
        Bays.State state = null;
        for (long id = 1; id <= 5; id++) {
            long[] ids = new long[(int) id];
            for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
            state = Bays.sync(tiles(ids), state, id, wide);
        }
        Bays.Arranged a = Bays.arrange(state, wide);
        // Left and right first, then the right one (taller than wide) splits top and bottom, then
        // the bottom right (wider than tall) side by side; the fifth is a new bay.
        assertRect(at(a, 1), 0, 0, 396, 400);
        assertRect(at(a, 2), 404, 0, 800, 196);
        assertRect(at(a, 3), 404, 204, 598, 400);
        assertRect(at(a, 4), 606, 204, 800, 400);
        assertEquals(2, state.bays.size());
        assertEquals(5, state.bays.get(1).windows()[0]);
    }

    @Test
    public void everySplitIsTheOnePlacementNamedAndTheCapOpensTheNextBay() {
        // Parity with BayPlacement: each new window lands as the policy said for the focused
        // window's box at home, beside or below it, until the cap opens a new bay.
        Bays.Metrics[] rooms = {PHONE, new Bays.Metrics(800f, 400f, GAP, 1f, 0f, 0f)};
        for (Bays.Metrics room : rooms) {
            boolean wide = room.width / Bays.baysShown(room.width, room.density, room.gap) > room.height;
            Bays.State state = Bays.sync(tiles(1), null, 1, room);
            for (long id = 2; id <= 9; id++) {
                Bays.Arranged before = Bays.arrange(state, room);
                Bays.Placed focused = at(before, id - 1);
                int bay = state.bayOf(id - 1);
                BayPlacement.Kind kind = BayPlacement.place(true, state.bays.get(bay).size(), wide,
                    focused.right - focused.left, focused.bottom - focused.top, GAP, 0f, 0f);
                long[] ids = new long[(int) id];
                for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
                state = Bays.sync(tiles(ids), state, id, room);
                Bays.Arranged after = Bays.arrange(state, room);
                Bays.Placed old = at(after, id - 1);
                Bays.Placed added = at(after, id);
                switch (kind) {
                    case SPLIT_BESIDE:
                        assertEquals(old.top, added.top, EPS);
                        assertEquals(old.right + GAP, added.left, EPS);
                        assertEquals(focused.right, added.right, EPS);
                        break;
                    case SPLIT_BELOW:
                        assertEquals(old.left, added.left, EPS);
                        assertEquals(old.bottom + GAP, added.top, EPS);
                        assertEquals(focused.bottom, added.bottom, EPS);
                        break;
                    default:
                        assertEquals(bay + 1, state.bayOf(id));
                        assertEquals(1, state.bays.get(bay + 1).size());
                        assertEquals(BayPlacement.cap(wide), state.bays.get(bay).size());
                }
            }
        }
    }

    @Test
    public void windowsRestoredBeforeTheFirstMeasureFillABayByTheCapNotABayEach() {
        Bays.Metrics unmeasured = new Bays.Metrics(0f, 0f, GAP, 1f, 0f, 0f);
        Bays.State state = Bays.sync(tiles(1, 2, 3, 4), null, 1, unmeasured);
        assertEquals(2, state.bays.size());
        assertEquals(3, state.bays.get(0).size());
        assertEquals(4, state.bays.get(1).windows()[0]);
    }

    @Test
    public void aBayHoldingMoreThanItsCapTakesNoMoreWindows() {
        Bays.State state = open(1, 2, 3);
        state = Bays.split(state, 3, 4, true, PHONE);
        assertEquals(4, state.bays.get(0).size());
        state = Bays.sync(tiles(1, 2, 3, 4, 5), state, 4, PHONE);
        assertEquals(2, state.bays.size());
        assertEquals(5, state.bays.get(1).windows()[0]);
    }

    @Test
    public void aLandscapeBayOfFourTurnedPortraitOpensANewBayForTheNextWindow() {
        Bays.Metrics wide = new Bays.Metrics(800f, 400f, GAP, 1f, 0f, 0f);
        Bays.State state = null;
        for (int n = 1; n <= 4; n++) {
            long[] ids = new long[n];
            for (int i = 0; i < n; i++) ids[i] = i + 1;
            state = Bays.sync(tiles(ids), state, n, wide);
        }
        assertEquals(1, state.bays.size());
        state = Bays.sync(tiles(1, 2, 3, 4, 5), state, 4, PHONE);
        assertEquals(2, state.bays.size());
        assertEquals(5, state.bays.get(1).windows()[0]);
    }

    @Test
    public void withAutoTileOffEveryNewWindowIsABayToTheRight() {
        Bays.State state = Bays.sync(tiles(1), null, 1, PHONE, false);
        state = Bays.sync(tiles(1, 2), state, 2, PHONE, false);
        state = Bays.sync(tiles(1, 2, 3), Bays.focus(state, 1), 3, PHONE, false);
        assertEquals(3, state.bays.size());
        // Right of the bay in front (window 1's), so before window 2's.
        assertEquals(3, state.bays.get(1).windows()[0]);
        assertEquals(2, state.bays.get(2).windows()[0]);
    }

    @Test
    public void aSplitThatWouldFallUnderTheLeastPaneOpensANewBay() {
        Bays.Metrics tight = PHONE.withMinimum(200f, 0f);
        Bays.State state = Bays.sync(tiles(1), null, 1, tight);
        state = Bays.sync(tiles(1, 2), state, 2, tight);
        // Window 2 is 400 x 396, wider than tall: side by side would leave 196 wide, under 200.
        state = Bays.sync(tiles(1, 2, 3), state, 3, tight);
        assertEquals(2, state.bays.size());
    }

    // ---- closing -----------------------------------------------------------------------------------

    @Test
    public void closingABottomPaneOfATWidensTheOther() {
        Bays.State state = Bays.sync(tiles(1, 3), open(1, 2, 3), 3, PHONE);
        Bays.Arranged a = Bays.arrange(state, PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 3), 0, 404, W, H);
    }

    @Test
    public void closingTheTopLetsTheBottomRowGrowUpwardAndTheNextWindowSplitsTheFocusedOne() {
        Bays.State state = Bays.sync(tiles(2, 3), open(1, 2, 3), 2, PHONE);
        Bays.Arranged a = Bays.arrange(state, PHONE);
        // A bay of two can be two columns.
        assertRect(at(a, 2), 0, 0, 196, H);
        assertRect(at(a, 3), 204, 0, W, H);
        // The next window splits the focused one, the left column, top and bottom.
        state = Bays.sync(tiles(2, 3, 4), state, 4, PHONE);
        a = Bays.arrange(state, PHONE);
        assertRect(at(a, 2), 0, 0, 196, 396);
        assertRect(at(a, 4), 0, 404, 196, H);
        assertRect(at(a, 3), 204, 0, W, H);
        assertEquals(1, state.bays.size());
    }

    @Test
    public void anEmptyBayGoesAway() {
        Bays.State state = Bays.sync(tiles(1, 2, 3), open(1, 2, 3, 4), 3, PHONE);
        assertEquals(1, state.bays.size());
    }

    // ---- where focus lands when a bay's last window goes ---------------------------------------------

    private static Bays.State threeBays() {
        return Bays.newBay(Bays.newBay(open(1), 2), 3);
    }

    @Test
    public void theLastWindowOfABayLandsOnTheBayVisitedLast() {
        Bays.State state = Bays.focus(threeBays(), 1);
        // 1 is focused, 3 was in focus before it, then 2: not the neighbour 2 but 3.
        assertEquals(3, Bays.landingAfterClose(state, 1));
        state = Bays.focus(Bays.focus(state, 2), 1);
        assertEquals(2, Bays.landingAfterClose(state, 1));
    }

    @Test
    public void withNoTrailItLandsOnTheBayLeftElseRight() {
        Bays.State saved = Bays.decode(Bays.encode(threeBays()));
        assertEquals(2, Bays.landingAfterClose(saved, 3));
        assertEquals(1, Bays.landingAfterClose(saved, 2));
        assertEquals("first bay: right", 2, Bays.landingAfterClose(saved, 1));
    }

    @Test
    public void theLandingBayGivesTheWindowFocusedLastInIt() {
        Bays.State state = open(1, 2, 3);
        state = Bays.newBay(state, 4);
        state = Bays.focus(Bays.focus(state, 2), 3);
        state = Bays.focus(state, 4);
        assertEquals(3, Bays.landingAfterClose(state, 4));
    }

    @Test
    public void aWindowSharingItsBayAndAWindowOutsideTheBaysHaveNoLanding() {
        assertEquals(Bays.NONE, Bays.landingAfterClose(open(1, 2), 2));
        assertEquals(Bays.NONE, Bays.landingAfterClose(threeBays(), 99));
        assertEquals(Bays.NONE, Bays.landingAfterClose(open(1), 1));
    }

    @Test
    public void theTrailSurvivesAWindowGoingFromABayThatStays() {
        Bays.State state = Bays.focus(Bays.split(threeBays(), 3, 4, false, PHONE), 1);
        state = Bays.remove(state, 3);
        assertEquals("bay with 4 still stands in the trail", 4, Bays.landingAfterClose(state, 1));
    }

    @Test
    public void aBayKeepsItsPlaceInTheTrailWhenItsMarkerWindowGoesThroughSync() {
        // Bays: [1 2] [3] [4]; visit the first bay (2 last), then 4, then 3.
        Bays.State state = open(1, 2);
        state = Bays.newBay(state, 3);
        state = Bays.newBay(state, 4);
        state = Bays.focus(Bays.focus(state, 2), 3);
        assertEquals(2, Bays.landingAfterClose(state, 3));
        // Window 2, the first bay's marker, exits in the background; window 1 stays in that bay.
        Bays.State synced = Bays.sync(tiles(1, 3, 4), state, 3, PHONE);
        assertEquals("the bay visited last still is the bay left", 1, Bays.landingAfterClose(synced, 3));
    }

    @Test
    public void tabMergeKeepsTheSurvivingBaysVisit() {
        // Bays: [1 2] [3 4] [5]; visit 3, then 5.
        Bays.State state = open(1, 2);
        state = Bays.newBay(state, 3);
        state = Bays.split(state, 3, 4, false, PHONE);
        state = Bays.newBay(state, 5);
        state = Bays.focus(Bays.focus(state, 3), 5);
        assertEquals(3, Bays.landingAfterClose(state, 5));
        // Window 3 joins 1's tab group: its leaf is in the first bay; window 4 stays in the second.
        java.util.List<long[]> tiles = new java.util.ArrayList<>();
        tiles.add(new long[] {1, 3});
        tiles.add(new long[] {2});
        tiles.add(new long[] {4});
        tiles.add(new long[] {5});
        Bays.State synced = Bays.sync(tiles, state, 5, PHONE);
        assertEquals("the second bay, not the one the tab went to", 4, Bays.landingAfterClose(synced, 5));
    }

    @Test
    public void theTrailMovesWithASwapAcrossBays() {
        Bays.State state = threeBays();
        state = Bays.focus(Bays.focus(state, 3), 1);
        // The focused window 1 trades places with 2: it stands in the middle bay now.
        state = Bays.swap(state, 1, 2);
        assertEquals("the bay it left, visited just before", 2, Bays.landingAfterClose(state, 1));
        assertEquals(1, state.bayOf(1));
        assertEquals(0, state.bayOf(2));
    }

    // ---- manual splits -------------------------------------------------------------------------------

    @Test
    public void aManualSplitGoesPastThreeDownToTheMinimumPaneSize() {
        Bays.State state = open(1, 2, 3);
        Bays.State split = Bays.split(state, 3, 4, false, PHONE.withMinimum(60f, 60f));
        assertNotNull(split);
        Bays.Arranged a = Bays.arrange(split, PHONE);
        assertRect(at(a, 3), 204, 404, W, 598);
        assertRect(at(a, 4), 204, 606, W, H);
        assertEquals(1, split.bays.size());
        // Too small to split again side by side at 120 wide.
        assertNull(Bays.split(split, 4, 5, true, PHONE.withMinimum(120f, 60f)));
    }

    @Test
    public void theNewBayKeyOpensAFullScreenBayRightOfTheFocusedOne() {
        Bays.State state = Bays.newBay(open(1, 2), 3);
        state = Bays.newBay(Bays.focus(state, 1), 4);
        assertEquals(3, state.bays.size());
        assertEquals(4, state.bays.get(1).windows()[0]);
        assertEquals(3, state.bays.get(2).windows()[0]);
        assertEquals(4, state.focused);
    }

    // ---- wide views --------------------------------------------------------------------------------

    @Test
    public void aWideViewShowsAsManyWholeBaysAsFitEachAtLeast480dp() {
        assertEquals(1, Bays.baysShown(800f, 1f, GAP));
        assertEquals(2, Bays.baysShown(1000f, 1f, GAP));
        assertEquals(3, Bays.baysShown(1500f, 1f, GAP));
        Bays.Metrics tablet = new Bays.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        Bays.Arranged a = Bays.arrange(open(1, 2, 3, 4), tablet);
        assertEquals(496f, a.bays.get(0).right - a.bays.get(0).left, EPS);
        assertEquals(504f, a.bays.get(1).left, EPS);
    }

    // ---- push resize -------------------------------------------------------------------------------

    @Test
    public void pushingOutwardGrowsTheAnchoredWindowAndItsBayMatesSlideAtTheirOwnSize() {
        Bays.State state = open(1, 2, 3);
        // The edge between the bottom panes, dragged right: bottom left is behind the finger.
        Bays.Edge edge = Bays.edgeBetween(state, 2, 3, PHONE);
        assertNotNull(edge);
        Bays.Drag drag = Bays.beginDrag(state, edge, 1, PHONE);
        Bays.State pushed = drag.to(60f);
        Bays.Arranged a = Bays.arrange(pushed, PHONE);
        assertRect(at(a, 2), 0, 404, 256, H);
        // Bottom right keeps its size, slides right and is clipped at the bay's edge.
        assertRect(at(a, 3), 264, 404, 460, H);
        assertEquals(W, a.bays.get(0).right, EPS);
        // Back to home undoes it.
        Bays.Arranged home = Bays.arrange(drag.to(0f), PHONE);
        assertRect(at(home, 3), 204, 404, W, H);
    }

    @Test
    public void pastHomeTheAnchoredWindowShrinksAndItsNeighbourGrowsAndHomeMovesThere() {
        Bays.State state = open(1, 2, 3);
        Bays.Drag drag = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), 1, PHONE);
        Bays.State shrunk = drag.to(-50f);
        Bays.Arranged a = Bays.arrange(shrunk, PHONE);
        assertRect(at(a, 2), 0, 404, 146, H);
        assertRect(at(a, 3), 154, 404, W, H);
        // A double tap undoes pushes only: the new home stays.
        Bays.Arranged after = Bays.arrange(Bays.unpush(shrunk, Bays.edgeBetween(shrunk, 2, 3, PHONE)), PHONE);
        assertRect(at(after, 2), 0, 404, 146, H);
    }

    @Test
    public void theFirstMovementPicksTheWindowAndTheDragNeverSwitches() {
        Bays.State state = open(1, 2, 3);
        // Moving left first: bottom right is behind the finger and grows leftward.
        Bays.Drag drag = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), -1, PHONE);
        Bays.Arranged a = Bays.arrange(drag.to(-60f), PHONE);
        assertRect(at(a, 3), 144, 404, W, H);
        assertRect(at(a, 2), -60, 404, 136, H);
        // Coming back right past home makes bottom right smaller: still the same window.
        Bays.Arranged past = Bays.arrange(drag.to(40f), PHONE);
        assertRect(at(past, 3), 244, 404, W, H);
        assertRect(at(past, 2), 0, 404, 236, H);
    }

    // ---- a later drag continues a push ---------------------------------------------------------

    private static Bays.State pushedAndLifted(Bays.State state, long a, long b, int firstMove, float travel) {
        return Bays.beginDrag(state, Bays.edgeBetween(state, a, b, PHONE), firstMove, PHONE).to(travel);
    }

    private static void assertContinues(Bays.State lifted, long a, long b, boolean horizontalEdge) {
        Bays.Arranged base = Bays.arrange(lifted, PHONE);
        Bays.Edge edge = Bays.edgeBetween(lifted, a, b, PHONE);
        // Whichever way the finger first moves, the pushed window is the one that changes.
        for (int firstMove : new int[] {-1, 1}) {
            Bays.Drag drag = Bays.beginDrag(lifted, edge, firstMove, PHONE);
            float home = drag.homeTravel();
            assertTrue(Math.abs(home) > 10f);
            // Part way back: the push is reduced, the other window keeps its size.
            Bays.Arranged part = Bays.arrange(drag.to(home / 2f), PHONE);
            assertEquals(size(at(base, b), horizontalEdge), size(at(part, b), horizontalEdge), EPS);
            assertTrue(size(at(part, a), horizontalEdge) < size(at(base, a), horizontalEdge));
            assertTrue(size(at(part, a), horizontalEdge) > size(at(Bays.arrange(drag.to(home), PHONE), a), horizontalEdge));
            // Exactly home: both at their shares, nothing pushed.
            Bays.Arranged atHome = Bays.arrange(drag.to(home), PHONE);
            for (Bays.Edge e : atHome.edges) if (e.path.length == edge.path.length) assertTrue(e.atHome);
            // Past home: the pushed window is smaller than its share, the other larger, both whole.
            Bays.Arranged past = Bays.arrange(drag.to(home + Math.signum(home) * 40f), PHONE);
            assertTrue(size(at(past, a), horizontalEdge) < size(at(atHome, a), horizontalEdge) - 1f);
            assertTrue(size(at(past, b), horizontalEdge) > size(at(atHome, b), horizontalEdge) + 1f);
            float bay = horizontalEdge ? past.bays.get(0).bottom - past.bays.get(0).top : past.bays.get(0).right - past.bays.get(0).left;
            assertEquals(bay, size(at(past, a), horizontalEdge) + size(at(past, b), horizontalEdge) + 8f, EPS);
        }
    }

    private static float size(Bays.Placed p, boolean horizontalEdge) {
        return horizontalEdge ? p.bottom - p.top : p.right - p.left;
    }

    @Test
    public void aLaterDragBackUndoesAPushToTheRightThenShrinksThePushedWindow() {
        Bays.State state = open(1, 2, 3);
        assertContinues(pushedAndLifted(state, 2, 3, 1, 60f), 2, 3, false);
    }

    @Test
    public void aLaterDragContinuesAPushOfTheSecondPart() {
        Bays.State state = open(1, 2, 3);
        assertContinues(pushedAndLifted(state, 2, 3, -1, -60f), 3, 2, false);
    }

    @Test
    public void aLaterDragContinuesAVerticalPush() {
        Bays.State state = open(1, 2, 3);
        assertContinues(pushedAndLifted(state, 1, 2, 1, 100f), 1, 2, true);
    }

    @Test
    public void aDragOnAnUnpushedEdgeStillFollowsTheFirstMovement() {
        Bays.State state = open(1, 2, 3);
        Bays.Edge edge = Bays.edgeBetween(state, 2, 3, PHONE);
        assertTrue(Bays.beginDrag(state, edge, 1, PHONE).anchorsFirst());
        assertTrue(!Bays.beginDrag(state, edge, -1, PHONE).anchorsFirst());
    }

    @Test
    public void aPushedWindowKeepsAtLeast28dpInView() {
        Bays.State state = open(1, 2, 3);
        Bays.Drag drag = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), 1, PHONE);
        Bays.Arranged a = Bays.arrange(drag.to(1000f), PHONE);
        assertEquals(W - 28f, at(a, 3).left, EPS);
    }

    @Test
    public void pushingDownSlidesTheBottomRowUnderTheBaysBottom() {
        Bays.State state = open(1, 2, 3);
        Bays.Drag drag = Bays.beginDrag(state, Bays.edgeBetween(state, 1, 2, PHONE), 1, PHONE);
        Bays.Arranged a = Bays.arrange(drag.to(100f), PHONE);
        assertRect(at(a, 1), 0, 0, W, 496);
        assertRect(at(a, 2), 0, 504, 196, 900);
        assertRect(at(a, 3), 204, 504, W, 900);
    }

    @Test
    public void focusingAPushedWindowBringsItInAndPushesTheOtherOffTheOppositeSide() {
        Bays.State state = open(1, 2, 3);
        Bays.State pushed = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(60f);
        Bays.Arranged a = Bays.arrange(Bays.focus(pushed, 3), PHONE);
        assertRect(at(a, 3), 204, 404, W, H);
        assertRect(at(a, 2), -60, 404, 196, H);
    }

    @Test
    public void edgesAtHomeAndPushedAreTold() {
        Bays.State state = open(1, 2, 3);
        Bays.Arranged a = Bays.arrange(state, PHONE);
        assertEquals(2, a.edges.size());
        for (Bays.Edge e : a.edges) assertTrue(e.atHome);
        Bays.State pushed = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(30f);
        boolean anyPushed = false;
        for (Bays.Edge e : Bays.arrange(pushed, PHONE).edges) anyPushed |= !e.atHome;
        assertTrue(anyPushed);
    }

    // ---- navigation --------------------------------------------------------------------------------

    @Test
    public void leftAndRightMoveInsideTheBayThenToTheNextBay() {
        Bays.State state = open(1, 2, 3, 4);
        assertEquals(3, Bays.neighbour(state, 2, Bays.RIGHT, PHONE));
        assertEquals(4, Bays.neighbour(state, 3, Bays.RIGHT, PHONE));
        assertEquals(3, Bays.neighbour(state, 4, Bays.LEFT, PHONE));
    }

    @Test
    public void aRowSwipeLandsOnTheNextBaysLastFocusedWindow() {
        // Bay 0 holds 1, 2, 3 (portrait cap); bay 1 holds 4 and 5.
        Bays.State state = open(1, 2, 3, 4, 5);
        assertEquals(0, state.bayOf(3));
        assertEquals(1, state.bayOf(5));
        assertEquals(5, Bays.bayStep(state, 1, 1));
        assertEquals(3, Bays.bayStep(state, 4, -1));
        state = Bays.focus(state, 2);
        assertEquals(2, Bays.bayStep(state, 5, -1));
        state = Bays.focus(state, 4);
        assertEquals(4, Bays.bayStep(state, 2, 1));
    }

    @Test
    public void aRowSwipePastTheEndsOrFromOutsideTheBaysGoesNowhere() {
        Bays.State state = open(1, 2, 3, 4);
        assertEquals(Bays.NONE, Bays.bayStep(state, 1, -1));
        assertEquals(Bays.NONE, Bays.bayStep(state, 4, 1));
        assertEquals(Bays.NONE, Bays.bayStep(state, 99, 1));
        assertEquals(Bays.NONE, Bays.bayStep(state, 1, 0));
    }

    @Test
    @SuppressWarnings("ConstantConditions")
    public void aRowSwipeOntoAnEmptyBayGoesNowhere() {
        List<Bays.Bay> bays = new ArrayList<>();
        bays.add(new Bays.Bay(new Bays.Leaf(1), new long[] {1}));
        bays.add(new Bays.Bay(null, new long[0]));
        Bays.State state = new Bays.State(bays, 1, 0);
        assertEquals(Bays.NONE, Bays.bayStep(state, 1, 1));
    }

    @Test
    public void upAndDownMoveInsideTheBayAndAtItsEdgeLeaveIt() {
        Bays.State state = open(1, 2, 3);
        assertEquals(1, Bays.neighbour(state, 3, Bays.UP, PHONE));
        assertEquals(Bays.EDGE, Bays.neighbour(state, 1, Bays.UP, PHONE));
        assertEquals(Bays.EDGE, Bays.neighbour(state, 2, Bays.DOWN, PHONE));
    }

    // ---- the stack's axis: where a Workspace's edge leads (StackAxis) -------------------------------

    @Test
    public void belowAWorkspaceEdgeLeadsUpAndDownAndSidewaysEndsThere() {
        Bays.State state = open(1, 2, 3, 4);
        assertEquals(Bays.EDGE, Bays.neighbour(state, 1, Bays.UP, PHONE, StackAxis.BELOW));
        assertEquals(Bays.NONE, Bays.neighbour(state, 1, Bays.LEFT, PHONE, StackAxis.BELOW));
        assertEquals(Bays.NONE, Bays.neighbour(state, 4, Bays.RIGHT, PHONE, StackAxis.BELOW));
        assertEquals(Bays.NONE, Bays.bayStep(state, 4, 1, StackAxis.BELOW));
    }

    @Test
    public void besideOnlyWorkspaceOnesFirstBayLeadsSidewaysToHome() {
        Bays.State state = open(1, 2, 3, 4);
        assertEquals(Bays.EDGE, Bays.neighbour(state, 1, Bays.LEFT, PHONE, StackAxis.BESIDE, 1));
        assertEquals(Bays.EDGE, Bays.bayStep(state, 1, -1, StackAxis.BESIDE, 1));
        assertEquals("nothing right of a Workspace", Bays.NONE, Bays.neighbour(state, 4, Bays.RIGHT, PHONE, StackAxis.BESIDE, 1));
        assertEquals(Bays.NONE, Bays.bayStep(state, 4, 1, StackAxis.BESIDE, 1));
        assertEquals("Workspace 2 has nothing to its left", Bays.NONE,
            Bays.neighbour(state, 1, Bays.LEFT, PHONE, StackAxis.BESIDE, 2));
    }

    @Test
    public void besideUpAndDownGoBetweenWorkspacesButAboveWorkspaceOne() {
        Bays.State state = open(1, 2, 3);
        assertEquals("Home is left of Workspace 1, not above", Bays.NONE,
            Bays.neighbour(state, 1, Bays.UP, PHONE, StackAxis.BESIDE, 1));
        assertEquals(Bays.EDGE, Bays.neighbour(state, 2, Bays.DOWN, PHONE, StackAxis.BESIDE, 1));
        assertEquals(Bays.EDGE, Bays.neighbour(state, 1, Bays.UP, PHONE, StackAxis.BESIDE, 2));
    }

    @Test
    public void besideStillMovesInsideTheBayAndBetweenBays() {
        Bays.State state = open(1, 2, 3, 4);
        assertEquals(1, Bays.neighbour(state, 3, Bays.UP, PHONE, StackAxis.BESIDE));
        assertEquals(3, Bays.neighbour(state, 2, Bays.RIGHT, PHONE, StackAxis.BESIDE));
        assertEquals(5, Bays.bayStep(open(1, 2, 3, 4, 5), 1, 1, StackAxis.BESIDE));
    }

    @Test
    public void twoCandidatesGoToTheOneFocusedLastAndAFirstVisitPicksBottomLeft() {
        // Three windows come at once (a restore) with the top one focused: neither bottom pane was visited.
        Bays.State state = Bays.sync(tiles(1, 2, 3), null, 1, PHONE);
        assertEquals("first visit going down: bottom left", 2, Bays.neighbour(state, 1, Bays.DOWN, PHONE));
        state = Bays.focus(Bays.focus(state, 3), 1);
        assertEquals(3, Bays.neighbour(state, 1, Bays.DOWN, PHONE));
    }

    @Test
    public void enteringABayFromTheSideGoesToTheOneFocusedLastElseTheTop() {
        Bays.State state = open(1, 2, 3, 4, 5, 6);
        // Bay 1's right side holds the top and bottom right; bottom right was focused last.
        assertEquals(3, Bays.neighbour(Bays.focus(state, 4), 4, Bays.LEFT, PHONE));
        // The saved form keeps the visits.
        Bays.State back = Bays.sync(tiles(1, 2, 3, 4, 5, 6), Bays.decode(Bays.encode(state)), 4, PHONE);
        assertEquals(3, Bays.neighbour(back, 4, Bays.LEFT, PHONE));
        // From the columns form no window has been visited: the top one.
        Bays.State cold = Bays.sync(tiles(1, 2, 3, 4), Bays.decode(
            "{\"columns\":[{\"windows\":[1,2]},{\"windows\":[3]},{\"windows\":[4]}]}"), 4, PHONE);
        assertEquals(3, Bays.neighbour(cold, 4, Bays.LEFT, PHONE));
        assertEquals(1, Bays.neighbour(cold, 3, Bays.LEFT, PHONE));
    }

    @Test
    public void navigationFollowsTheShapeNotTheCurrentSizes() {
        Bays.State state = open(1, 2, 3);
        Bays.State pushed = Bays.beginDrag(state, Bays.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(180f);
        assertEquals(3, Bays.neighbour(pushed, 2, Bays.RIGHT, PHONE));
    }

    // ---- the saved form --------------------------------------------------------------------------------

    @Test
    public void theSavedFormComesBackTheSame() {
        Bays.State state = Bays.beginDrag(open(1, 2, 3, 4), Bays.edgeBetween(open(1, 2, 3, 4), 2, 3, PHONE), 1, PHONE)
            .to(-30f);
        Bays.State back = Bays.decode(Bays.encode(state));
        assertNotNull(back);
        Bays.Arranged a = Bays.arrange(Bays.sync(tiles(1, 2, 3, 4), back, 4, PHONE), PHONE);
        Bays.Arranged b = Bays.arrange(Bays.sync(tiles(1, 2, 3, 4), state, 4, PHONE), PHONE);
        for (long id = 1; id <= 4; id++) {
            assertEquals(at(b, id).left, at(a, id).left, EPS);
            assertEquals(at(b, id).bottom, at(a, id).bottom, EPS);
        }
    }

    @Test
    public void anOldColumnsFormBecomesOneBayPerColumn() {
        String columns = "{\"scroll\":0,\"columns\":[{\"windows\":[1,2],\"width\":1,\"preset\":true},"
            + "{\"windows\":[3],\"width\":1,\"preset\":true}]}";
        Bays.State state = Bays.decode(columns);
        assertNotNull(state);
        assertEquals(2, state.bays.size());
        Bays.Arranged a = Bays.arrange(Bays.sync(tiles(1, 2, 3), state, 1, PHONE), PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 3), W + GAP, 0, 2 * W + GAP, H);
    }

    @Test
    public void unreadableFormsAreNull() {
        assertNull(Bays.decode(null));
        assertNull(Bays.decode("nonsense"));
        assertFalse(Bays.decode("{\"bays\":[]}") == null);
    }

    @Test
    public void aTabGroupIsOneLeafWhicheverTabShows() {
        List<long[]> grouped = new ArrayList<>();
        grouped.add(new long[] {1});
        grouped.add(new long[] {2, 3});
        Bays.State state = Bays.sync(grouped, open(1, 2), 2, PHONE);
        List<long[]> switched = new ArrayList<>();
        switched.add(new long[] {1});
        switched.add(new long[] {3, 2});
        state = Bays.sync(switched, state, 3, PHONE);
        Bays.Arranged a = Bays.arrange(state, PHONE);
        assertRect(at(a, 3), 0, 404, W, H);
        assertEquals(2, a.placed.size());
    }

    // ---- keys and the window menu ----------------------------------------------------------------

    @Test
    public void removingAWindowLetsItsNeighbourTakeItsSpace() {
        Bays.Arranged a = Bays.arrange(Bays.remove(open(1, 2, 3), 2), PHONE);
        assertRect(at(a, 3), 0, 404, W, H);
    }

    @Test
    public void aMoveSidewaysSwapsTwoWindowsPlaces() {
        Bays.Arranged a = Bays.arrange(Bays.swap(open(1, 2, 3), 2, 3), PHONE);
        assertRect(at(a, 3), 0, 404, 196, H);
        assertRect(at(a, 2), 204, 404, W, H);
    }

    @Test
    public void windowSizeSetsTheWindowsShareOfItsSplitAndFullPushesItsNeighbourAside() {
        Bays.State state = open(1, 2, 3);
        Bays.Arranged third = Bays.arrange(Bays.withSize(state, 1, 1f / 3f, PHONE), PHONE);
        assertEquals(792f / 3f, at(third, 1).bottom, EPS);
        Bays.Arranged full = Bays.arrange(Bays.withSize(state, 1, 1f, PHONE), PHONE);
        // The bottom row keeps 28 dp in view.
        assertEquals(H - 28f, at(full, 2).top, EPS);
    }

    @Test
    public void aNudgePushesTheFocusedWindowsOwnEdge() {
        Bays.State state = open(1, 2, 3);
        Bays.Arranged wider = Bays.arrange(Bays.nudge(state, 2, true, 40f, PHONE), PHONE);
        assertRect(at(wider, 2), 0, 404, 236, H);
        Bays.Arranged narrower = Bays.arrange(Bays.nudge(state, 3, true, -40f, PHONE), PHONE);
        assertRect(at(narrower, 3), 244, 404, W, H);
        // A window with no edge that way is left as it is.
        assertTrue(Bays.nudge(state, 1, true, 40f, PHONE) == state);
    }

    // ---- drops (ADR 0045 §2 on bays) ---------------------------------------------------------------

    @Test
    public void aWindowDroppedOnAnotherSideSplitsThatPane() {
        Bays.State state = open(1, 2, 3, 4);
        // Window 4 dropped on the left of the top window: the top row splits, 4 on its left.
        Bays.State dropped = Bays.placeBeside(state, 1, 4, Bays.SIDE_LEFT, PHONE);
        assertEquals("its bay went with it", 1, dropped.bays.size());
        Bays.Arranged a = Bays.arrange(dropped, PHONE);
        assertRect(at(a, 4), 0, 0, 196, 396);
        assertRect(at(a, 1), 204, 0, W, 396);
        assertEquals(4, dropped.focused);
    }

    @Test
    public void aWindowDroppedBetweenBaysBecomesABayThere() {
        Bays.State state = open(1, 2, 3);
        Bays.State dropped = Bays.newBayBeside(state, 1, 3, false, PHONE);
        assertEquals(2, dropped.bays.size());
        assertEquals(3, dropped.bays.get(1).windows()[0]);
        assertEquals(2, dropped.bays.get(0).size());
    }

    // ---- the bar's miniatures ------------------------------------------------------------------------

    @Test
    public void eachBaysMiniatureIsItsRealShapeAtHome() {
        Bays.State pushed = Bays.beginDrag(open(1, 2, 3, 4), Bays.edgeBetween(open(1, 2, 3, 4), 2, 3, PHONE), 1, PHONE)
            .to(80f);
        List<Bays.Shape> shapes = Bays.shapes(pushed, PHONE);
        assertEquals(2, shapes.size());
        Bays.Shape t = shapes.get(0);
        assertEquals(W / H, t.aspect, EPS);
        assertEquals(3, t.ids.length);
        // The T at home, whatever is pushed: top across, the bottom row halved.
        assertEquals(0f, t.panes[0], EPS);
        assertEquals(1f, t.panes[2], EPS);
        assertEquals(396f / H, t.panes[3], EPS);
        assertEquals(196f / W, t.panes[4 + 2], EPS);
        assertEquals(204f / W, t.panes[8], EPS);
        assertEquals(1, shapes.get(1).ids.length);
    }

    // ---- a Float tiled again returns to its place ------------------------------------------------

    /** The state as a window floats away and the rest tile on, then comes back as a new tile at the end. */
    private static Bays.State floatedAndBack(Bays.State state, long id, long focusAfter, long... rest) {
        Bays.State away = Bays.sync(tiles(rest), state, focusAfter, PHONE);
        long[] all = Arrays.copyOf(rest, rest.length + 1);
        all[rest.length] = id;
        return Bays.sync(tiles(all), away, id, PHONE);
    }

    @Test
    public void aFirstBayThatFloatsAndTilesAgainIsFirstAgain() {
        Bays.State state = Bays.newBay(open(1), 2);
        assertEquals(2, state.bays.size());
        Bays.Slot slot = Bays.slotOf(state, 1, PHONE);
        Bays.State back = floatedAndBack(state, 1, 2, 2);
        // Without the slot it comes back after the window that stayed.
        assertEquals(2L, back.bays.get(0).windows()[0]);
        Bays.State restored = Bays.restore(back, 1, slot, PHONE);
        assertEquals(1L, restored.bays.get(0).windows()[0]);
        assertEquals(2L, restored.bays.get(1).windows()[0]);
    }

    @Test
    public void aPaneThatFloatsAndTilesAgainTakesItsSideOfItsNeighbour() {
        Bays.State state = Bays.split(open(1), 1, 2, false, PHONE);
        Bays.Slot slot = Bays.slotOf(state, 1, PHONE);
        Bays.State back = floatedAndBack(state, 1, 2, 2);
        Bays.Arranged laid = Bays.arrange(Bays.restore(back, 1, slot, PHONE), PHONE);
        assertTrue(at(laid, 1).top < at(laid, 2).top);
    }

    @Test
    public void aChangedLayoutLeavesTheReturningTileWhereItLanded() {
        Bays.State state = Bays.newBay(open(1), 2);
        Bays.Slot slot = Bays.slotOf(state, 1, PHONE);
        // A third window opened a bay while 1 was a Float: the row has another bay now.
        Bays.State away = Bays.newBay(Bays.sync(tiles(2), state, 2, PHONE), 3);
        Bays.State back = Bays.sync(tiles(2, 3, 1), away, 1, PHONE);
        assertEquals(Arrays.toString(back.windows()), Arrays.toString(Bays.restore(back, 1, slot, PHONE).windows()));
    }

    @Test
    public void aTileBesideAPaneOfTwoReturnsBesideTheWholePane() {
        // One bay: 1 beside a pane of 2 and 3 stacked; 1 floats and tiles again.
        Bays.State bay = Bays.split(Bays.split(open(1), 1, 2, true, PHONE), 2, 3, false, PHONE);
        Bays.Slot slot = Bays.slotOf(bay, 1, PHONE);
        Bays.Arranged before = Bays.arrange(bay, PHONE);
        Bays.State back = floatedAndBack(bay, 1, 2, 2, 3);
        Bays.Arranged after = Bays.arrange(Bays.restore(back, 1, slot, PHONE), PHONE);
        for (long id : new long[] {1, 2, 3}) {
            assertRect(at(after, id), at(before, id).left, at(before, id).top, at(before, id).right,
                at(before, id).bottom);
        }
    }
}
