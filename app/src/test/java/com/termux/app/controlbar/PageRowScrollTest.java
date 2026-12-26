package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where a row of more page numbers than show stands: with the thumb, a finger, a flick. */
public class PageRowScrollTest {

    private static final float EPS = 0.01f;
    private static final float PITCH = 30f;

    /** Eleven numbers, five of them in view. */
    private static PageRowScroll row() {
        PageRowScroll row = new PageRowScroll();
        row.fit(11, 5, PITCH);
        return row;
    }

    @Test public void theNumbersInViewShareTheRoomWholeAndNoneIsPressedUnderItsLeast() {
        for (float room = 30f; room < 400f; room += 7f) {
            int shown = PageRowScroll.fits(12, 26f, 2f, room);
            float cell = PageRowScroll.cellPx(shown, 2f, room);
            assertTrue("room " + room, cell >= 26f - EPS);
            assertEquals("room " + room, room, shown * cell + (shown - 1) * 2f, EPS);
            assertTrue("no room for one more", shown == 12 || (shown + 1) * 28f - 2f > room);
        }
    }

    @Test public void itHoldsTheThumbInTheMiddleAsFarAsItsEndsAllow() {
        PageRowScroll row = row();
        assertEquals(0f, row.at(1f, 0L), EPS);
        assertEquals("two before it", 3f * PITCH, row.at(5f, 0L), EPS);
        assertEquals("with the thumb on its way", 3.5f * PITCH, row.at(5.5f, 0L), EPS);
        assertEquals(6f * PITCH, row.at(10f, 0L), EPS);
        assertFalse("still between moves", row.movingAt(0L));
        row.fit(5, 5, PITCH);
        assertEquals("numbers that fit do not move", 0f, row.at(4f, 0L), EPS);
    }

    @Test public void letGoItGlidesOnToWholeCellsInsideItsEnds() {
        for (float speed : new float[] {0f, 300f, 5000f, -5000f}) {
            PageRowScroll row = row();
            row.hold(70f);
            row.release(speed, 0L);
            float last = row.at(0f, 0L);
            assertEquals("from where it was let go", 70f, last, EPS);
            long t = 0L;
            for (; row.movingAt(t); t += 16L) {
                float at = row.at(0f, t);
                assertTrue("on its way", speed >= 0f ? at >= last - EPS || speed == 0f : at <= last + EPS);
                assertTrue("inside its ends", at >= 0f && at <= 6f * PITCH);
                last = at;
            }
            assertTrue("it comes to rest", t < 2000L);
            float cells = row.at(0f, 10_000L) / PITCH;
            assertEquals("on whole cells", Math.round(cells), cells, EPS);
        }
    }

    @Test public void itStaysWhereAFingerLeftItUntilThePageChangesThenGlidesToTheThumb() {
        PageRowScroll row = row();
        row.hold(0f);
        assertEquals(0f, row.at(10f, 5000L), EPS);
        row.follow(0f, 5000L, 200L);
        assertEquals("no jump as it sets off", 0f, row.at(10f, 5000L), EPS);
        assertTrue(row.movingAt(5100L));
        assertEquals(6f * PITCH, row.at(10f, 5200L), EPS);
        assertFalse(row.movingAt(5200L));
    }

    /** Moved for a number in view, the row put the next one under a finger exploring by touch, and ran away. */
    @Test public void aNumberShownInViewLeavesTheRowAndAnotherMovesItOnlyAsFarAsItTakes() {
        PageRowScroll row = row();
        row.hold(2f * PITCH);
        for (int inView = 2; inView <= 6; inView++) {
            row.show(inView, row.at(0f, 0L));
            assertEquals("number " + inView, 2f * PITCH, row.at(0f, 0L), EPS);
        }
        row.show(7, row.at(0f, 0L));
        assertEquals("last in view", 3f * PITCH, row.at(0f, 0L), EPS);
        row.show(1, row.at(0f, 0L));
        assertEquals("first in view", PITCH, row.at(0f, 0L), EPS);
    }

    /** With a fixed fade, wide cells (large text) showed no sign of the numbers past them. */
    @Test public void aNumberDimsOnlyAtAnEndWithMorePastItHoweverLongItsCell() {
        for (float cell : new float[] {28f, 44f, 70f}) {
            float fade = PageRowScroll.fadePx(cell);
            float end = 4f * cell;
            // First of its row, nothing before it: whole.
            assertEquals(1f, PageRowScroll.shown(cell / 2f, 0f, end, 0f, 180f, fade), EPS);
            // In the same place with numbers past it: dimmed, still read; gone with its middle on the edge.
            float near = PageRowScroll.shown(cell / 2f, 0f, end, cell, 120f, fade);
            assertTrue("cell " + cell + ": " + near, near > 0.4f && near < 0.8f);
            assertEquals(0f, PageRowScroll.shown(0f, 0f, end, cell, 120f, fade), EPS);
            assertEquals("the ones between", 1f, PageRowScroll.shown(1.5f * cell, 0f, end, cell, 120f, fade), EPS);
        }
    }
}
