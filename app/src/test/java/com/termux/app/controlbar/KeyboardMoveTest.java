package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.StackScene;

import org.junit.Test;

/** The keyboard's one move (#490): times, curve, and every reader taking the same keyboard top. */
public class KeyboardMoveTest {

    private static final float EPS = 1e-3f;

    @Test
    public void opensIn300AndClosesIn250OnTheDocksCurve() {
        assertEquals(300L, KeyboardMove.durationMs(true));
        assertEquals(250L, KeyboardMove.durationMs(false));
        assertTrue(KeyboardMove.durationMs(false) < KeyboardMove.durationMs(true));
        assertEquals(PlaceMorph.CURVE, KeyboardMove.CURVE);
        assertEquals(CubicCurve.EMPHASIZED, KeyboardMove.CURVE);
    }

    @Test
    public void aRunFollowsTheCurveAndLandsOnTime() {
        KeyboardMove.Run run = new KeyboardMove.Run(0f);
        run.start(true, 1000L, false);
        assertEquals(300L, run.durationMs());
        assertEquals(0f, run.revealAt(1000L), EPS);
        assertEquals(CubicCurve.EMPHASIZED.at(0.5f), run.revealAt(1150L), EPS);
        assertFalse(run.doneAt(1299L));
        assertTrue(run.doneAt(1300L));
        assertEquals(1f, run.revealAt(1300L), EPS);

        run.start(false, 2000L, false);
        assertEquals(250L, run.durationMs());
        assertEquals(1f - CubicCurve.EMPHASIZED.at(0.4f), run.revealAt(2100L), EPS);
        assertEquals(0f, run.revealAt(2250L), EPS);
    }

    @Test
    public void theRevealNeverGoesBackwardsWhileOpening() {
        KeyboardMove.Run run = new KeyboardMove.Run(0f);
        run.start(true, 0L, false);
        float last = -1f;
        for (long t = 0; t <= 300; t += 4) {
            float reveal = run.revealAt(t);
            assertTrue("t=" + t, reveal >= last - EPS);
            last = reveal;
        }
    }

    @Test
    public void turningRoundMidwayStartsFromWhereItIsDrawn() {
        KeyboardMove.Run run = new KeyboardMove.Run(0f);
        run.start(true, 0L, false);
        float drawn = run.revealAt(120L);
        run.start(false, 120L, false);
        assertEquals(drawn, run.revealAt(120L), EPS);
        // Closing from there takes the closing time for the share of the way left.
        assertEquals(Math.round(250L * drawn), run.durationMs());
    }

    @Test
    public void aSettleFromTheFingerTakesTheShareOfTheMoveLeft() {
        assertEquals(150L, KeyboardMove.durationMs(0.5f, true));
        assertEquals(125L, KeyboardMove.durationMs(0.5f, false));
        assertEquals(0L, KeyboardMove.durationMs(1f, true));
        assertEquals(0L, KeyboardMove.durationMs(0f, false));
    }

    @Test
    public void aJumpLandsAtOnce() {
        KeyboardMove.Run run = new KeyboardMove.Run(0f);
        run.start(true, 0L, true);
        assertTrue(run.doneAt(0L));
        assertEquals(1f, run.revealAt(0L), EPS);
    }

    /** Parity: the dock rides the stack's translation, which is this one number at every reveal. */
    @Test
    public void theDockRidesTheKeyboardTopAtEveryReveal() {
        int keyboardPx = 812;
        for (int i = 0; i <= 100; i++) {
            float reveal = i / 100f;
            assertEquals(StackScene.keyboardTranslationPx(reveal, keyboardPx),
                KeyboardMove.keyboardOffsetPx(reveal, keyboardPx), EPS);
        }
    }

    /** Parity: the windows' room ends on the keyboard's top, from the down rest to the up rest. */
    @Test
    public void theRoomRisesWithTheKeyboardTop() {
        int keyboardPx = 600;
        float down = 1800f;
        float up = down - keyboardPx;
        assertEquals(down, KeyboardMove.roomBottomPx(0f, down, up), EPS);
        assertEquals(up, KeyboardMove.roomBottomPx(1f, down, up), EPS);
        for (int i = 0; i <= 20; i++) {
            float reveal = i / 20f;
            // The room's bottom is the keyboard's top: its up rest plus what the stack is still down by.
            assertEquals(up + KeyboardMove.keyboardOffsetPx(reveal, keyboardPx),
                KeyboardMove.roomBottomPx(reveal, down, up), EPS);
            assertEquals(KeyboardMove.keyboardOffsetPx(reveal, keyboardPx),
                KeyboardMove.riseLeftPx(reveal, down, up), EPS);
        }
    }

    /**
     * Parity: the clip every window's visible bottom takes during the move (strips, slivers and
     * folding windows alike) is the keyboard's top, read from the dock's own offset, at every
     * reveal, both ways; it lands on the rest's room at either end.
     */
    @Test
    public void theWindowsClipEndsOnTheKeyboardTopAtEveryReveal() {
        int travel = 640;
        float down = 1900f;
        float up = down - travel;
        for (int i = 0; i <= 50; i++) {
            float reveal = i / 50f;
            float clip = KeyboardMove.keyboardTopPx(down, travel, KeyboardMove.keyboardOffsetPx(reveal, travel));
            assertEquals(KeyboardMove.roomBottomPx(reveal, down, up), clip, EPS);
        }
        assertEquals(up, KeyboardMove.keyboardTopPx(down, travel, 0f), EPS);
        assertEquals(down, KeyboardMove.keyboardTopPx(down, travel, travel), EPS);
        // Closing runs the same numbers backwards: the clip at each instant is the reveal's.
        KeyboardMove.Run run = new KeyboardMove.Run(1f);
        run.start(false, 0L, false);
        float last = Float.NEGATIVE_INFINITY;
        for (long t = 0; t <= 250; t += 10) {
            float clip = KeyboardMove.keyboardTopPx(down, travel,
                KeyboardMove.keyboardOffsetPx(run.revealAt(t), travel));
            assertTrue("t=" + t, clip >= last - EPS);
            last = clip;
        }
        assertEquals(down, last, EPS);
    }
}
