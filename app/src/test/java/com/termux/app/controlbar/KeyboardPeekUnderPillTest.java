package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The peek card runs down under Android's navigation to the screen's edge (developer 12-04: it
 * floated over the pill as a long pill). One policy answers its rows at rest and on every frame of
 * a pull-up ({@link KeyboardHandle#peekFootDrawnPx}, {@link KeyboardHandle#peekBandFromPx},
 * {@link KeyboardHandle#glassCutPx}): this walks a pull-up a pixel at a time, as
 * {@code ControlBarLayout#ridePeek} asks it, for every keyboard the card stands for and every
 * navigation, and counts the layers of glass on every row from the screen's edge up.
 */
public class KeyboardPeekUnderPillTest {

    private static final int BAND = 32;
    private static final int KEYS = 300;

    /** Kept band (the navigation inset) and the mandatory gesture inset. */
    private static final int[][] INSETS = {
        {40, 60},  // gestures: a thin pill, the mandatory gesture inset above it
        {96, 0},   // three buttons: a tall bar
        {0, 0},    // navigation hidden (immersive)
    };

    /** How the keyboard is drawn on a frame of its pull-up, at {@code share} px still down. */
    private enum Keyboard {
        /** A Docked keyboard drawn to the screen's edge, no foot of its own. */
        EDGE,
        /** A Docked keyboard wearing the band under the pill as its foot (BottomInsets#keyboardFootPx). */
        FOOT,
        /** A capsule standing its gap above the navigation, never under it. */
        CAPSULE,
        /** A Floating keyboard: not in the stack, nothing drawn for the card to ride on. */
        FLOATING;

        float above(float share, int kept, int peekBottom) {
            switch (this) {
                case EDGE: return KEYS - share;
                case FOOT: return KEYS + kept - share;
                case CAPSULE: return capsuleBottom(peekBottom) + KEYS - share;
                default: return -1f;
            }
        }

        float below(float share, int kept, int peekBottom) {
            switch (this) {
                case EDGE: return 0f;
                case FOOT: return kept * share / KEYS;
                case CAPSULE: return capsuleBottom(peekBottom);
                default: return 0f;
            }
        }

        static float capsuleBottom(int peekBottom) {
            return peekBottom + 8f;
        }
    }

    /** One frame of the ride, as ControlBarLayout#ridePeek answers it. */
    private static final class Frame {
        final int peekBottom, peekTop, cut, foot, from;
        final boolean owns;
        final float above, below;

        Frame(int kept, int gesture, float above, float below, boolean rides) {
            peekBottom = KeyboardHandle.peekBottomPx(kept, gesture);
            peekTop = KeyboardHandle.peekTopPx(kept, gesture, BAND);
            float ty = above >= 0f ? KeyboardHandle.peekRideTyPx(above, peekTop) : 0f;
            owns = KeyboardHandle.peekOwnsStrip(true, rides, ty);
            cut = KeyboardHandle.glassCutPx(owns, above, peekBottom, BAND);
            foot = KeyboardHandle.peekFootDrawnPx(rides, above, below, peekBottom);
            from = KeyboardHandle.peekBandFromPx(owns, above, below, foot, peekBottom, peekTop);
            this.above = above;
            this.below = below;
        }

        boolean card(int row) {
            float r = row + 0.5f;
            return r < foot || (owns && r >= from && r < peekTop);
        }

        boolean keyboard(int row) {
            float r = row + 0.5f;
            return above > 0f && r >= Math.max(0f, below) && r < above - cut;
        }

        int layers(int row) {
            return (card(row) ? 1 : 0) + (keyboard(row) ? 1 : 0);
        }
    }

    @Test
    public void theCardRunsFromTheScreensEdgeToTheBarsFloorWhichStaysPut() {
        for (int[] inset : INSETS) {
            int kept = inset[0], gesture = inset[1];
            int floor = Math.max(kept, gesture) + BAND;
            assertEquals("the bar's floor, terminal room and dock lift: as before", floor,
                KeyboardHandle.peekTopPx(kept, gesture, BAND));
            assertEquals("the card from the edge to the floor", floor,
                KeyboardHandle.peekCardHeightPx(kept, gesture, BAND));
        }
    }

    @Test
    public void atRestDownTheCardIsWholeFromTheEdge() {
        for (int[] inset : INSETS) {
            for (Keyboard keyboard : Keyboard.values()) {
                int kept = inset[0], gesture = inset[1];
                int peekBottom = KeyboardHandle.peekBottomPx(kept, gesture);
                Frame rest = new Frame(kept, gesture, keyboard.above(KEYS, kept, peekBottom),
                    keyboard.below(KEYS, kept, peekBottom), true);
                String at = keyboard + " " + kept + "/" + gesture;
                assertTrue(at + ": the card owns the strip", rest.owns);
                assertEquals(at + ": the whole foot", peekBottom, rest.foot);
                for (int row = 0; row < rest.peekTop; row++) {
                    assertTrue(at + ": row " + row + " is the card's", rest.card(row));
                    assertFalse(at + ": row " + row + " has no keyboard glass", rest.keyboard(row));
                }
            }
        }
    }

    @Test
    public void everyFrameOfAPullUpDrawsOneLayerOfGlassOnEveryRow() {
        for (int[] inset : INSETS) {
            for (Keyboard keyboard : Keyboard.values()) {
                int kept = inset[0], gesture = inset[1];
                int peekBottom = KeyboardHandle.peekBottomPx(kept, gesture);
                Frame last = null;
                for (int share = KEYS; share > 0; share--) {
                    Frame f = new Frame(kept, gesture, keyboard.above(share, kept, peekBottom),
                        keyboard.below(share, kept, peekBottom), true);
                    String at = keyboard + " " + kept + "/" + gesture + " share " + share;
                    int top = Math.max(f.peekTop, (int) Math.ceil(Math.max(0f, f.above)));
                    for (int row = 0; row < top; row++) {
                        int layers = f.layers(row);
                        assertTrue(at + ": row " + row + " carries " + layers + " layers", layers <= 1);
                        if (row < f.peekTop && keyboard != Keyboard.CAPSULE) {
                            assertEquals(at + ": row " + row + " is bare", 1, layers);
                        }
                        if (row < peekBottom) {
                            assertEquals(at + ": the band under the pill is never bare", 1, layers);
                        }
                    }
                    if (last != null && last.owns && !f.owns) {
                        // The hand-off: the keyboard's top stands where the card's top stood, so its
                        // handle takes the strip where the card's handle was.
                        assertEquals(at + ": the hand-off moves nothing", f.peekTop, f.above, 1f);
                    }
                    if (last != null && last.owns == f.owns) {
                        // Between two frames a pixel apart the card gives or takes back a row or
                        // two (its band's start and its foot's end each move with the keyboard).
                        int changed = 0;
                        for (int row = 0; row < f.peekTop; row++) {
                            if (last.card(row) != f.card(row)) changed++;
                        }
                        assertTrue(at + ": the card changed " + changed + " rows, a jump", changed <= 2);
                    }
                    last = f;
                }
            }
        }
    }

    @Test
    public void raisedAtRestTheCardDrawsNothingAndTheKeyboardIsUncut() {
        for (int[] inset : INSETS) {
            int kept = inset[0], gesture = inset[1];
            int peekBottom = KeyboardHandle.peekBottomPx(kept, gesture);
            Frame up = new Frame(kept, gesture, Keyboard.FOOT.above(0, kept, peekBottom),
                Keyboard.FOOT.below(0, kept, peekBottom), false);
            assertFalse(up.owns);
            assertEquals("no foot", 0, up.foot);
            assertEquals("the keyboard's glass whole", 0, up.cut);
            for (int row = 0; row < up.above; row++) {
                assertEquals("row " + row + ": the keyboard's own glass, to the edge", 1, up.layers(row));
                assertFalse(up.card(row));
            }
        }
    }

    @Test
    public void theBandStartsAtTheKeyboardsTopHeldToTheFootLine() {
        int peekBottom = 96, peekTop = 128;
        assertEquals("no keyboard drawn: the band meets the foot", 96,
            KeyboardHandle.peekBandFromPx(true, -1f, 0f, 96, peekBottom, peekTop));
        assertEquals("the keyboard's top under the pill", 40,
            KeyboardHandle.peekBandFromPx(true, 40f, 0f, 0, peekBottom, peekTop));
        assertEquals("the keyboard's top in the band: the band whole", 96,
            KeyboardHandle.peekBandFromPx(true, 110f, 0f, 0, peekBottom, peekTop));
        assertEquals("not owning: no band", peekTop,
            KeyboardHandle.peekBandFromPx(false, 110f, 0f, 0, peekBottom, peekTop));
        assertEquals("the foot under the keyboard's drawn bottom", 30,
            KeyboardHandle.peekFootDrawnPx(true, 140f, 30f, peekBottom));
        assertEquals("a capsule above the navigation leaves the foot whole", 96,
            KeyboardHandle.peekFootDrawnPx(true, 300f, 104f, peekBottom));
        assertEquals("not riding: nothing", 0, KeyboardHandle.peekFootDrawnPx(false, -1f, 0f, peekBottom));
    }

    /** Review P2: the foot under the navigation never rounds the top corners further. */
    @Test public void theTopCornersAreTheBandsWithOrWithoutAFoot() {
        float band = 48f;
        float large = 200f;
        float alone = KeyboardHandle.peekTopRadiusPx(large, (int) band, band);
        assertEquals(band / 2f, alone, 0f);
        assertEquals(alone, KeyboardHandle.peekTopRadiusPx(large, (int) band + 72, band), 0f);
        assertEquals(10f, KeyboardHandle.peekTopRadiusPx(10f, (int) band + 72, band), 0f);
        assertEquals(0f, KeyboardHandle.peekTopRadiusPx(10f, 0, band), 0f);
    }
}
