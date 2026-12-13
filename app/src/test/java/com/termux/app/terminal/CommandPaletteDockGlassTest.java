package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.RectF;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * A palette beside a rail wears the Dock's glass (the developer, 2026-12-13: "it's an extension of
 * the Dock"); the glass's bounds move only as a motion starts and ends, never each frame.
 */
@RunWith(RobolectricTestRunner.class)
public class CommandPaletteDockGlassTest {

    private final RectF rest = new RectF(40f, 900f, 1040f, 1500f);
    private final RectF seed = new RectF(400f, 1700f, 680f, 1780f);

    private static RectF lerp(RectF a, RectF b, float p) {
        return new RectF(a.left + (b.left - a.left) * p, a.top + (b.top - a.top) * p,
            a.right + (b.right - a.right) * p, a.bottom + (b.bottom - a.bottom) * p);
    }

    @Test
    public void anOpeningMovesTheGlassOnceAtItsStartAndOnceAsItSettles() {
        RectF held = new RectF();
        int moves = 0;
        for (int i = 0; i <= 20; i++) {
            if (CommandPaletteDockGlass.place(held, lerp(seed, rest, i / 20f), rest, seed, false)) moves++;
        }
        assertEquals("only the first frame placed it", 1, moves);
        assertTrue("every frame of the way stood inside it", held.contains(seed) && held.contains(rest));
        assertTrue(CommandPaletteDockGlass.place(held, rest, rest, seed, true));
        assertEquals("at rest it is the resting frame", rest, held);
        assertFalse("and stays", CommandPaletteDockGlass.place(held, rest, rest, seed, true));
    }

    @Test
    public void aShorterListHoldsTheTallerFrameUntilItSettles() {
        RectF held = new RectF(rest);
        RectF shorter = new RectF(40f, 1200f, 1040f, 1500f);
        RectF union = new RectF(rest);
        union.union(seed);
        assertTrue(CommandPaletteDockGlass.place(held, rest, shorter, seed, false));
        assertEquals("the old frame, the new one and the seed", union, held);
        assertTrue(CommandPaletteDockGlass.place(held, shorter, shorter, seed, true));
        assertEquals(shorter, held);
    }

    @Test
    public void aSpringsFractionOfAPixelDoesNotMoveIt() {
        RectF held = new RectF();
        CommandPaletteDockGlass.place(held, rest, rest, seed, false);
        assertFalse(CommandPaletteDockGlass.place(held, new RectF(39.6f, 899.7f, 1040.3f, 1500f),
            rest, seed, false));
    }

    /** Review P1: a close shrinks toward the seed, outside the resting box; it moves the glass once. */
    @Test
    public void aClosingMovesTheGlassAtMostOnce() {
        RectF held = new RectF(rest);
        int moves = 0;
        for (int i = 0; i <= 20; i++) {
            if (CommandPaletteDockGlass.place(held, lerp(rest, seed, i / 20f), rest, seed, false)) moves++;
        }
        assertTrue("moved " + moves + " times", moves <= 1);
    }
}
