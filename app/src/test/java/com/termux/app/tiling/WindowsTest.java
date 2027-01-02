package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import androidx.annotation.Nullable;

import com.termux.app.page.PaneKind;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Workspace is a row of windows (ADR 0048, ADR 0050): new windows split the
 * focused one along its longer side up to the window's cap, then a new window; Auto tile off; closing, wide views, push
 * resize with its anchor and home, navigation by the layout's shape, and the saved form.
 */
public class WindowsTest {

    private static final float EPS = 0.01f;
    /** A portrait phone's room at density 1: 400 x 800, gap 8. */
    private static final float W = 400f;
    private static final float H = 800f;
    private static final float GAP = 8f;
    private static final Windows.Metrics PHONE = new Windows.Metrics(W, H, GAP, 1f, 0f, 0f);

    static List<long[]> tiles(long... ids) {
        List<long[]> out = new ArrayList<>();
        for (long id : ids) out.add(new long[] {id});
        return out;
    }

    /** Opens {@code ids} one by one, each focused as it opens, as the stack does. */
    private static Windows.State open(long... ids) {
        Windows.State state = null;
        for (int i = 0; i < ids.length; i++) {
            state = Windows.sync(tiles(Arrays.copyOf(ids, i + 1)), state, ids[i], PHONE);
        }
        return state;
    }

    static Windows.Placed at(Windows.Arranged arranged, long id) {
        for (Windows.Placed p : arranged.placed) if (p.id == id) return p;
        throw new AssertionError("no window " + id);
    }

    private static void assertRect(Windows.Placed p, float l, float t, float r, float b) {
        assertEquals("left of " + p.id, l, p.left, EPS);
        assertEquals("top of " + p.id, t, p.top, EPS);
        assertEquals("right of " + p.id, r, p.right, EPS);
        assertEquals("bottom of " + p.id, b, p.bottom, EPS);
    }

    // ---- the device turned, and turned back ----------------------------------------------------------

    /** A tablet: two windows side by side; upright {@link #PHONE} shows one. */
    private static final Windows.Metrics TABLET = new Windows.Metrics(1000f, 700f, GAP, 1f, 0f, 0f);

    /** Windows 1 to {@code count}, a pane each, in {@code room} with {@code focused} in focus ({@link Windows#NONE}: a Float). */
    private static Windows.State row(@Nullable Windows.State before, int count, long focused, Windows.Metrics room) {
        long[] ids = new long[count];
        for (int i = 0; i < count; i++) ids[i] = i + 1;
        return Windows.sync(tiles(ids), before, focused, room, false);
    }

    @Test public void aTabletTurnedAndTurnedBackShowsTheSameWindows() {
        Windows.State state = row(row(null, 5, 2, TABLET), 5, 3, TABLET);
        assertEquals("windows 2 and 3, the right one in focus", 1, state.first);

        Windows.State upright = row(state, 5, 3, PHONE);
        assertEquals("upright the one in focus", 2, upright.first);
        assertEquals("laid out once more", 2, row(upright, 5, 3, PHONE).first);
        assertEquals(1, row(row(upright, 5, 3, PHONE), 5, 3, TABLET).first);
    }

    @Test public void anotherWindowGoneToWhileTurnedIsInView() {
        Windows.State upright = row(row(row(null, 6, 2, TABLET), 6, 3, TABLET), 6, 3, PHONE);

        Windows.State beside = row(row(upright, 6, 2, PHONE), 6, 2, TABLET);
        assertEquals("the other one of the two: both stand as they were", 1, beside.first);
        Windows.State right = row(row(upright, 6, 5, PHONE), 6, 5, TABLET);
        assertEquals("further on, the row goes as far as it must", 3, right.first);
        Windows.State left = row(row(upright, 6, 1, PHONE), 6, 1, TABLET);
        assertEquals(0, left.first);
        Windows.State andBack = row(row(row(upright, 6, 5, PHONE), 6, 3, PHONE), 6, 3, TABLET);
        assertEquals("gone elsewhere and back", 1, andBack.first);
    }

    @Test public void aWindowOpenedOrClosedWhileTurnedLeavesTheOthersWhereTheyWere() {
        Windows.State upright = row(row(row(null, 5, 2, TABLET), 5, 3, TABLET), 5, 3, PHONE);

        Windows.State closed = Windows.sync(tiles(2, 3, 4, 5), upright, 3, PHONE, false);
        assertEquals("window 1 went: 2 and 3 are the first two", 0, Windows.sync(tiles(2, 3, 4, 5), closed, 3, TABLET, false).first);
        Windows.State lead = Windows.sync(tiles(1, 3, 4, 5), upright, 3, PHONE, false);
        Windows.State without = Windows.sync(tiles(1, 3, 4, 5), lead, 3, TABLET, false);
        assertEquals("the one beside it went: the row stays at the next one", 1, without.first);
        Windows.State opened = Windows.sync(tiles(1, 2, 3, 4, 5, 6), upright, 6, PHONE, false);
        Windows.State back = Windows.sync(tiles(1, 2, 3, 4, 5, 6), opened, 6, TABLET, false);
        assertTrue("a new one is in view", back.shows(6, TABLET));
        assertTrue("beside the one it opened from", back.shows(3, TABLET));
    }

    @Test public void aPhoneTurnedOnItsSideAndBackUnderAFloatShowsTheSameWindow() {
        Windows.State upright = row(row(null, 4, 4, PHONE), 4, Windows.NONE, PHONE);
        assertEquals(3, upright.first);

        Windows.State side = row(upright, 4, Windows.NONE, TABLET);
        assertEquals("the last two", 2, side.first);
        assertEquals(3, row(side, 4, Windows.NONE, PHONE).first);
        Windows.State beside = row(row(side, 4, 3, TABLET), 4, Windows.NONE, TABLET);
        assertEquals("gone to the other one in between, then to the Float again", 2, row(beside, 4, Windows.NONE, PHONE).first);
    }

    // ---- a split a script asks for (ADR 0083) ------------------------------------------------------

    @Test public void aNewPaneTakesTheSideAndShareAskedFor() {
        Windows.State right = Windows.splitToward(open(1), 1, 2, Windows.SIDE_RIGHT, 0f, PHONE);
        assertRect(at(Windows.arrange(right, PHONE), 1), 0, 0, 196, 800);
        assertRect(at(Windows.arrange(right, PHONE), 2), 204, 0, 400, 800);

        Windows.State above = Windows.splitToward(open(1), 1, 2, Windows.SIDE_TOP, 0.25f, PHONE);
        assertRect(at(Windows.arrange(above, PHONE), 2), 0, 0, 400, 198);
        assertRect(at(Windows.arrange(above, PHONE), 1), 0, 206, 400, 800);
        assertEquals("it has the focus, for the caller to keep or move", 2, above.focused);
    }

    @Test public void neitherPartOfASplitGetsSmallerThanTheLeastPane() {
        Windows.Metrics room = PHONE.withMinimum(60f, 120f);
        Windows.State tiny = Windows.splitToward(open(1), 1, 2, Windows.SIDE_BOTTOM, 0.01f, room);
        assertEquals(120f, Windows.extentOf(tiny, 2, false, room), 1f);
        assertEquals(120f, Windows.extentOf(Windows.sized(tiny, 2, 0.99f, room), 1, false, room), 1f);
        assertEquals("no such pane", 0f, Windows.extentOf(tiny, 9, true, room), 0f);
        assertNull("no room for two halves", Windows.splitToward(open(1), 1, 2, Windows.SIDE_BOTTOM, 0.5f, PHONE.withMinimum(60f, 500f)));
    }

    @Test public void aPaneHasANeighbourOnlyWhereOneSharesItsEdge() {
        assertFalse(Windows.hasNeighbour(open(1), 1, PHONE));
        Windows.State beside = Windows.splitToward(open(1), 1, 2, Windows.SIDE_LEFT, 0f, PHONE);
        assertTrue(Windows.hasNeighbour(beside, 1, PHONE));
        assertTrue(Windows.hasNeighbour(beside, 1, true, PHONE));
        assertFalse(Windows.hasNeighbour(beside, 1, false, PHONE));
    }

    // ---- One Linux app at a time -------------------------------------------------------------------

    /** Opens {@code spec} in Workspace 1 and answers how its panes stand, a window as "id+id". */
    private static String opened(TilingStack stack, java.util.Map<TilingWorkspace, Windows.State> book,
                                 boolean alone, PaneSpec spec) {
        return opened(stack, book, PHONE.withLinuxAlone(alone), spec);
    }

    private static String opened(TilingStack stack, java.util.Map<TilingWorkspace, Windows.State> book,
                                 Windows.Metrics room, PaneSpec spec) {
        stack.openIn(Place.workspace(1), spec, false);
        TilingWorkspace workspace = stack.workspace(1);
        Windows.State state = PaneDrop.windowsOf(workspace, book, room);
        book.put(workspace, state);
        List<String> windows = new ArrayList<>();
        for (Windows.Window window : state.windows) {
            StringBuilder panes = new StringBuilder();
            for (long id : window.panes()) panes.append(stack.pane(id).kind() == PaneKind.LINUX_APP ? 'L' : 's');
            windows.add(panes.toString());
        }
        return String.join(" ", windows);
    }

