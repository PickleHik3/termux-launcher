package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.KeyboardMove;
import com.termux.app.controlbar.KeyboardMoveChannel;

import org.junit.Test;

/**
 * The drawer's search keyboard moves as the keyboard moves everywhere else (#490): its reveal
 * channel is the keyboard's one move, frame for frame, and the band it slides stands where the
 * activity's travel would put the keyboard's top at the same reveal.
 */
public class AppDrawerKeyboardMoveParityTest {

    private static final float FRAME_S = 0.004f;
    private static final long FRAME_MS = 4L;

    /** The channel ticked frame by frame lands on the timed move's reveal at every frame. */
    private static void assertParity(float from, boolean open) {
        KeyboardMoveChannel channel = new KeyboardMoveChannel(from);
        channel.target = open ? 1f : 0f;
        KeyboardMove.Run run = new KeyboardMove.Run(from);
        run.start(open, 0L, false);
        long now = 0L;
        boolean moving = true;
        while (moving) {
            moving = channel.tick(false, FRAME_S);
            now += FRAME_MS;
            assertEquals("from " + from + " at " + now + " ms", run.revealAt(now), channel.value, 1e-4f);
        }
        assertEquals(open ? 1f : 0f, channel.value, 0f);
        assertTrue("took " + now + " ms for " + run.durationMs(), now >= run.durationMs()
            && now < run.durationMs() + FRAME_MS * 2);
    }

    @Test
    public void opensAndClosesOnTheKeyboardsOwnCurveAndTime() {
        assertParity(0f, true);
        assertParity(1f, false);
        assertEquals(KeyboardMove.OPEN_MS, KeyboardMove.durationMs(0f, true));
        assertEquals(KeyboardMove.CLOSE_MS, KeyboardMove.durationMs(1f, false));
    }

    @Test
    public void aMoveFromTheMiddleKeepsThePace() {
        assertParity(0.4f, true);
        assertParity(0.4f, false);
    }

    @Test
    public void turnedRoundItStartsFromWhereItIsDrawn() {
        KeyboardMoveChannel channel = new KeyboardMoveChannel(0f);
        channel.target = 1f;
        for (int i = 0; i < 20; i++) channel.tick(false, FRAME_S);
        float drawn = channel.value;
        assertTrue(drawn > 0f && drawn < 1f);
        channel.target = 0f;
        channel.tick(false, 0f);
        assertEquals("no jump on the turn", drawn, channel.value, 1e-6f);
    }

    @Test
    public void aValueSetFromOutsideIsWhereTheNextMoveStarts() {
        // A scroll holding the keyboard part-way writes value and target alike: it stands there.
        KeyboardMoveChannel channel = new KeyboardMoveChannel(1f);
        channel.value = 0.6f;
        channel.target = 0.6f;
        assertFalse(channel.tick(false, FRAME_S));
        assertEquals(0.6f, channel.value, 0f);
        // Let go short of the dismissal: back up from 0.6 over the share of the way left.
        channel.target = 1f;
        assertTrue(channel.tick(false, FRAME_S));
        assertTrue(channel.value > 0.6f);
    }

    @Test
    public void reducedMotionLandsAtOnce() {
        KeyboardMoveChannel channel = new KeyboardMoveChannel(0f);
        channel.target = 1f;
        assertFalse(channel.tick(true, FRAME_S));
        assertEquals(1f, channel.value, 0f);
    }

    /**
     * The band the drawer slides and the stack the activity's travel slides stand at one height
     * for one reveal: a keyboard {@code keys} tall resting on the screen's bottom.
     */
    @Test
    public void theBandStandsWhereTheTravelPutsTheKeyboard() {
        float hostHeight = 2400f;
        int keys = 654;
        float restTop = hostHeight - keys;
        for (float reveal = 0f; reveal <= 1f; reveal += 0.125f) {
            assertEquals(KeyboardMove.keyboardOffsetPx(reveal, keys),
                AppDrawerKeyboardSeparation.keyboardSlidePx(hostHeight, restTop, reveal), 1e-3f);
        }
    }

    @Test
    public void droppedFramesStayOnTheTimedMove() {
        for (boolean open : new boolean[] {true, false}) {
            KeyboardMoveChannel channel = new KeyboardMoveChannel(open ? 0f : 1f);
            channel.target = open ? 1f : 0f;
            KeyboardMove.Run run = new KeyboardMove.Run(open ? 0f : 1f);
            long startMs = 5_000L;
            run.start(open, startMs, false);
            // Frames 100 ms apart, well past the spring loop's 33 ms cap.
            channel.tickAt(false, startMs * 1_000_000L);
            for (long t = startMs + 100L; t < startMs + 500L; t += 100L) {
                channel.tickAt(false, t * 1_000_000L);
                assertEquals(run.revealAt(t), channel.value, 1e-4f);
            }
        }
    }
}
