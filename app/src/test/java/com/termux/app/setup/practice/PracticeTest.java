package com.termux.app.setup.practice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.setup.practice.Practice.Say;

import org.junit.Test;

/** Practice follows what the launcher shows: a move counts however it was made, and no wrong turn traps anyone. */
public class PracticeTest {

    private final Practice.Now mNow = new Practice.Now();

    public PracticeTest() {
        mNow.open = true;
        mNow.home = true;
        mNow.panes = 4;
    }

    private static Practice whole() {
        return new Practice(true, true, true, true, true);
    }

    private void in(int window, boolean gap) {
        mNow.home = false;
        mNow.below = 0;
        mNow.window = window;
        mNow.gap = gap;
    }

    private void expect(Practice practice, int at, Say say) {
        practice.see(mNow);
        assertEquals(say, practice.say());
        assertEquals(at, practice.at());
    }

    @Test
    public void theSixMovesFollowEachOther() {
        Practice practice = whole();
        assertTrue(practice.startsAtHome());
        assertEquals(6, practice.count());
        expect(practice, 0, Say.TERMINALS);
        in(0, true);
        expect(practice, 1, Say.NEXT_WINDOW);
        in(1, false);
        expect(practice, 2, Say.NEW_TERMINAL);
        mNow.panes = 5;
        mNow.gap = true;
        expect(practice, 3, Say.DRAG_GAP);
        mNow.resizes = 1;
        expect(practice, 4, Say.OVERVIEW);
        mNow.overview = true;
        expect(practice, 4, Say.PICK_WINDOW);
        mNow.overview = false;
        in(0, true);
        expect(practice, 5, Say.HOME);
        mNow.home = true;
        expect(practice, 6, Say.DONE);
        in(0, true);
        assertFalse("it stays over", practice.see(mNow));
    }

    @Test
    public void nothingIsDecidedWhileThePagesMove() {
        Practice practice = whole();
        expect(practice, 0, Say.TERMINALS);
        in(0, true);
        mNow.moving = true;
        assertFalse(practice.see(mNow));
        assertEquals(0, practice.at());
        mNow.moving = false;
        expect(practice, 1, Say.NEXT_WINDOW);
    }

    /** Someone who swipes past, goes Home or looks into Overview is told the way back, and no move is lost. */
    @Test
    public void aWrongTurnIsToldTheWayBack() {
        Practice practice = whole();
        in(0, true);
        expect(practice, 1, Say.NEXT_WINDOW);
        mNow.below = 1;
        expect(practice, 1, Say.BACK_UP);
        mNow.home = true;
        mNow.below = 0;
        expect(practice, 1, Say.TERMINALS);
        in(0, true);
        mNow.overview = true;
        expect(practice, 1, Say.PICK_WINDOW);
        mNow.overview = false;
        expect(practice, 1, Say.NEXT_WINDOW);
        in(1, false);
        expect(practice, 2, Say.NEW_TERMINAL);
    }

    @Test
    public void overviewClosedOntoAnotherPlaceIsNotAWindowPicked() {
        Practice practice = new Practice(false, false, true, false, true);
        in(0, true);
        practice.see(mNow);
        mNow.resizes = 1;
        expect(practice, 1, Say.OVERVIEW);
        mNow.overview = true;
        practice.see(mNow);
        mNow.overview = false;
        mNow.below = 1;
        expect(practice, 1, Say.BACK_UP);
    }

    @Test
    public void aTerminalClosedFirstStillLeavesOneToOpen() {
        Practice practice = new Practice(false, false, true, true, true);
        in(1, false);
        expect(practice, 0, Say.NEW_TERMINAL);
        mNow.panes = 3;
        expect(practice, 0, Say.NEW_TERMINAL);
        mNow.panes = 4;
        expect(practice, 1, Say.OVERVIEW);
    }

    /** Terminal only has no Home to leave or come back to; a Dock without a button is not asked for it. */
    @Test
    public void whatThisLauncherHasNotIsNotAskedFor() {
        assertEquals(4, new Practice(false, true, true, true, true).count());
        assertFalse(new Practice(false, true, true, true, true).startsAtHome());
        assertEquals("swipes switched off", 3, new Practice(true, false, true, true, true).count());
        assertTrue("the first window is full", new Practice(true, false, true, true, true).startsAtSecondWindow());
        assertEquals(1, new Practice(true, false, false, false, true).count());
    }

    /** With no gap in front there is always a way to one. */
    @Test
    public void aWindowWithNoGapIsLeftForOneThatHasOne() {
        in(1, false);
        Practice swipes = new Practice(false, true, false, false, true);
        in(0, true);
        swipes.see(mNow);
        in(1, false);
        expect(swipes, 1, Say.NEXT_WINDOW);
        expect(new Practice(false, false, true, false, true), 0, Say.OVERVIEW);
    }

    /** Folded into tabs no two panes share an edge: the card asked for a gap that never came. */
    @Test
    public void panesFoldedIntoTabsLeaveTheGapOut() {
        Practice practice = new Practice(true, true, true, true, false);
        expect(practice, 0, Say.TERMINALS);
        in(0, false);
        expect(practice, 1, Say.NEXT_WINDOW);
        in(1, false);
        expect(practice, 2, Say.NEW_TERMINAL);
        mNow.panes = 5;
        expect(practice, 3, Say.OVERVIEW);
        assertEquals(5, practice.count());
        assertEquals("nothing to practise at all", 0, new Practice(false, false, false, false, false).count());
    }

    @Test
    public void aSizeThatCouldNotChangeStillCountsWhenShown() {
        Practice practice = new Practice(false, false, false, false, true);
        in(0, true);
        expect(practice, 0, Say.DRAG_GAP);
        practice.shown();
        expect(practice, 1, Say.DONE);
    }

    /** A card nobody answers does not stand for good: it kept what the user arranged from being saved. */
    @Test
    public void practiceNobodyAnswersEndsByItself() {
        Practice practice = new Practice(false, false, false, false, true);
        in(0, true);
        expect(practice, 0, Say.DRAG_GAP);
        assertFalse("still reading, or trying things", practice.endsAfter(60_000L));
        assertTrue(practice.endsAfter(600_000L));
        mNow.resizes = 1;
        expect(practice, 1, Say.DONE);
        assertFalse(practice.endsAfter(5_000L));
        assertTrue("the last card is read by then", practice.endsAfter(10_000L));
    }
}
