package com.termux.app.overview;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import com.termux.app.overview.OverviewKeys.Action;

import org.junit.Test;

/** The key to action decision and the selection's walk over Overview's cards. */
public class OverviewKeysTest {

    private static Action key(int code) {
        return OverviewKeys.decide(code, false, false, false, false);
    }

    @Test public void escapeClosesAndEnterOpens() {
        assertEquals(Action.CLOSE, key(KeyEvent.KEYCODE_ESCAPE));
        assertEquals(Action.OPEN, key(KeyEvent.KEYCODE_ENTER));
        assertEquals(Action.OPEN, key(KeyEvent.KEYCODE_NUMPAD_ENTER));
        assertEquals(Action.OPEN, key(KeyEvent.KEYCODE_DPAD_CENTER));
    }

    @Test public void arrowsMoveAndTabSteps() {
        assertEquals(Action.LEFT, key(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(Action.RIGHT, key(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(Action.UP, key(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(Action.DOWN, key(KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(Action.NEXT, key(KeyEvent.KEYCODE_TAB));
        assertEquals(Action.PREVIOUS,
            OverviewKeys.decide(KeyEvent.KEYCODE_TAB, true, false, false, false));
    }

    @Test public void backModifiersAndChordsAreNotOverviews() {
        assertEquals(Action.PASS, key(KeyEvent.KEYCODE_BACK));
        assertEquals(Action.PASS, key(KeyEvent.KEYCODE_CTRL_LEFT));
        assertEquals(Action.PASS, key(KeyEvent.KEYCODE_SHIFT_RIGHT));
        // The leader's Tab (Ctrl+Alt+Tab) goes to the key bindings, which close Overview again.
        assertEquals(Action.PASS, OverviewKeys.decide(KeyEvent.KEYCODE_TAB, false, true, true, false));
        assertEquals(Action.PASS, OverviewKeys.decide(KeyEvent.KEYCODE_ESCAPE, false, false, true, false));
    }

    @Test public void everyOtherKeyIsSpentSoItNeverTypesBehindTheSheet() {
        assertEquals(Action.SWALLOW, key(KeyEvent.KEYCODE_A));
        assertEquals(Action.SWALLOW, key(KeyEvent.KEYCODE_SPACE));
        assertEquals(Action.SWALLOW, key(KeyEvent.KEYCODE_DEL));
    }

    private static int[] at(int[] sizes, int row, int col, Action action) {
        int[] out = new int[2];
        assertTrue(OverviewKeys.step(sizes, row, col, action, out));
        return out;
    }

    @Test public void leftAndRightStopAtARowsEnds() {
        int[] sizes = {2, 3};
        assertArrayEquals(new int[]{1, 0}, at(sizes, 1, 0, Action.LEFT));
        assertArrayEquals(new int[]{1, 2}, at(sizes, 1, 2, Action.RIGHT));
        assertArrayEquals(new int[]{1, 2}, at(sizes, 1, 1, Action.RIGHT));
    }

    @Test public void upAndDownSkipEmptyRowsAndKeepTheColumnAsFarAsItReaches() {
        int[] sizes = {3, 0, 1};
        assertArrayEquals(new int[]{2, 0}, at(sizes, 0, 2, Action.DOWN));
        assertArrayEquals(new int[]{0, 0}, at(sizes, 2, 0, Action.UP));
        assertArrayEquals("nothing below: stays", new int[]{2, 0}, at(sizes, 2, 0, Action.DOWN));
        assertArrayEquals("nothing above: stays", new int[]{0, 1}, at(sizes, 0, 1, Action.UP));
    }

    @Test public void nextAndPreviousWalkEveryCardAndWrap() {
        int[] sizes = {2, 0, 2};
        assertArrayEquals(new int[]{0, 1}, at(sizes, 0, 0, Action.NEXT));
        assertArrayEquals(new int[]{2, 0}, at(sizes, 0, 1, Action.NEXT));
        assertArrayEquals(new int[]{0, 0}, at(sizes, 2, 1, Action.NEXT));
        assertArrayEquals(new int[]{2, 1}, at(sizes, 0, 0, Action.PREVIOUS));
        assertArrayEquals(new int[]{0, 1}, at(sizes, 2, 0, Action.PREVIOUS));
    }

    @Test public void withNoCardsThereIsNothingToSelect() {
        assertFalse(OverviewKeys.step(new int[]{0, 0}, 0, 0, Action.NEXT, new int[2]));
    }
}
