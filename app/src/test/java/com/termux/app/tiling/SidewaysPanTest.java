package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A sideways drag Beside: the strip of the place it reaches takes its share, however big the sample. */
public class SidewaysPanTest {

    /** Strips by level: {max, scroll}; negative max for none. */
    private static final class Fake implements SidewaysPan.Strips {
        final float[] max;
        final float[] scroll;

        Fake(float... max) {
            this.max = max;
            this.scroll = new float[max.length];
        }

        @Override public float max(int level) { return level < max.length ? max[level] : -1f; }
        @Override public float scroll(int level) { return scroll[level]; }
        @Override public void scrollTo(int level, float value) { scroll[level] = value; }
    }

    private final SidewaysPan pan = new SidewaysPan();

    @Test public void theStripAtRestTakesTheWholeDragItCanScroll() {
        Fake strips = new Fake(-1f, 300f, 0f);
        pan.run(1f, 0, 2, 1000, 120f, strips);
        assertEquals(120f, strips.scroll[1], 0f);
        assertEquals(1f, pan.position, 0f);
        assertTrue(pan.moved);
    }

    @Test public void aDragThatCrossesIntoAWorkspaceScrollsItsWindowsBeforeTheStackGoesOn() {
        Fake strips = new Fake(-1f, 0f, 300f, 0f);
        // From just before level 2: 100 px to arrive, 300 for its strip, 100 left over.
        pan.run(1.9f, 0, 3, 1000, 500f, strips);
        assertEquals("the entered Workspace scrolls its bays", 300f, strips.scroll[2], 0.01f);
        assertEquals("what its strip cannot take runs on", 2.1f, pan.position, 0.0001f);
    }

    @Test public void theSameDragInSmallSamplesEndsWhereOneBigSampleDoes() {
        Fake one = new Fake(-1f, 0f, 300f, 0f);
        pan.run(1.9f, 0, 3, 1000, 500f, one);
        float big = pan.position;
        Fake many = new Fake(-1f, 0f, 300f, 0f);
        float position = 1.9f;
        for (int i = 0; i < 50; i++) {
            pan.run(position, 0, 3, 1000, 10f, many);
            position = pan.position;
        }
        assertEquals(big, position, 0.0001f);
        assertEquals(one.scroll[2], many.scroll[2], 0.01f);
    }

    @Test public void aBackwardDragEntersTheNextStripFromItsEnd() {
        Fake strips = new Fake(-1f, 200f, 0f);
        strips.scroll[1] = 200f;
        pan.run(1.9f, 0, 2, 1000, -400f, strips);
        // 0.9 places back to level 1 is 900 px away: beyond the drag, so only the stack moves.
        assertEquals(1.5f, pan.position, 0.0001f);
        assertEquals(200f, strips.scroll[1], 0f);
    }

    @Test public void theEndOfTheStackStopsTheDrag() {
        Fake strips = new Fake(-1f, 0f);
        pan.run(1f, 0, 1, 1000, 500f, strips);
        assertFalse(pan.moved);
        assertEquals(1f, pan.position, 0f);
    }

    @Test public void midwayBetweenPlacesTheStackAloneTakesTheDrag() {
        Fake strips = new Fake(-1f, 300f, 300f);
        pan.run(1.5f, 0, 2, 1000, 100f, strips);
        assertEquals(1.6f, pan.position, 0.0001f);
        assertEquals(0f, strips.scroll[1], 0f);
    }
}
