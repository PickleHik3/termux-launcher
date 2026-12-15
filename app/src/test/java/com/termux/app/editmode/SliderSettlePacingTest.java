package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** {@link SliderSettle} with a pacing: live applies per tick, settled waits, under a fake clock. */
public class SliderSettlePacingTest {

    private static final class Clock implements SliderSettle.Timer {
        long now;
        Runnable task;
        long due;

        @Override public long now() { return now; }
        @Override public void postDelayed(@NonNull Runnable t, long delayMs) { task = t; due = now + delayMs; }
        @Override public void remove(@NonNull Runnable t) { if (task == t) task = null; }

        void advance(long ms) {
            now += ms;
            if (task != null && now >= due) {
                Runnable t = task;
                task = null;
                t.run();
            }
        }
    }

    /** Pacing driven by a real {@link SliderPace}, with samples fed by hand. */
    private static final class Fake implements SliderSettle.Pacing {
        final SliderPace pace;
        int applying;
        int dropped;
        int began;
        boolean active;
        Fake(boolean weak) { pace = new SliderPace(weak); }
        @Override public void begin(@NonNull Object owner) { began++; active = true; pace.begin(1); }
        @Override public boolean settled() { return pace.settledNow(1); }
        @Override public void applied() { applying++; }
        @Override public void end() { active = false; }
        @Override public void drop() { active = false; dropped++; }
    }

    private final Clock clock = new Clock();
    private final List<Integer> applied = new ArrayList<>();
    private final Object row = new Object();

    private SliderSettle settle(SliderSettle.Pacing pacing) {
        return new SliderSettle(clock, (owner, value) -> applied.add(value), pacing);
    }

    @Test public void aLiveDragAppliesEveryTickAtOnceAndSkipsAnEqualOne() {
        Fake pacing = new Fake(false);
        SliderSettle settle = settle(pacing);
        settle.begin(row);
        settle.tick(row, 5);
        settle.tick(row, 5);
        settle.tick(row, 6);
        settle.tick(row, 7);
        assertEquals("each new tick wrote with no wait", java.util.Arrays.asList(5, 6, 7), applied);
        assertEquals(3, pacing.applying);
        assertTrue("nothing is waiting on a timer", clock.task == null);
        settle.finish();
        assertEquals("the lift has nothing left to write", 3, applied.size());
        assertTrue("the drag's timing stopped", !pacing.active);
    }

    @Test public void aSettledDragWaitsForThePause() {
        SliderSettle settle = settle(new Fake(true));
        settle.begin(row);
        settle.tick(row, 5);
        settle.tick(row, 6);
        assertTrue(applied.isEmpty());
        clock.advance(SliderSettlePolicy.DELAY_MS);
        assertEquals(java.util.Collections.singletonList(6), applied);
    }

    @Test public void aLiveDragThatFallsMidDragWaitsFromThenOnAndKeepsTheLastValue() {
        Fake pacing = new Fake(false);
        SliderSettle settle = settle(pacing);
        settle.begin(row);
        settle.tick(row, 5);
        pacing.pace.sample(1, SliderPace.STALL_MS);
        settle.tick(row, 6);
        settle.tick(row, 7);
        assertEquals("only the live tick wrote", java.util.Collections.singletonList(5), applied);
        settle.finish();
        assertEquals(java.util.Arrays.asList(5, 7), applied);
    }

    @Test public void restartForgetsWhatTheDragAppliedSoTheSameValueWritesAgainAfterAnUndo() {
        SliderSettle settle = settle(new Fake(false));
        settle.begin(row);
        settle.tick(row, 5);
        settle.restart();
        settle.tick(row, 5);
        assertEquals(java.util.Arrays.asList(5, 5), applied);
    }

    @Test public void cancelEndsThePacingAndAppliesNothing() {
        Fake pacing = new Fake(true);
        SliderSettle settle = settle(pacing);
        settle.begin(row);
        settle.tick(row, 5);
        int before = pacing.dropped;
        settle.cancel();
        clock.advance(1000);
        assertTrue(applied.isEmpty());
        assertTrue("the drag's timing stopped", !pacing.active);
        assertEquals("a dropped drag is not read on", before + 1, pacing.dropped);
    }

    @Test public void anApplyThatWroteNothingIsNotTimed() {
        Fake pacing = new Fake(false);
        SliderSettle settle = new SliderSettle(clock, (owner, value) -> false, pacing);
        settle.begin(row);
        settle.tick(row, 5);
        settle.tick(row, 6);
        settle.finish();
        assertEquals("nothing was written, so no frame is read as its cost", 0, pacing.applying);
    }

    @Test public void liftingEndsTheDragWithoutDroppingIt() {
        Fake pacing = new Fake(false);
        SliderSettle settle = settle(pacing);
        settle.begin(row);
        settle.tick(row, 5);
        int before = pacing.dropped;
        settle.finish();
        assertEquals("the lift keeps its read going", before, pacing.dropped);
    }

    @Test public void withoutAPacingADragAlwaysWaits() {
        SliderSettle settle = new SliderSettle(clock, (owner, value) -> applied.add(value));
        settle.begin(row);
        settle.tick(row, 5);
        assertTrue(applied.isEmpty());
        clock.advance(SliderSettlePolicy.DELAY_MS);
        assertEquals(1, applied.size());
    }
}
