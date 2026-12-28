package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.KeyboardScene;

import org.junit.Test;

/** The keyboard's one move (#490): times, curve, and every reader taking the same keyboard top. */
public class KeyboardMoveTest {

    private static final float EPS = 1e-3f;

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
            assertEquals(KeyboardScene.keyboardTranslationPx(reveal, keyboardPx),
                KeyboardMove.keyboardOffsetPx(reveal, keyboardPx), EPS);
        }
    }

    /**
     * Emulator, 2026-12-24: the keyboard travelled 610 px, the Dock's top 568, and the panes, on the
     * keyboard's share of the way, stood up to 39 px over the Dock: bare wallpaper showed between them.
     * The panes' bottom is the Dock's top at every reveal, also where the two go equally far.
     */
    @Test
    public void thePanesEndOnTheDocksTopAtEveryReveal() {
        int screen = 2400;
        int bar = 250;
        int keyboard = 610;
        int stackUp = 675;
        for (int downRest : new int[] {107, 65, 20}) {
            float down = screen - ControlBarPlacement.bottomAbovePx(downRest,
                ControlBarPlacement.drawnStackPx(stackUp, keyboard), 0) - bar;
            float up = screen - ControlBarPlacement.bottomAbovePx(downRest,
                ControlBarPlacement.drawnStackPx(stackUp, 0f), 0) - bar;
            for (int i = 0; i <= 50; i++) {
                float offset = KeyboardMove.keyboardOffsetPx(i / 50f, keyboard);
                float dockTop = screen - ControlBarPlacement.bottomAbovePx(downRest,
                    ControlBarPlacement.drawnStackPx(stackUp, offset), 0) - bar;
                assertEquals("at " + i, dockTop, KeyboardMove.roomBottomPx(down, down - up, offset, keyboard), 0.01f);
                float share = KeyboardMove.panesShare(true, offset, down - up, keyboard);
                assertEquals("the panes at " + i, dockTop, down - (down - up) * share, 0.01f);
                assertEquals(1f - share, KeyboardMove.panesShare(false, offset, down - up, keyboard), EPS);
            }
        }
    }
}