    @Test
    public void aLinuxAppOpensAloneAndNothingOpensBesideItUntilItIsSplitByHand() {
        PaneSpec shell = PaneSpec.shell("/home");
        PaneSpec app = PaneSpec.linuxApp("org.x.app", "App");
        TilingStack stack = TilingStack.empty(1);
        java.util.Map<TilingWorkspace, Windows.State> book = new java.util.HashMap<>();
        opened(stack, book, true, shell);
        assertEquals("shells still tile", "ss", opened(stack, book, true, shell));
        assertEquals("ss L", opened(stack, book, true, app));
        assertEquals("the next app too", "ss L L", opened(stack, book, true, app));
        assertEquals("a shell does not squeeze it", "ss L L s", opened(stack, book, true, shell));

        TilingWorkspace workspace = stack.workspace(1);
        Windows.State now = book.get(workspace);
        long shellId = now.windows.get(3).panes()[0];
        long appId = now.windows.get(2).panes()[0];
        Windows.State split = Windows.split(Windows.remove(now, shellId), appId, shellId, false, PHONE);
        assertNotNull(split);
        book.put(workspace, split);
        Windows.State kept = PaneDrop.windowsOf(workspace, book, PHONE.withLinuxAlone(true));
        assertEquals("a split by hand holds", 2, kept.windows.get(2).panes().length);
    }

    @Test
    public void aLinuxAppBehindAnotherTabIsNotSqueezedEither() {
        TilingStack stack = TilingStack.empty(1);
        java.util.Map<TilingWorkspace, Windows.State> book = new java.util.HashMap<>();
        opened(stack, book, true, PaneSpec.shell("/home"));
        opened(stack, book, true, PaneSpec.linuxApp("org.x.app", "App"));
        TilingWorkspace workspace = stack.workspace(1);
        long shell = book.get(workspace).windows.get(0).panes()[0];
        long app = book.get(workspace).windows.get(1).panes()[0];
        assertTrue(stack.joinTab(shell, app));
        stack.focusPane(shell);
        book.put(workspace, PaneDrop.windowsOf(workspace, book, PHONE.withLinuxAlone(true)));
        assertEquals("s s", opened(stack, book, true, PaneSpec.shell("/home")));
    }

    /** A Linux app too wide for half a phone (Firefox) opens below or in a window of its own, never in the half. */
    @Test
    public void anAppTooWideForHalfAWindowIsNotPutBesideAnother() {
        TilingStack stack = TilingStack.empty(1);
        java.util.Map<TilingWorkspace, Windows.State> book = new java.util.HashMap<>();
        Windows.Metrics wide = PHONE.withLeast(id -> stack.pane(id).kind() == PaneKind.LINUX_APP ? PHONE.width * 0.8f : 0f);
        Windows.Metrics narrow = PHONE.withLeast(id -> stack.pane(id).kind() == PaneKind.LINUX_APP ? PHONE.width * 0.3f : 0f);
        opened(stack, book, PHONE, PaneSpec.shell("/home"));
        assertEquals("below, at the full width", "sL", opened(stack, book, wide, PaneSpec.linuxApp("a", "A")));
        assertEquals("a shell would halve it", "sL s", opened(stack, book, wide, PaneSpec.shell("/home")));
        assertEquals("sL sL", opened(stack, book, wide, PaneSpec.linuxApp("b", "B")));
        assertEquals("one that fits the half goes there", "sL sLL", opened(stack, book, narrow, PaneSpec.linuxApp("c", "C")));
    }

    @Test
    public void withItOffLinuxAppsTileAsBefore() {
        TilingStack stack = TilingStack.empty(1);
        java.util.Map<TilingWorkspace, Windows.State> book = new java.util.HashMap<>();
        opened(stack, book, false, PaneSpec.shell("/home"));
        assertEquals("sL", opened(stack, book, false, PaneSpec.linuxApp("org.x.app", "App")));
        // Turned on later, what stands stays as it was.
        assertEquals("sL L", opened(stack, book, true, PaneSpec.linuxApp("org.x.app", "App")));
    }

    // ---- new windows split where you are (ADR 0050) ----------------------------------------------

    @Test
    public void theFirstPaneFillsTheWindow() {
        Windows.Arranged a = Windows.arrange(open(1), PHONE);
        assertRect(at(a, 1), 0, 0, W, H);
        assertEquals(1, a.windows.size());
    }

