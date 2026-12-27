package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

/** Which part of the Dock moves whole and which fades while one of its rows comes, goes or changes its height. */
@RunWith(RobolectricTestRunner.class)
public class DockRowMoveTest {

    private static final List<RectF> ROWS = Arrays.asList(
        new RectF(0, 4, 300, 44), new RectF(0, 48, 300, 88), new RectF(0, 92, 300, 132));

    @Test public void aRowBetweenTwoLeavesBothWhole() {
        assertEquals(46f, DockRowMove.above(ROWS, 1), 0.01f);
        assertEquals(46f, DockRowMove.below(ROWS, 1, 136f), 0.01f);
    }

    /** Without the row the room is as much lower as the part that fades: nothing is left to fade there. */
    @Test public void theFirstAndTheLastRowReachTheDocksEdges() {
        assertEquals(0f, DockRowMove.above(ROWS, 0), 0f);
        assertEquals(90f, DockRowMove.below(ROWS, 0, 136f), 0.01f);
        assertEquals(90f, DockRowMove.above(ROWS, 2), 0.01f);
        assertEquals(0f, DockRowMove.below(ROWS, 2, 136f), 0f);
    }

    /** The A-Z letters are a view of their own, which asks where its row is. */
    @Test public void aRowAboveRidesAndOneBelowStands() {
        DockRowMove move = new DockRowMove();
        assertEquals("nothing moves", 0f, move.ride(20f, 92, 0f), 0f);
        move.begin(new Object(), 136, 46f, 46f);
        assertEquals("above, as it sets out", -44f, move.ride(20f, 92, 0f), 0f);
        assertEquals("above, halfway", -22f, move.ride(20f, 92, 0.5f), 0f);
        assertEquals("below", 0f, move.ride(70f, 92, 0f), 0f);
        move.end();
        assertEquals("there", 0f, move.ride(20f, 92, 0f), 0f);
    }
}
