package com.termux.app.wall;

import com.termux.app.look.WallPagesMigration;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import com.termux.app.page.PageKind;
import com.termux.app.page.StartInPolicy;

/**
 * The row's arithmetic: the seam out of Home, steps between windows, where a new
 * window goes, Start in, and the saved row position.
 */
public class WallRowTest {

    @Test
    public void aSwipeLeavesHomeOnlyFromTheLastPageAndOnlyWhenTheRowGoesOn() {
        assertTrue(WallRow.swipeLeavesHome(2, 3, 1, true));
        assertFalse("an earlier Home page pages Home", WallRow.swipeLeavesHome(1, 3, 1, true));
        assertFalse("nowhere to go: the swipe stops", WallRow.swipeLeavesHome(2, 3, 1, false));
        assertFalse("backward never leaves Home", WallRow.swipeLeavesHome(0, 3, -1, true));
        assertTrue("one Home page is its own last page", WallRow.swipeLeavesHome(0, 1, 1, true));
        assertTrue("an empty count reads as one page", WallRow.swipeLeavesHome(0, 0, 1, true));
    }

    @Test
    public void anEmptyServiceStartsAShellOnlyOnAColdStartOrWhenAsked() {
        assertTrue("cold start: the first shell", WallRow.startsShellOnConnect(true, false, false));
        assertFalse("emptied by the user: Home stays",
            WallRow.startsShellOnConnect(true, true, false));
        assertTrue("New session asks for one", WallRow.startsShellOnConnect(true, true, true));
        assertFalse("a shell is already there", WallRow.startsShellOnConnect(false, false, true));
    }

    @Test
    public void aNewWindowLandsRightAfterTheCurrentOne() {
        assertEquals(2, WallRow.insertionIndex(1, 3));
        assertEquals("after the last is the end", 3, WallRow.insertionIndex(2, 3));
        assertEquals("the first window of an empty session", 0, WallRow.insertionIndex(0, 0));
        assertEquals(1, WallRow.insertionIndex(0, 1));
    }

    @Test
    public void startInDecidesTheColdStartPage() {
        assertEquals(PageKind.HOME, WallRow.coldStart(StartInPolicy.START_IN_HOME));
        assertEquals(PageKind.TERMINAL, WallRow.coldStart(StartInPolicy.START_IN_TERMINAL));
        assertEquals("the display window is one of the Terminal's", PageKind.TERMINAL,
            WallRow.coldStart(StartInPolicy.START_IN_DISPLAY));
        assertEquals("unset is Home", PageKind.HOME, WallRow.coldStart(null));
        assertEquals(PageKind.HOME, WallRow.coldStart("TERMINAL"));
    }

    @Test
    public void theOpeningPageIsTheSavedHalfElseStartIn() {
        // A cold start: Start in decides, Home when unset.
        assertEquals(PageKind.HOME, WallRow.openingKind(null, StartInPolicy.START_IN_HOME));
        assertEquals(PageKind.TERMINAL, WallRow.openingKind(null, StartInPolicy.START_IN_TERMINAL));
        assertEquals(PageKind.HOME, WallRow.openingKind(null, null));
        // A recreation: the half it saved, whatever Start in says.
        assertEquals(PageKind.HOME,
            WallRow.openingKind(WallRow.HALF_HOME, StartInPolicy.START_IN_TERMINAL));
        assertEquals(PageKind.TERMINAL,
            WallRow.openingKind(WallRow.HALF_TERMINAL, StartInPolicy.START_IN_HOME));
        assertEquals("a half this version does not know opens Home", PageKind.HOME,
            WallRow.openingKind("display", StartInPolicy.START_IN_TERMINAL));
    }

    /**
     * The last window or float closing with nothing else open: Home shows, and the service (and
     * the activity bound to it) stays, unless there is no Home at all.
     */
    @Test
    public void theLastShellClosingShowsHomeWheneverThereIsAHome() {
        assertTrue("Home pages on the wall", WallRow.lastShellClosedShowsHome(true, false));
        assertTrue("the phone's home app", WallRow.lastShellClosedShowsHome(false, true));
        assertTrue(WallRow.lastShellClosedShowsHome(true, true));
        assertFalse("no Home at all: plain Termux's end",
            WallRow.lastShellClosedShowsHome(false, false));
    }

    /** [Home 1][Terminal][Home 2] (ids 1 3 2) and the default [Home 1][Home 2][Terminal]. */
    private static WallPages mid() {
        return WallPagesMigration.seed("home", 0, "home", 2).move(3, 1).pages;
    }

    @Test
    public void runEdgeSwipeEqualsSwipeLeavesHomeInTheDefaultOrder() {
        for (int len = 1; len <= 3; len++) {
            for (int page = 0; page < len; page++) {
                assertEquals(WallRow.swipeLeavesHome(page, len, 1, true),
                    WallRow.swipeLeavesRun(page, len, 1, true));
                // Nothing lies before the first Home page: backward never leaves.
                assertFalse(WallRow.swipeLeavesRun(page, len, -1, false));
            }
        }
        assertFalse(WallRow.swipeLeavesRun(0, 2, 1, true));
        assertTrue(WallRow.swipeLeavesRun(1, 2, 1, true));
    }

    @Test
    public void aSlotBehindTheFirstPageOfARunLetsBackwardLeave() {
        assertTrue(WallRow.swipeLeavesRun(0, 1, -1, true));
        assertTrue(WallRow.swipeLeavesRun(0, 3, -1, true));
        assertFalse(WallRow.swipeLeavesRun(1, 3, -1, true));
    }
}