    @Test
    public void theThirdSplitsTheBottomRowSideBySideIntoAT() {
        Windows.Arranged a = Windows.arrange(open(1, 2, 3), PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 2), 0, 404, 196, H);
        assertRect(at(a, 3), 204, 404, W, H);
    }

    @Test
    public void theFourthOpensANewWindowToTheRightAndSplittingStartsAgain() {
        Windows.State state = open(1, 2, 3, 4, 5);
        assertEquals(2, state.windows.size());
        Windows.Arranged a = Windows.arrange(state, PHONE);
        // The view rests on the new window.
        assertEquals(W + GAP, a.scroll, EPS);
        assertRect(at(a, 4), W + GAP, 0, 2 * W + GAP, 396);
        assertRect(at(a, 5), W + GAP, 404, 2 * W + GAP, H);
    }

    @Test
    public void aNewPaneSplitsTheFocusedOneWhereverItIs() {
        // Pane 1 (the top) keeps focus while two more open: the second goes under it, the third
        // splits the top row, the wider of its sides.
        Windows.State state = Windows.sync(tiles(1), null, 1, PHONE);
        state = Windows.sync(tiles(1, 2), state, 1, PHONE);
        state = Windows.sync(tiles(1, 2, 3), state, 1, PHONE);
        Windows.Arranged a = Windows.arrange(state, PHONE);
        assertRect(at(a, 1), 0, 0, 196, 396);
        assertRect(at(a, 3), 204, 0, W, 396);
        assertRect(at(a, 2), 0, 404, W, H);
        assertEquals(1, state.windows.size());
    }

    @Test
    public void aWindowWiderThanTallSplitsSideBySideFirstAndHoldsFour() {
        Windows.Metrics wide = new Windows.Metrics(800f, 400f, GAP, 1f, 0f, 0f);
        Windows.State state = null;
        for (long id = 1; id <= 5; id++) {
            long[] ids = new long[(int) id];
            for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
            state = Windows.sync(tiles(ids), state, id, wide);
        }
        Windows.Arranged a = Windows.arrange(state, wide);
        // Left and right first, then the right one (taller than wide) splits top and bottom, then
        // the bottom right (wider than tall) side by side; the fifth is a new window.
        assertRect(at(a, 1), 0, 0, 396, 400);
        assertRect(at(a, 2), 404, 0, 800, 196);
        assertRect(at(a, 3), 404, 204, 598, 400);
        assertRect(at(a, 4), 606, 204, 800, 400);
        assertEquals(2, state.windows.size());
        assertEquals(5, state.windows.get(1).panes()[0]);
    }

    @Test
    public void everySplitIsTheOnePlacementNamedAndTheCapOpensTheNextWindow() {
        // Parity with WindowPlacement: each new window lands as the policy said for the focused
        // pane's box at home, beside or below it, until the cap opens a new window.
        Windows.Metrics[] rooms = {PHONE, new Windows.Metrics(800f, 400f, GAP, 1f, 0f, 0f)};
        for (Windows.Metrics room : rooms) {
            boolean wide = room.width / Windows.windowsShown(room.width, room.density, room.gap) > room.height;
            Windows.State state = Windows.sync(tiles(1), null, 1, room);
            for (long id = 2; id <= 9; id++) {
                Windows.Arranged before = Windows.arrange(state, room);
                Windows.Placed focused = at(before, id - 1);
                int window = state.windowOf(id - 1);
                WindowPlacement.Kind kind = WindowPlacement.place(true, state.windows.get(window).size(), wide,
                    focused.right - focused.left, focused.bottom - focused.top, GAP, 0f, 0f);
                long[] ids = new long[(int) id];
                for (int i = 0; i < ids.length; i++) ids[i] = i + 1;
                state = Windows.sync(tiles(ids), state, id, room);
                Windows.Arranged after = Windows.arrange(state, room);
                Windows.Placed old = at(after, id - 1);
                Windows.Placed added = at(after, id);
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
                        assertEquals(window + 1, state.windowOf(id));
                        assertEquals(1, state.windows.get(window + 1).size());
                        assertEquals(WindowPlacement.cap(wide), state.windows.get(window).size());
                }
            }
        }
    }

    @Test
    public void panesRestoredBeforeTheFirstMeasureFillAWindowByTheCapNotAWindowEach() {
        Windows.Metrics unmeasured = new Windows.Metrics(0f, 0f, GAP, 1f, 0f, 0f);
        Windows.State state = Windows.sync(tiles(1, 2, 3, 4), null, 1, unmeasured);
        assertEquals(2, state.windows.size());
        assertEquals(3, state.windows.get(0).size());
        assertEquals(4, state.windows.get(1).panes()[0]);
    }

    @Test
    public void aWindowHoldingMoreThanItsCapTakesNoMorePanes() {
        Windows.State state = open(1, 2, 3);
        state = Windows.split(state, 3, 4, true, PHONE);
        assertEquals(4, state.windows.get(0).size());
        state = Windows.sync(tiles(1, 2, 3, 4, 5), state, 4, PHONE);
        assertEquals(2, state.windows.size());
        assertEquals(5, state.windows.get(1).panes()[0]);
    }

    @Test
    public void aLandscapeWindowOfFourTurnedPortraitOpensANewWindowForTheNextPane() {
        Windows.Metrics wide = new Windows.Metrics(800f, 400f, GAP, 1f, 0f, 0f);
        Windows.State state = null;
        for (int n = 1; n <= 4; n++) {
            long[] ids = new long[n];
            for (int i = 0; i < n; i++) ids[i] = i + 1;
            state = Windows.sync(tiles(ids), state, n, wide);
        }
        assertEquals(1, state.windows.size());
        state = Windows.sync(tiles(1, 2, 3, 4, 5), state, 4, PHONE);
        assertEquals(2, state.windows.size());
        assertEquals(5, state.windows.get(1).panes()[0]);
    }

    @Test
    public void withAutoTileOffEveryNewPaneIsAWindowToTheRight() {
        Windows.State state = Windows.sync(tiles(1), null, 1, PHONE, false);
        state = Windows.sync(tiles(1, 2), state, 2, PHONE, false);
        state = Windows.sync(tiles(1, 2, 3), Windows.focus(state, 1), 3, PHONE, false);
        assertEquals(3, state.windows.size());
        // Right of the window in front (pane 1's), so before pane 2's.
        assertEquals(3, state.windows.get(1).panes()[0]);
        assertEquals(2, state.windows.get(2).panes()[0]);
    }

    @Test
    public void aSplitThatWouldFallUnderTheLeastPaneOpensANewWindow() {
        Windows.Metrics tight = PHONE.withMinimum(200f, 0f);
        Windows.State state = Windows.sync(tiles(1), null, 1, tight);
        state = Windows.sync(tiles(1, 2), state, 2, tight);
        // Pane 2 is 400 x 396, wider than tall: side by side would leave 196 wide, under 200.
        state = Windows.sync(tiles(1, 2, 3), state, 3, tight);
        assertEquals(2, state.windows.size());
    }

    // ---- closing -----------------------------------------------------------------------------------

    @Test
    public void closingABottomPaneOfATWidensTheOther() {
        Windows.State state = Windows.sync(tiles(1, 3), open(1, 2, 3), 3, PHONE);
        Windows.Arranged a = Windows.arrange(state, PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 3), 0, 404, W, H);
    }

    @Test
    public void closingTheTopLetsTheBottomRowGrowUpwardAndTheNextPaneSplitsTheFocusedOne() {
        Windows.State state = Windows.sync(tiles(2, 3), open(1, 2, 3), 2, PHONE);
        Windows.Arranged a = Windows.arrange(state, PHONE);
        // A window of two can be two columns.
        assertRect(at(a, 2), 0, 0, 196, H);
        assertRect(at(a, 3), 204, 0, W, H);
        // The next pane splits the focused one, the left column, top and bottom.
        state = Windows.sync(tiles(2, 3, 4), state, 4, PHONE);
        a = Windows.arrange(state, PHONE);
        assertRect(at(a, 2), 0, 0, 196, 396);
        assertRect(at(a, 4), 0, 404, 196, H);
        assertRect(at(a, 3), 204, 0, W, H);
        assertEquals(1, state.windows.size());
    }

    @Test
    public void anEmptyWindowGoesAway() {
        Windows.State state = Windows.sync(tiles(1, 2, 3), open(1, 2, 3, 4), 3, PHONE);
        assertEquals(1, state.windows.size());
    }

    // ---- where focus lands when a window's last pane goes ---------------------------------------------

    private static Windows.State threeWindows() {
        return Windows.newWindow(Windows.newWindow(open(1), 2), 3);
    }

    @Test
    public void theLastPaneOfAWindowLandsOnTheWindowVisitedLast() {
        Windows.State state = Windows.focus(threeWindows(), 1);
        // 1 is focused, 3 was in focus before it, then 2: not the neighbour 2 but 3.
        assertEquals(3, Windows.landingAfterClose(state, 1));
        state = Windows.focus(Windows.focus(state, 2), 1);
        assertEquals(2, Windows.landingAfterClose(state, 1));
    }

    @Test
    public void withNoTrailItLandsOnTheWindowLeftElseRight() {
        Windows.State saved = Windows.decode(Windows.encode(threeWindows()));
        assertEquals(2, Windows.landingAfterClose(saved, 3));
        assertEquals(1, Windows.landingAfterClose(saved, 2));
        assertEquals("first bay: right", 2, Windows.landingAfterClose(saved, 1));
    }

    @Test
    public void theLandingWindowGivesThePaneFocusedLastInIt() {
        Windows.State state = open(1, 2, 3);
        state = Windows.newWindow(state, 4);
        state = Windows.focus(Windows.focus(state, 2), 3);
        state = Windows.focus(state, 4);
        assertEquals(3, Windows.landingAfterClose(state, 4));
    }

    @Test
    public void aPaneSharingItsWindowLandsInItTheNextOneElseTheOneBefore() {
        Windows.State state = Windows.focus(Windows.newWindow(open(1, 2, 3), 4), 2);
        assertEquals(3, Windows.landingAfterClose(state, 2));
        assertEquals("not the window beside it", 2, Windows.landingAfterClose(state, 3));
    }

    @Test
    public void aPaneOutsideTheWindowsAndTheOnlyPaneHaveNoLanding() {
        assertEquals(Windows.NONE, Windows.landingAfterClose(threeWindows(), 99));
        assertEquals(Windows.NONE, Windows.landingAfterClose(open(1), 1));
    }

    /** Folded, a Float in focus: the pane used last stands in front, not the first of the window it left. */
    @Test
    public void thePaneInFrontUnderAFloatIsTheOneUsedLast() {
        Windows.State state = Windows.sync(tiles(1, 2, 3), open(1, 2, 3), 2, PHONE);
        assertEquals("one window of three", 1, state.windows.size());
        state = Windows.sync(tiles(1, 2, 3), state, 3, PHONE);
        assertEquals("in focus itself", 3, state.front(PHONE));
        state = Windows.sync(tiles(1, 2), state, Windows.NONE, PHONE);
        assertEquals("3 floats", 2, state.front(PHONE));
        assertEquals("as after a restart, with no visits known", 2,
            new Windows.State(state.windows, Windows.NONE, state.first).front(PHONE));
    }

    /** [1] [2] [3], used 3, 2, 1 and then 2 with a Float over them: the one used last while its window shows. */
    @Test
    public void underAFloatTheOneUsedLastIsInFrontWhileItsWindowShows() {
        Windows.Metrics wide = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        assertEquals("two windows show", 2, wide.shown());
        Windows.State state = Windows.focus(Windows.focus(threeWindows(), 1), 2);
        state = state.derive(state.windows, Windows.NONE, 0);
        assertEquals("both in view: the one used last", 2, state.front(wide));
        assertEquals("one in view: that one", 1, state.front(PHONE));
    }

    /** Two windows side by side, [1] [2 3], 3 floated from the second and closed: 2 was used last, not 1. */
    @Test
    public void aFloatGoneLandsInTheWindowUsedLastWhereTwoShow() {
        Windows.Metrics wide = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        Windows.State state = Windows.focus(Windows.split(Windows.newWindow(open(1), 2), 2, 3, false, wide), 3);
        state = Windows.sync(tiles(1, 2, 3), state, 3, wide);
        state = Windows.sync(tiles(1, 2), state, Windows.NONE, wide);
        assertEquals("both windows show", 2, wide.shown());
        assertEquals(2, state.windows.size());
        assertEquals("1 stands in the left one", 0, state.windowOf(1));
        assertEquals(2, state.front(wide));
    }

    @Test
    public void theTrailSurvivesAWindowGoingFromABayThatStays() {
        Windows.State state = Windows.focus(Windows.split(threeWindows(), 3, 4, false, PHONE), 1);
        state = Windows.remove(state, 3);
        assertEquals("bay with 4 still stands in the trail", 4, Windows.landingAfterClose(state, 1));
    }

    @Test
    public void aWindowKeepsItsPlaceInTheTrailWhenItsMarkerPaneGoesThroughSync() {
        // Windows: [1 2] [3] [4]; visit the first window (2 last), then 4, then 3.
        Windows.State state = open(1, 2);
        state = Windows.newWindow(state, 3);
        state = Windows.newWindow(state, 4);
        state = Windows.focus(Windows.focus(state, 2), 3);
        assertEquals(2, Windows.landingAfterClose(state, 3));
        // Pane 2, the first window's marker, exits in the background; pane 1 stays in that window.
        Windows.State synced = Windows.sync(tiles(1, 3, 4), state, 3, PHONE);
        assertEquals("the bay visited last still is the bay left", 1, Windows.landingAfterClose(synced, 3));
    }

    @Test
    public void tabMergeKeepsTheSurvivingWindowsVisit() {
        // Windows: [1 2] [3 4] [5]; visit 3, then 5.
        Windows.State state = open(1, 2);
        state = Windows.newWindow(state, 3);
        state = Windows.split(state, 3, 4, false, PHONE);
        state = Windows.newWindow(state, 5);
        state = Windows.focus(Windows.focus(state, 3), 5);
        assertEquals(3, Windows.landingAfterClose(state, 5));
        // Pane 3 joins 1's tab group: its leaf is in the first window; pane 4 stays in the second.
        java.util.List<long[]> tiles = new java.util.ArrayList<>();
        tiles.add(new long[] {1, 3});
        tiles.add(new long[] {2});
        tiles.add(new long[] {4});
        tiles.add(new long[] {5});
        Windows.State synced = Windows.sync(tiles, state, 5, PHONE);
        assertEquals("the second bay, not the one the tab went to", 4, Windows.landingAfterClose(synced, 5));
    }

    @Test
    public void theTrailMovesWithASwapAcrossWindows() {
        Windows.State state = threeWindows();
        state = Windows.focus(Windows.focus(state, 3), 1);
        // The focused pane 1 trades places with 2: it stands in the middle window now.
        state = Windows.swap(state, 1, 2);
        assertEquals("the bay it left, visited just before", 2, Windows.landingAfterClose(state, 1));
        assertEquals(1, state.windowOf(1));
        assertEquals(0, state.windowOf(2));
    }

    /** The pane in focus trades places and keeps the focus: it is still the one used last when a Float comes over it. */
    @Test
    public void aPaneThatTradedPlacesIsStillTheOneUsedLast() {
        Windows.State one = Windows.sync(tiles(1, 2), open(1, 2), 1, PHONE);
        assertEquals("one window of two", 1, one.windows.size());
        one = Windows.sync(tiles(1, 2), Windows.swap(one, 1, 2), 1, PHONE);
        assertEquals("in its window", 1, Windows.sync(tiles(1, 2), one, Windows.NONE, PHONE).front(PHONE));

        Windows.Metrics wide = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        Windows.State two = Windows.focus(Windows.newWindow(open(1), 2), 1);
        two = Windows.sync(tiles(1, 2), Windows.swap(two, 1, 2), 1, wide);
        assertEquals("across windows", 1, two.windowOf(1));
        assertEquals(1, Windows.sync(tiles(1, 2), two, Windows.NONE, wide).front(wide));
    }

    /** [4 3] [1]: 1 in focus becomes a tab of 4's tile, where 3 was used after 4. That tile is the one used last. */
    @Test
    public void aPaneThatBecameATabIsStillTheOneUsedLast() {
        Windows.State state = Windows.focus(Windows.newWindow(open(4, 3), 1), 3);
        state = Windows.focus(state, 1);
        assertEquals(2, state.windows.size());
        List<long[]> joined = new ArrayList<>();
        joined.add(new long[] {1, 4});
        joined.add(new long[] {3});
        state = Windows.sync(joined, state, 1, PHONE);
        assertEquals(1, state.windows.size());
        assertEquals(1, Windows.sync(joined, state, Windows.NONE, PHONE).front(PHONE));
    }

    // ---- manual splits -------------------------------------------------------------------------------

    @Test
    public void aManualSplitGoesPastThreeDownToTheMinimumPaneSize() {
        Windows.State state = open(1, 2, 3);
        Windows.State split = Windows.split(state, 3, 4, false, PHONE.withMinimum(60f, 60f));
        assertNotNull(split);
        Windows.Arranged a = Windows.arrange(split, PHONE);
        assertRect(at(a, 3), 204, 404, W, 598);
        assertRect(at(a, 4), 204, 606, W, H);
        assertEquals(1, split.windows.size());
        // Too small to split again side by side at 120 wide.
        assertNull(Windows.split(split, 4, 5, true, PHONE.withMinimum(120f, 60f)));
    }

    @Test
    public void theNewWindowKeyOpensAFullScreenWindowRightOfTheFocusedOne() {
        Windows.State state = Windows.newWindow(open(1, 2), 3);
        state = Windows.newWindow(Windows.focus(state, 1), 4);
        assertEquals(3, state.windows.size());
        assertEquals(4, state.windows.get(1).panes()[0]);
        assertEquals(3, state.windows.get(2).panes()[0]);
        assertEquals(4, state.focused);
    }

    // ---- wide views --------------------------------------------------------------------------------

    @Test
    public void aWideViewShowsAsManyWholeWindowsAsFitEachAtLeast480dp() {
        assertEquals(1, Windows.windowsShown(800f, 1f, GAP));
        assertEquals(2, Windows.windowsShown(1000f, 1f, GAP));
        assertEquals(3, Windows.windowsShown(1500f, 1f, GAP));
        Windows.Metrics tablet = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        Windows.Arranged a = Windows.arrange(open(1, 2, 3, 4), tablet);
        assertEquals(496f, a.windows.get(0).right - a.windows.get(0).left, EPS);
        assertEquals(504f, a.windows.get(1).left, EPS);
    }

    /** Panes 2 and 3 side by side in one window: the gap between them is its outermost. */
    private static Windows.State halves() {
        return Windows.split(open(2), 2, 3, true, PHONE);
    }

    // ---- push resize -------------------------------------------------------------------------------

    @Test
    public void pushingOutwardGrowsTheAnchoredPaneAndItsWindowMatesSlideAtTheirOwnSize() {
        Windows.State state = halves();
        // The edge between the bottom panes, dragged right: bottom left is behind the finger.
        Windows.Edge edge = Windows.edgeBetween(state, 2, 3, PHONE);
        assertNotNull(edge);
        Windows.Drag drag = Windows.beginDrag(state, edge, 1, PHONE);
        Windows.State pushed = drag.to(60f);
        Windows.Arranged a = Windows.arrange(pushed, PHONE);
        assertRect(at(a, 2), 0, 0, 256, H);
        // Bottom right keeps its size, slides right and is clipped at the window's edge.
        assertRect(at(a, 3), 264, 0, 460, H);
        assertEquals(W, a.windows.get(0).right, EPS);
        // Back to home undoes it.
        Windows.Arranged home = Windows.arrange(drag.to(0f), PHONE);
        assertRect(at(home, 3), 204, 0, W, H);
    }

    @Test
    public void pastHomeTheAnchoredPaneShrinksAndItsNeighbourGrowsAndHomeMovesThere() {
        Windows.State state = halves();
        Windows.Drag drag = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE);
        Windows.State shrunk = drag.to(-50f);
        Windows.Arranged a = Windows.arrange(shrunk, PHONE);
        assertRect(at(a, 2), 0, 0, 146, H);
        assertRect(at(a, 3), 154, 0, W, H);
        // A double tap undoes pushes only: the new home stays.
        Windows.Arranged after = Windows.arrange(Windows.unpush(shrunk, Windows.edgeBetween(shrunk, 2, 3, PHONE)), PHONE);
        assertRect(at(after, 2), 0, 0, 146, H);
    }

    @Test
    public void fitPanesScalesEveryWindowsPushedPanesBackInsideKeepingTheirProportions() {
        Windows.State state = pushedAndLifted(halves(), 2, 3, 1, 60f);
        state = Windows.split(Windows.newWindow(state, 4), 4, 5, false, PHONE);
        state = pushedAndLifted(state, 4, 5, 1, 100f);
        Windows.Arranged pushed = Windows.arrange(state, PHONE);
        assertTrue("pushed past its window", at(pushed, 3).right > W);
        assertTrue("pushed past its window", at(pushed, 5).bottom > H);
        assertSame("the switch off: the pushes stand", state, Windows.fit(state, PHONE));

        Windows.Arranged fit = Windows.arrange(Windows.fit(state, PHONE.withFits(true)), PHONE);
        // Left was 256 and right 196 (452 for 392 of room): both scaled by 392/452.
        assertRect(at(fit, 2), 0, 0, 222.02f, H);
        assertRect(at(fit, 3), 230.02f, 0, W, H);
        assertEquals(H, at(fit, 5).bottom, EPS);
        assertTrue("the grown pane stays the bigger one", height(at(fit, 4)) > height(at(fit, 5)));
        Windows.State home = open(1, 2, 3);
        assertSame(home, Windows.fit(home, PHONE.withFits(true)));
    }

    @Test
    public void aPushLeftInsideAGridIsFittedWhereItsEdgeTrades() {
        // Side by side over one long pane: fitted with Fit panes on, left pushed with it off.
        Windows.Node across = new Windows.Split(false, 0.5f, 60f, 0f, false, new Windows.Leaf(1), new Windows.Leaf(2));
        Windows.State saved = new Windows.State(java.util.Collections.singletonList(new Windows.Window(
            new Windows.Split(true, 0.5f, 0f, 0f, false, across, new Windows.Leaf(3)), new long[] {1})), 1, 0);
        assertSame(saved, Windows.fit(saved, PHONE));
        Windows.Arranged fit = Windows.arrange(Windows.fit(saved, PHONE.withFits(true)), PHONE);
        assertRect(at(fit, 1), 0, 0, 222.02f, 396);
        assertRect(at(fit, 2), 230.02f, 0, W, 396);
        // One over the other beside a long pane: fitted whatever the switch.
        Windows.Node stacked = new Windows.Split(true, 0.5f, 60f, 0f, false, new Windows.Leaf(1), new Windows.Leaf(2));
        saved = new Windows.State(java.util.Collections.singletonList(new Windows.Window(
            new Windows.Split(false, 0.5f, 0f, 0f, false, stacked, new Windows.Leaf(3)), new long[] {1})), 1, 0);
        assertEquals(H, at(Windows.arrange(Windows.fit(saved, PHONE), PHONE), 2).bottom, EPS);
    }

    @Test
    public void theFirstMovementPicksThePaneAndTheDragNeverSwitches() {
        Windows.State state = halves();
        // Moving left first: bottom right is behind the finger and grows leftward.
        Windows.Drag drag = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), -1, PHONE);
        Windows.Arranged a = Windows.arrange(drag.to(-60f), PHONE);
        assertRect(at(a, 3), 144, 0, W, H);
        assertRect(at(a, 2), -60, 0, 136, H);
        // Coming back right past home makes bottom right smaller: still the same pane.
        Windows.Arranged past = Windows.arrange(drag.to(40f), PHONE);
        assertRect(at(past, 3), 244, 0, W, H);
        assertRect(at(past, 2), 0, 0, 236, H);
    }

    @Test
    public void withFitPanesOffTwoPanesUnderALongOnePushOffTheWindowsSideAndTheOneInFocusComesBack() {
        // 1 over 2 beside 3.
        Windows.State state = open(1, 2, 3);
        float width = at(Windows.arrange(state, PHONE), 3).right - at(Windows.arrange(state, PHONE), 3).left;
        Windows.State pushed = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(60f);
        Windows.Arranged a = Windows.arrange(pushed, PHONE);
        assertEquals("3 keeps its width", width, at(a, 3).right - at(a, 3).left, EPS);
        assertEquals("and runs past the window", W + 60f, at(a, 3).right, EPS);
        assertEquals("cut at the window's side", W, at(a, 3).clip.right, EPS);
        assertEquals("focus brings it whole", W, at(Windows.arrange(Windows.focus(pushed, 3), PHONE), 3).right, EPS);
        Windows.Metrics fits = PHONE.withFits(true);
        assertEquals("Fit panes on trades", W, at(Windows.arrange(
            Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, fits), 1, fits).to(60f), fits), 3).right, EPS);
    }

    /** A push that only one way up has room for came back as a resize for good once the phone had been turned. */
    @Test
    public void aPushOffTheWindowsSideStandsAgainAsThePhoneIsTurnedBack() {
        // 1 over 2 beside 3; on its side 1 stands left of 2 over 3.
        Windows.State pushed = pushedAndLifted(open(1, 2, 3), 2, 3, 1, 60f);
        Windows.Metrics turned = new Windows.Metrics(H, W, 8, 1, 24, 24);
        Windows.State kept = Windows.fit(pushed, turned);
        Windows.Arranged side = Windows.arrange(kept, turned);
        assertEquals("nothing is pushed out of its part there", W, at(side, 3).bottom, EPS);
        assertTrue("and the bigger pane is the bigger one", height(at(side, 2)) > height(at(side, 3)) + 10f);
        Windows.Arranged back = Windows.arrange(Windows.fit(kept, PHONE), PHONE);
        assertEquals("turned back, it runs past the window again", W + 60f, at(back, 3).right, EPS);

        // A resize while turned goes on from what shows, and takes the push's place.
        Windows.Edge edge = Windows.edgeBetween(kept, 2, 3, turned);
        Windows.State resized = Windows.beginDrag(kept, edge, 1, turned).to(10f);
        assertEquals(height(at(side, 2)) + 10f, height(at(Windows.arrange(resized, turned), 2)), EPS);
        assertEquals(W, at(Windows.arrange(resized, PHONE), 3).right, EPS);
    }

    // ---- a later drag continues a push ---------------------------------------------------------

    private static Windows.State pushedAndLifted(Windows.State state, long a, long b, int firstMove, float travel) {
        return Windows.beginDrag(state, Windows.edgeBetween(state, a, b, PHONE), firstMove, PHONE).to(travel);
    }

    private static void assertContinues(Windows.State lifted, long a, long b, boolean horizontalEdge) {
        Windows.Arranged base = Windows.arrange(lifted, PHONE);
        Windows.Edge edge = Windows.edgeBetween(lifted, a, b, PHONE);
        // Whichever way the finger first moves, the pushed pane is the one that changes.
        for (int firstMove : new int[] {-1, 1}) {
            Windows.Drag drag = Windows.beginDrag(lifted, edge, firstMove, PHONE);
            float home = drag.homeTravel();
            assertTrue(Math.abs(home) > 10f);
            // Part way back: the push is reduced, the other pane keeps its size.
            Windows.Arranged part = Windows.arrange(drag.to(home / 2f), PHONE);
            assertEquals(size(at(base, b), horizontalEdge), size(at(part, b), horizontalEdge), EPS);
            assertTrue(size(at(part, a), horizontalEdge) < size(at(base, a), horizontalEdge));
            assertTrue(size(at(part, a), horizontalEdge) > size(at(Windows.arrange(drag.to(home), PHONE), a), horizontalEdge));
            // Exactly home: both at their shares, nothing pushed.
            Windows.Arranged atHome = Windows.arrange(drag.to(home), PHONE);
            for (Windows.Edge e : atHome.edges) if (e.path.length == edge.path.length) assertTrue(e.atHome);
            // Past home: the pushed pane is smaller than its share, the other larger, both whole.
            Windows.Arranged past = Windows.arrange(drag.to(home + Math.signum(home) * 40f), PHONE);
            assertTrue(size(at(past, a), horizontalEdge) < size(at(atHome, a), horizontalEdge) - 1f);
            assertTrue(size(at(past, b), horizontalEdge) > size(at(atHome, b), horizontalEdge) + 1f);
            float window = horizontalEdge ? past.windows.get(0).bottom - past.windows.get(0).top : past.windows.get(0).right - past.windows.get(0).left;
            assertEquals(window, size(at(past, a), horizontalEdge) + size(at(past, b), horizontalEdge) + 8f, EPS);
        }
    }

    private static float size(Windows.Placed p, boolean horizontalEdge) {
        return horizontalEdge ? p.bottom - p.top : p.right - p.left;
    }

    @Test
    public void aLaterDragBackUndoesAPushToTheRightThenShrinksThePushedPane() {
        Windows.State state = halves();
        assertContinues(pushedAndLifted(state, 2, 3, 1, 60f), 2, 3, false);
    }

    @Test
    public void aLaterDragContinuesAPushOfTheSecondPart() {
        Windows.State state = halves();
        assertContinues(pushedAndLifted(state, 2, 3, -1, -60f), 3, 2, false);
    }

    @Test
    public void aLaterDragContinuesAVerticalPush() {
        Windows.State state = open(1, 2, 3);
        assertContinues(pushedAndLifted(state, 1, 2, 1, 100f), 1, 2, true);
    }

    @Test
    public void aDragOnAnUnpushedEdgeStillFollowsTheFirstMovement() {
        Windows.State state = halves();
        Windows.Edge edge = Windows.edgeBetween(state, 2, 3, PHONE);
        assertTrue(Windows.beginDrag(state, edge, 1, PHONE).anchorsFirst());
        assertTrue(!Windows.beginDrag(state, edge, -1, PHONE).anchorsFirst());
    }

    @Test
    public void aPushedPaneKeepsAtLeast28dpInView() {
        Windows.State state = halves();
        Windows.Drag drag = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE);
        Windows.Arranged a = Windows.arrange(drag.to(1000f), PHONE);
        assertEquals(W - 28f, at(a, 3).left, EPS);
    }

    @Test
    public void pushingDownSlidesTheBottomRowUnderTheWindowsBottom() {
        Windows.State state = open(1, 2, 3);
        Windows.Drag drag = Windows.beginDrag(state, Windows.edgeBetween(state, 1, 2, PHONE), 1, PHONE);
        Windows.Arranged a = Windows.arrange(drag.to(100f), PHONE);
        assertRect(at(a, 1), 0, 0, W, 496);
        assertRect(at(a, 2), 0, 504, 196, 900);
        assertRect(at(a, 3), 204, 504, W, 900);
    }

    @Test
    public void focusingAPushedPaneBringsItInAndPushesTheOtherOffTheOppositeSide() {
        Windows.State state = halves();
        Windows.State pushed = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(60f);
        Windows.Arranged a = Windows.arrange(Windows.focus(pushed, 3), PHONE);
        assertRect(at(a, 3), 204, 0, W, H);
        assertRect(at(a, 2), -60, 0, 196, H);
    }

    @Test
    public void edgesAtHomeAndPushedAreTold() {
        Windows.State state = open(1, 2, 3);
        Windows.Arranged a = Windows.arrange(state, PHONE);
        assertEquals(2, a.edges.size());
        for (Windows.Edge e : a.edges) assertTrue(e.atHome);
        Windows.State pushed = Windows.beginDrag(state, Windows.edgeBetween(state, 1, 2, PHONE), 1, PHONE).to(30f);
        boolean anyPushed = false;
        for (Windows.Edge e : Windows.arrange(pushed, PHONE).edges) anyPushed |= !e.atHome;
        assertTrue(anyPushed);
    }

    // ---- navigation --------------------------------------------------------------------------------

    @Test
    public void leftAndRightMoveInsideTheWindowThenToTheNextWindow() {
        Windows.State state = open(1, 2, 3, 4);
        assertEquals(3, Windows.neighbour(state, 2, Windows.RIGHT, PHONE));
        assertEquals(4, Windows.neighbour(state, 3, Windows.RIGHT, PHONE));
        assertEquals(3, Windows.neighbour(state, 4, Windows.LEFT, PHONE));
    }

    @Test
    public void aRowSwipeLandsOnTheNextWindowsLastFocusedPane() {
        // Window 0 holds 1, 2, 3 (portrait cap); window 1 holds 4 and 5.
        Windows.State state = open(1, 2, 3, 4, 5);
        assertEquals(0, state.windowOf(3));
        assertEquals(1, state.windowOf(5));
        assertEquals(5, Windows.windowStep(state, 1, 1));
        assertEquals(3, Windows.windowStep(state, 4, -1));
        state = Windows.focus(state, 2);
        assertEquals(2, Windows.windowStep(state, 5, -1));
        state = Windows.focus(state, 4);
        assertEquals(4, Windows.windowStep(state, 2, 1));
    }

    @Test
    public void aRowSwipePastTheEndsLeavesTheWindowsAndFromOutsideThemGoesNowhere() {
        Windows.State state = open(1, 2, 3, 4);
        assertEquals(Windows.EDGE, Windows.windowStep(state, 1, -1));
        assertEquals(Windows.EDGE, Windows.windowStep(state, 4, 1));
        assertEquals(Windows.NONE, Windows.windowStep(state, 99, 1));
        assertEquals(Windows.NONE, Windows.windowStep(state, 1, 0));
    }

    @Test
    @SuppressWarnings("ConstantConditions")
    public void aRowSwipeOntoAnEmptyWindowGoesNowhere() {
        List<Windows.Window> windows = new ArrayList<>();
        windows.add(new Windows.Window(new Windows.Leaf(1), new long[] {1}));
        windows.add(new Windows.Window(null, new long[0]));
        Windows.State state = new Windows.State(windows, 1, 0);
        assertEquals(Windows.NONE, Windows.windowStep(state, 1, 1));
    }

    @Test
    public void upAndDownMoveInsideTheWindowAndAtItsEdgeLeaveIt() {
        Windows.State state = open(1, 2, 3);
        assertEquals(1, Windows.neighbour(state, 3, Windows.UP, PHONE));
        assertEquals(Windows.EDGE, Windows.neighbour(state, 1, Windows.UP, PHONE));
        assertEquals(Windows.EDGE, Windows.neighbour(state, 2, Windows.DOWN, PHONE));
        assertEquals(Windows.EDGE, Windows.neighbour(state, 1, Windows.LEFT, PHONE));
        assertEquals(Windows.EDGE, Windows.neighbour(state, 3, Windows.RIGHT, PHONE));
        assertEquals(Windows.NONE, Windows.neighbour(state, 99, Windows.LEFT, PHONE));
    }

    @Test
    public void twoCandidatesGoToTheOneFocusedLastAndAFirstVisitPicksBottomLeft() {
        // Three windows come at once (a restore) with the top one focused: neither bottom pane was visited.
        Windows.State state = Windows.sync(tiles(1, 2, 3), null, 1, PHONE);
        assertEquals("first visit going down: bottom left", 2, Windows.neighbour(state, 1, Windows.DOWN, PHONE));
        state = Windows.focus(Windows.focus(state, 3), 1);
        assertEquals(3, Windows.neighbour(state, 1, Windows.DOWN, PHONE));
    }

    @Test
    public void enteringABayFromTheSideGoesToTheOneFocusedLastElseTheTop() {
        Windows.State state = open(1, 2, 3, 4, 5, 6);
        // Window 1's right side holds the top and bottom right; bottom right was focused last.
        assertEquals(3, Windows.neighbour(Windows.focus(state, 4), 4, Windows.LEFT, PHONE));
        // The saved form keeps the visits.
        Windows.State back = Windows.sync(tiles(1, 2, 3, 4, 5, 6), Windows.decode(Windows.encode(state)), 4, PHONE);
        assertEquals(3, Windows.neighbour(back, 4, Windows.LEFT, PHONE));
        // From the columns form no pane has been visited: the top one.
        Windows.State cold = Windows.sync(tiles(1, 2, 3, 4), Windows.decode(
            "{\"columns\":[{\"windows\":[1,2]},{\"windows\":[3]},{\"windows\":[4]}]}"), 4, PHONE);
        assertEquals(3, Windows.neighbour(cold, 4, Windows.LEFT, PHONE));
        assertEquals(1, Windows.neighbour(cold, 3, Windows.LEFT, PHONE));
    }

    @Test
    public void navigationFollowsTheShapeNotTheCurrentSizes() {
        Windows.State state = open(1, 2, 3);
        Windows.State pushed = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(180f);
        assertEquals(3, Windows.neighbour(pushed, 2, Windows.RIGHT, PHONE));
    }

    // ---- the saved form --------------------------------------------------------------------------------

    @Test
    public void theSavedFormComesBackTheSame() {
        Windows.State state = Windows.beginDrag(open(1, 2, 3, 4), Windows.edgeBetween(open(1, 2, 3, 4), 2, 3, PHONE), 1, PHONE)
            .to(-30f);
        Windows.State back = Windows.decode(Windows.encode(state));
        assertNotNull(back);
        Windows.Arranged a = Windows.arrange(Windows.sync(tiles(1, 2, 3, 4), back, 4, PHONE), PHONE);
        Windows.Arranged b = Windows.arrange(Windows.sync(tiles(1, 2, 3, 4), state, 4, PHONE), PHONE);
        for (long id = 1; id <= 4; id++) {
            assertEquals(at(b, id).left, at(a, id).left, EPS);
            assertEquals(at(b, id).bottom, at(a, id).bottom, EPS);
        }
    }

    @Test
    public void anOldColumnsFormBecomesOneWindowPerColumn() {
        String columns = "{\"scroll\":0,\"columns\":[{\"windows\":[1,2],\"width\":1,\"preset\":true},"
            + "{\"windows\":[3],\"width\":1,\"preset\":true}]}";
        Windows.State state = Windows.decode(columns);
        assertNotNull(state);
        assertEquals(2, state.windows.size());
        Windows.Arranged a = Windows.arrange(Windows.sync(tiles(1, 2, 3), state, 1, PHONE), PHONE);
        assertRect(at(a, 1), 0, 0, W, 396);
        assertRect(at(a, 3), W + GAP, 0, 2 * W + GAP, H);
    }

    @Test
    public void unreadableFormsAreNull() {
        assertNull(Windows.decode(null));
        assertNull(Windows.decode("nonsense"));
        assertFalse(Windows.decode("{\"bays\":[]}") == null);
    }

    @Test
    public void aTabGroupIsOneLeafWhicheverTabShows() {
        List<long[]> grouped = new ArrayList<>();
        grouped.add(new long[] {1});
        grouped.add(new long[] {2, 3});
        Windows.State state = Windows.sync(grouped, open(1, 2), 2, PHONE);
        List<long[]> switched = new ArrayList<>();
        switched.add(new long[] {1});
        switched.add(new long[] {3, 2});
        state = Windows.sync(switched, state, 3, PHONE);
        Windows.Arranged a = Windows.arrange(state, PHONE);
        assertRect(at(a, 3), 0, 404, W, H);
        assertEquals(2, a.placed.size());
    }

    // ---- keys and the pane menu ----------------------------------------------------------------

    @Test
    public void aMoveSidewaysSwapsTwoPanesPlaces() {
        Windows.Arranged a = Windows.arrange(Windows.swap(open(1, 2, 3), 2, 3), PHONE);
        assertRect(at(a, 3), 0, 404, 196, H);
        assertRect(at(a, 2), 204, 404, W, H);
    }

    @Test
    public void paneSizeSetsThePanesShareOfItsSplitAndFullPushesItsNeighbourAside() {
        Windows.State state = open(1, 2, 3);
        Windows.Arranged third = Windows.arrange(Windows.withSize(state, 1, 1f / 3f, PHONE), PHONE);
        assertEquals(792f / 3f, at(third, 1).bottom, EPS);
        Windows.Arranged full = Windows.arrange(Windows.withSize(state, 1, 1f, PHONE), PHONE);
        // The bottom row keeps 28 dp in view.
        assertEquals(H - 28f, at(full, 2).top, EPS);
    }

    @Test
    public void aNudgePushesTheFocusedPanesOwnEdge() {
        Windows.State state = open(1, 2, 3);
        Windows.Arranged wider = Windows.arrange(Windows.nudge(state, 2, true, 40f, PHONE), PHONE);
        assertRect(at(wider, 2), 0, 404, 236, H);
        Windows.Arranged narrower = Windows.arrange(Windows.nudge(state, 3, true, -40f, PHONE), PHONE);
        assertRect(at(narrower, 3), 244, 404, W, H);
        // A pane with no edge that way is left as it is.
        assertTrue(Windows.nudge(state, 1, true, 40f, PHONE) == state);
    }

    // ---- drops (ADR 0048 §2) ---------------------------------------------------------------

    @Test
    public void aPaneDroppedOnAnotherSideSplitsThatPane() {
        Windows.State state = open(1, 2, 3, 4);
        // Pane 4 dropped on the left of the top pane: the top row splits, 4 on its left.
        Windows.State dropped = Windows.placeBeside(state, 1, 4, Windows.SIDE_LEFT, PHONE);
        assertEquals("its bay went with it", 1, dropped.windows.size());
        Windows.Arranged a = Windows.arrange(dropped, PHONE);
        assertRect(at(a, 4), 0, 0, 196, 396);
        assertRect(at(a, 1), 204, 0, W, 396);
        assertEquals(4, dropped.focused);
    }

    @Test
    public void aPaneDroppedBetweenWindowsBecomesAWindowThere() {
        Windows.State state = open(1, 2, 3);
        Windows.State dropped = Windows.newWindowBeside(state, 1, 3, false, PHONE);
        assertEquals(2, dropped.windows.size());
        assertEquals(3, dropped.windows.get(1).panes()[0]);
        assertEquals(2, dropped.windows.get(0).size());
    }

    // ---- the bar's miniatures ------------------------------------------------------------------------

    @Test
    public void eachWindowsMiniatureIsItsRealShapeAtHome() {
        Windows.State pushed = Windows.beginDrag(open(1, 2, 3, 4), Windows.edgeBetween(open(1, 2, 3, 4), 1, 2, PHONE), 1, PHONE)
            .to(80f);
        List<Windows.Shape> shapes = Windows.shapes(pushed, PHONE);
        assertEquals(2, shapes.size());
        Windows.Shape t = shapes.get(0);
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

    /** The state as a pane floats away and the rest tile on, then comes back as a new tile at the end. */
    private static Windows.State floatedAndBack(Windows.State state, long id, long focusAfter, long... rest) {
        Windows.State away = Windows.sync(tiles(rest), state, focusAfter, PHONE);
        long[] all = Arrays.copyOf(rest, rest.length + 1);
        all[rest.length] = id;
        return Windows.sync(tiles(all), away, id, PHONE);
    }

    @Test
    public void aFirstWindowThatFloatsAndTilesAgainIsFirstAgain() {
        Windows.State state = Windows.newWindow(open(1), 2);
        assertEquals(2, state.windows.size());
        Windows.Slot slot = Windows.slotOf(state, 1, PHONE);
        Windows.State back = floatedAndBack(state, 1, 2, 2);
        // Without the slot it comes back after the pane that stayed.
        assertEquals(2L, back.windows.get(0).panes()[0]);
        Windows.State restored = Windows.restore(back, 1, slot, PHONE);
        assertEquals(1L, restored.windows.get(0).panes()[0]);
        assertEquals(2L, restored.windows.get(1).panes()[0]);
    }

    @Test
    public void aPaneThatFloatsAndTilesAgainTakesItsSideOfItsNeighbour() {
        Windows.State state = Windows.split(open(1), 1, 2, false, PHONE);
        Windows.Slot slot = Windows.slotOf(state, 1, PHONE);
        Windows.State back = floatedAndBack(state, 1, 2, 2);
        Windows.Arranged laid = Windows.arrange(Windows.restore(back, 1, slot, PHONE), PHONE);
        assertTrue(at(laid, 1).top < at(laid, 2).top);
    }

    @Test
    public void aChangedLayoutLeavesTheReturningTileWhereItLanded() {
        Windows.State state = Windows.newWindow(open(1), 2);
        Windows.Slot slot = Windows.slotOf(state, 1, PHONE);
        // A third pane opened a window while 1 was a Float: the row has another window now.
        Windows.State away = Windows.newWindow(Windows.sync(tiles(2), state, 2, PHONE), 3);
        Windows.State back = Windows.sync(tiles(2, 3, 1), away, 1, PHONE);
        assertEquals(Arrays.toString(back.panes()), Arrays.toString(Windows.restore(back, 1, slot, PHONE).panes()));
    }

    @Test
    public void aTileBesideAPaneOfTwoReturnsBesideTheWholePane() {
        // One window: 1 beside a pane of 2 and 3 stacked; 1 floats and tiles again.
        Windows.State window = Windows.split(Windows.split(open(1), 1, 2, true, PHONE), 2, 3, false, PHONE);
        Windows.Slot slot = Windows.slotOf(window, 1, PHONE);
        Windows.Arranged before = Windows.arrange(window, PHONE);
        Windows.State back = floatedAndBack(window, 1, 2, 2, 3);
        Windows.Arranged after = Windows.arrange(Windows.restore(back, 1, slot, PHONE), PHONE);
        for (long id : new long[] {1, 2, 3}) {
            assertRect(at(after, id), at(before, id).left, at(before, id).top, at(before, id).right,
                at(before, id).bottom);
        }
    }

    // ---- a window of one tile goes bare (2026-12-16) -----------------------------------------------

    /** The phone's room reaching 8 px to each side, 40 px up to the bar and 8 px down: the screen. */
    private static final Windows.Metrics BARE = PHONE.withBare(8f, 40f, 8f, 8f);

    @Test
    public void aLonePaneReachesTheScreensEdges() {
        Windows.Arranged a = Windows.arrange(open(1), BARE);
        assertRect(at(a, 1), -8f, -40f, W + 8f, H + 8f);
        assertEquals(-8f, a.windows.get(0).left, EPS);
        assertEquals(-40f, a.windows.get(0).top, EPS);
        assertTrue(Windows.bareWindows(open(1), BARE)[0]);
    }

    @Test
    public void aSplitWindowKeepsItsFrameAndRoom() {
        Windows.State split = open(1, 2);
        assertEquals(2, split.windows.get(0).size());
        Windows.Arranged bare = Windows.arrange(split, BARE);
        Windows.Arranged framed = Windows.arrange(split, PHONE);
        for (long id : new long[] {1, 2}) {
            assertRect(at(bare, id), at(framed, id).left, at(framed, id).top, at(framed, id).right,
                at(framed, id).bottom);
        }
        assertFalse(Windows.bareWindows(split, BARE)[0]);
    }

    @Test
    public void windowsStandAScreenApartSoABareOneNeverCoversItsNeighbour() {
        // Window 1 split, window 2 alone: each new window starts bare.
        Windows.State state = Windows.newWindow(open(1, 2), 3);
        Windows.Arranged a = Windows.arrange(state, BARE);
        boolean[] bare = Windows.bareWindows(state, BARE);
        assertFalse(bare[0]);
        assertTrue(bare[1]);
        float stride = W + 16f;
        assertRect(at(a, 3), stride - 8f, -40f, stride + W + 8f, H + 8f);
        // The split window's right edge and the bare one's reach meet no closer than the gap.
        assertTrue(a.windows.get(0).right + 8f <= a.windows.get(1).left + EPS);
        assertEquals(stride, a.scroll, EPS);
    }

    /** The phone turned, its camera 30 px of the screen's left: the frames beside it go on under it. */
    @Test
    public void aSplitsFramesGoOnUnderACameraAtTheSideAndNoTileMoves() {
        Windows.State state = Windows.newWindow(Windows.split(open(1), 1, 2, true, PHONE), 3);
        Windows.Metrics beside = BARE.withSides(30f, 0f);
        Windows.Arranged plain = Windows.arrange(state, BARE);
        Windows.Arranged a = Windows.arrange(state, beside);
        for (long id : new long[] {1, 2}) {
            assertRect(at(a, id), at(plain, id).left, at(plain, id).top, at(plain, id).right, at(plain, id).bottom);
        }
        List<ScrollingLayoutPolicy.Placement> frames = a.layout().frames().placements;
        assertEquals(-30f, frames.get(0).left, EPS);
        assertEquals("its own side of the split", at(plain, 1).right, frames.get(0).right, EPS);
        assertEquals("not cut there", -30f, at(a, 1).clip.left, EPS);
        assertEquals("the pane beside it", at(plain, 2).left, frames.get(1).left, EPS);
        // The bare window next to it goes on under it too, and stays out of sight beside this one.
        assertEquals(at(plain, 3).right - at(plain, 3).left, at(a, 3).right - at(a, 3).left, EPS);
        assertEquals(30f, at(a, 3).reachLeft, EPS);
        assertTrue(frames.get(2).left >= at(a, 2).right + 8f - EPS);
    }

    @Test
    public void aWideViewShowingTwoWindowsKeepsThemFramed() {
        Windows.Metrics wide = new Windows.Metrics(2000f, 800f, GAP, 1f, 0f, 0f);
        assertTrue(Windows.windowsShown(2000f, 1f, GAP) > 1);
        Windows.Metrics bare = wide.withBare(8f, 40f, 8f, 8f).withSides(30f, 0f);
        Windows.State state = Windows.sync(tiles(1), null, 1, wide);
        assertFalse(Windows.bareWindows(state, bare)[0]);
    }

    @Test
    public void aBarePaneFoldedOverTheKeyboardStaysEdgeToEdgeAboveIt() {
        ScrollingLayoutPolicy.Layout folded = new ScrollingLayoutPolicy.Layout(java.util.Arrays.asList(
            new ScrollingLayoutPolicy.Placement(1L, 0, 0, 0f, 0f, W, 600f),
            new ScrollingLayoutPolicy.Placement(2L, 1, 0, W + 16f, 0f, 2 * W + 16f, H)), 2 * W + 16f);
        ScrollingLayoutPolicy.Layout shown = Windows.bareOverFold(folded, BARE, 0f);
        // Out to the sides and up under the top row; its bottom stays where the keyboard's room ends.
        ScrollingLayoutPolicy.Placement p = shown.placements.get(0);
        assertEquals(-8f, p.left, EPS);
        assertEquals(-40f, p.top, EPS);
        assertEquals(W + 8f, p.right, EPS);
        assertEquals(600f, p.bottom, EPS);
    }

    @Test
    public void aFramedPaneFoldedOverTheKeyboardKeepsItsRoom() {
        ScrollingLayoutPolicy.Layout folded = new ScrollingLayoutPolicy.Layout(java.util.Collections.singletonList(
            new ScrollingLayoutPolicy.Placement(1L, 0, 0, 0f, 0f, W, 600f)), W);
        assertEquals(folded, Windows.bareOverFold(folded, PHONE.withBare(8f, 40f, 8f, 8f, id -> id == 1L), 0f));
        assertEquals(folded, Windows.bareOverFold(folded, PHONE, 0f));
    }

    /**
     * Fold panes into tabs off (the default), the keyboard shortens every pane: a bare window's
     * reach above the room was shortened with it, which took its grid and title line down from the
     * top. It reaches up under the top row as at rest; its bottom ends where the keyboard's room ends.
     */
    @Test
    public void aBarePaneShortenedOverTheKeyboardStillReachesUnderTheTopRow() {
        float k = 0.6f;
        // Laid out bare (reach 8, 40, 8, 8) over a 1000 px room, then every top and bottom times k.
        ScrollingLayoutPolicy.Layout shortened = new ScrollingLayoutPolicy.Layout(java.util.Arrays.asList(
            new ScrollingLayoutPolicy.Placement(1L, 0, 0, -8f, -40f * k, W + 8f, (1000f + 8f) * k),
            new ScrollingLayoutPolicy.Placement(2L, 1, 0, W + 16f, 0f, 2 * W + 16f, 1000f * k)), 2 * W + 16f);
        ScrollingLayoutPolicy.Layout shown = Windows.bareOverShorten(shortened, new boolean[] {true, false}, BARE, k, 0f);
        ScrollingLayoutPolicy.Placement p = shown.placements.get(0);
        assertEquals(-8f, p.left, EPS);
        assertEquals(-40f, p.top, EPS);
        assertEquals(W + 8f, p.right, EPS);
        assertEquals(1000f * k, p.bottom, EPS);
        // A framed window's pane is left as shortened.
        assertEquals(shortened.placements.get(1), shown.placements.get(1));
        assertEquals(shortened, Windows.bareOverShorten(shortened, new boolean[] {false, false}, BARE, k, 0f));
        assertEquals(shortened, Windows.bareOverShorten(shortened, new boolean[] {true, false}, PHONE, k, 0f));
    }

    /** Four panes in a grid (1 and 2 over 3 and 4) above pane 5. */
    static Windows.State gridOverOne() {
        Windows.State state = Windows.split(open(1), 1, 5, false, PHONE);
        state = Windows.split(state, 1, 2, true, PHONE);
        state = Windows.split(state, 1, 3, false, PHONE);
        return Windows.split(state, 2, 4, false, PHONE);
    }

    private static float height(Windows.Placed p) {
        return p.bottom - p.top;
    }

    private static Windows.Drag dragOf(Windows.State state, long a, long b, Windows.Metrics metrics) {
        return Windows.beginDrag(state, Windows.edgeBetween(state, a, b, metrics), 1, metrics);
    }

    @Test
    public void aBorderInsideAGridMovesSpaceBetweenItsTwoPanesAlone() {
        Windows.State state = gridOverOne();
        Windows.Arranged before = Windows.arrange(state, PHONE);
        for (float travel : new float[] {60f, -60f}) {
            Windows.State moved = dragOf(state, 2, 4, PHONE).to(travel);
            Windows.Arranged after = Windows.arrange(moved, PHONE);
            assertEquals(height(at(before, 2)) + travel, height(at(after, 2)), EPS);
            assertEquals(height(at(before, 4)) - travel, height(at(after, 4)), EPS);
            assertEquals("4 still ends with the grid", at(before, 4).bottom, at(after, 4).bottom, EPS);
            for (long id : new long[] {1, 3, 5}) {
                Windows.Placed p = at(before, id);
                assertRect(at(after, id), p.left, p.top, p.right, p.bottom);
            }
            Windows.Arranged back = Windows.arrange(dragOf(moved, 2, 4, PHONE).to(-travel), PHONE);
            assertEquals("dragged back, as it was", at(before, 4).top, at(back, 4).top, EPS);
        }
    }

    @Test
    public void aTradeStopsWhereAPaneOnEitherSideIsAtItsLeast() {
        Windows.Metrics metrics = PHONE.withMinimum(0f, 70f);
        // Pane 4 is two panes, 4 over 6: both keep their least.
        Windows.State state = Windows.split(gridOverOne(), 4, 6, false, PHONE);
        Windows.Drag drag = dragOf(state, 2, 4, metrics);
        Windows.Arranged far = Windows.arrange(drag.to(5000f), metrics);
        assertEquals(70f, height(at(far, 4)), EPS);
        assertEquals(70f, height(at(far, 6)), EPS);
        assertEquals(70f, height(at(Windows.arrange(drag.to(-5000f), metrics), 2)), EPS);
    }

    @Test
    public void aTradeInATightGridStillMovesBothWays() {
        Windows.State state = gridOverOne();
        Windows.Drag drag = dragOf(state, 2, 4, PHONE.withMinimum(0f, 300f));
        assertTrue(drag.maxTravel() > 20f);
        assertTrue(drag.minTravel() < -20f);
    }

    @Test
    public void withFitPanesOnTheOutermostBorderTradesTooAndNothingLeavesTheWindow() {
        Windows.State state = gridOverOne();
        Windows.Placed big = at(Windows.arrange(state, PHONE), 5);
        Windows.Placed off = at(Windows.arrange(dragOf(state, 4, 5, PHONE).to(100f), PHONE), 5);
        assertEquals("off: pushed at its own size", height(big), height(off), EPS);
        Windows.Metrics fits = PHONE.withFits(true);
        Windows.Placed on = at(Windows.arrange(dragOf(state, 4, 5, fits).to(100f), fits), 5);
        assertRect(on, big.left, big.top + 100f, big.right, H);
    }

    /** A pane over two had a handle by each of the two, as if its border moved in halves. */
    @Test
    public void aGapHasOneHandleOnItsMiddleHoweverManyPanesStandAlongIt() {
        Windows.State state = open(1, 2, 3);
        Windows.Edge under = Windows.edgeBetween(state, 1, 2, PHONE);
        assertEquals("under the middle of the top pane", W / 2f, under.middleX(), 1f);
        assertEquals(W, under.shownLength(), EPS);
        // Its lower panes traded or pushed, the border and its handle stay.
        Windows.State moved = Windows.beginDrag(state, Windows.edgeBetween(state, 2, 3, PHONE), 1, PHONE).to(60f);
        assertEquals(W / 2f, Windows.edgeBetween(moved, 1, 2, PHONE).middleX(), 1f);
    }

    @Test
    public void aGapPushedOffItsWindowHasNoHandle() {
        Windows.State state = Windows.split(gridOverOne(), 5, 6, false, PHONE);
        Windows.Drag drag = dragOf(state, 4, 5, PHONE);
        Windows.Edge hidden = Windows.edgeBetween(drag.to(drag.maxTravel()), 5, 6, PHONE);
        assertTrue("the gap was pushed out of the window", hidden.middleY() > hidden.clip.bottom);
        assertEquals(0f, hidden.shownLength(), EPS);
    }

    @Test
    public void aGapPushedUnderTheWindowBesideTakesNoFinger() {
        // Two windows in view: 2 beside 3 over nothing, 3 split again, and 4 in the window to the right.
        Windows.Metrics wide = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        Windows.State state = Windows.split(open(2), 2, 3, true, wide);
        state = Windows.newWindow(Windows.split(state, 3, 6, true, wide), 4);
        Windows.Drag drag = dragOf(state, 2, 3, wide);
        state = drag.to(drag.maxTravel());
        Windows.Arranged pushed = Windows.arrange(state, wide);
        Windows.Edge hidden = Windows.edgeBetween(state, 3, 6, wide);
        assertTrue("under the window beside", hidden.middleX() > at(pushed, 4).left);
        TilingInput.Zone zone = TilingInput.edgeZoneAt(hidden.middleX(), 400f, -50f, 850f,
            0f, 0f, 1000f, 800f, pushed.edges, 0f, 24f);
        assertTrue(zone.kind != TilingInput.Zone.Kind.EDGE);
    }

    @Test public void aViewShowsAsManyWindowsAsFit() {
        Windows.State state = Windows.newWindow(Windows.newWindow(open(2), 3), 4);
        Windows.Metrics two = new Windows.Metrics(1000f, 800f, GAP, 1f, 0f, 0f);
        state = Windows.sync(tiles(2, 3, 4), state, 3, two);
        assertTrue(state.shows(3, two));
        assertEquals("the window beside it, one way or the other", 2,
            (state.shows(2, two) ? 1 : 0) + (state.shows(3, two) ? 1 : 0) + (state.shows(4, two) ? 1 : 0));
        state = Windows.sync(tiles(2, 3, 4), state, 3, PHONE);
        assertTrue(state.shows(3, PHONE));
        assertFalse(state.shows(2, PHONE) || state.shows(4, PHONE) || state.shows(9, PHONE));
    }

    @Test public void aRoomThatPassesTurnsNoWindow() {
        Windows.Metrics wide = new Windows.Metrics(410f, 400f, GAP, 1f, 0f, 0f);
        Windows.Metrics searching = new Windows.Metrics(410f, 460f, GAP, 1f, 0f, 0f);
        assertTrue(wide.wide());
        assertFalse("tall enough to turn by itself", searching.wide());
        assertTrue(searching.withPassing(60f).withFits(true).wide());
        assertFalse("taken away, it turns none either",
            new Windows.Metrics(410f, 380f, GAP, 1f, 0f, 0f).withPassing(-60f).wide());
    }
}
