package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** A titlebar under matrix rain blinked between the row's colour and its glass (#547, a recording from a phone). */
public class SteadyRowTest {

    private static final int GREY = 0xFF454246;
    private static final int GREEN = 0xFF008000;

    /** Frames of that recording, 30 a second: 1 where the bar's row was one solid colour. */
    private static final String RAIN =
        "11100110001110111010010111111111101001011000100000000000000000000000000000000000000000000";

    @Test public void matrixRainOverTheRowDoesNotBlinkTheBar() {
        SteadyRow row = new SteadyRow();
        row.see(0, 0L);
        int worn = 0, changes = 0;
        long now = 10_000L;
        for (int i = 0; i < RAIN.length(); i++, now += 33L) {
            int next = row.see(RAIN.charAt(i) == '1' ? GREY : 0, now);
            if (next != worn) changes++;
            worn = next;
        }
        assertEquals(0, changes);
    }

    @Test public void aProgramsBarIsWornWithinAMomentAndLetGo() {
        SteadyRow row = new SteadyRow();
        row.see(0, 0L);
        assertEquals("not for one frame", 0, row.see(GREY, 10_000L));
        assertEquals(SteadyRow.HOLD_MS, row.askAgainInMs(10_000L));
        assertEquals(GREY, row.see(GREY, 10_000L + SteadyRow.HOLD_MS));
        assertEquals("nothing left to ask", -1L, row.askAgainInMs(10_000L + SteadyRow.HOLD_MS));

        long later = 20_000L;
        assertEquals(GREY, row.see(0, later));
        assertEquals("at rest it lets go as quickly", 0, row.see(0, later + SteadyRow.HOLD_MS));
    }

    @Test public void oneColourGivingWayToAnotherIsFollowedAtOnce() {
        SteadyRow row = new SteadyRow();
        assertEquals("what it first reads is worn as it is", GREY, row.see(GREY, 0L));
        assertEquals(GREEN, row.see(GREEN, 10_000L));
    }

    @Test public void aRowThatJustChangedHasToStandLongerAndIsFollowedThen() {
        SteadyRow row = new SteadyRow();
        row.see(0, 0L);
        row.see(GREY, 10_000L);
        row.see(GREY, 10_000L + SteadyRow.HOLD_MS);
        long moved = 10_500L;
        assertEquals(GREY, row.see(0, moved));
        assertEquals("a moment is not enough now", GREY, row.see(0, moved + SteadyRow.HOLD_MS));
        long wait = row.askAgainInMs(moved);
        assertEquals(SteadyRow.RESTLESS_HOLD_MS, wait);
        assertEquals("asked then, it changes", 0, row.see(0, moved + wait));
    }
}
