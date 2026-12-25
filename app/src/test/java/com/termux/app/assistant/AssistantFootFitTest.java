package com.termux.app.assistant;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The strips over the composer give way when the chat's room is short; the composer never does. */
public class AssistantFootFitTest {

    // Emulator landscape, 12-03: top bar 147, composer 169 with its margin, notice 293.
    private static final int FIXED = 147 + 169;

    private static boolean[] fit(int room, int... strips) {
        boolean[] shown = new boolean[strips.length];
        AssistantFootFit.fit(room, FIXED, strips, shown);
        return shown;
    }

    @Test
    public void withRoomEveryStripShows() {
        assertArrayEquals(new boolean[] {true, true, true}, fit(1800, 200, 293, 40));
    }

    @Test
    public void landscapeWithTheKeyboardUpHidesTheNoticeAndKeepsTheComposer() {
        // Offers gone, the notice in, the answer line gone: 544 px of room.
        assertArrayEquals(new boolean[] {true, false, true}, fit(544, 0, 293, 0));
    }

    @Test
    public void stripsGoInOrderUntilTheRestFits() {
        // Offers go first; the notice and the answer line then fit.
        assertArrayEquals(new boolean[] {false, true, true}, fit(FIXED + 293 + 40, 200, 293, 40));
        // Offers and the notice go; the answer line fits.
        assertArrayEquals(new boolean[] {false, false, true}, fit(FIXED + 40, 200, 293, 40));
        // Nothing but the bar and the composer.
        assertArrayEquals(new boolean[] {false, false, false}, fit(FIXED, 200, 293, 40));
    }

    @Test
    public void aGoneStripCountsAsShownAndTakesNothing() {
        assertArrayEquals(new boolean[] {true, true, true}, fit(FIXED, 0, 0, 0));
    }

    /** A ride's end agrees with the measure: what fits is whole on the way, what does not is gone by then. */
    @Test
    public void aStripFadesAsItsRoomGoesAndOneThatFitsNever() {
        int[] strips = {200, 0, 40};
        int whole = FIXED + 240;
        assertEquals(1f, AssistantFootFit.shown(whole + 500, FIXED, strips, 0, 100f), 0f);
        assertEquals(1f, AssistantFootFit.shown(whole, FIXED, strips, 0, 100f), 0f);
        assertEquals(0.5f, AssistantFootFit.shown(whole - 50, FIXED, strips, 0, 100f), 0.001f);
        assertEquals(0f, AssistantFootFit.shown(whole - 100, FIXED, strips, 0, 100f), 0f);
        assertEquals("the last strip needs no room for the first", 1f,
            AssistantFootFit.shown(whole - 100, FIXED, strips, 2, 100f), 0f);
    }

}
