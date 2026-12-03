package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Random;

public class FaceDirectorTest {

    /** Virtual time. Frames run 16 ms after they are posted; delayed tasks run when due. */
    static final class FakeClock implements FaceClock {
        long now;
        Runnable frame;
        long frameAt;
        final ArrayList<Runnable> tasks = new ArrayList<>();
        final ArrayList<Long> due = new ArrayList<>();

        @Override public long nowMs() { return now; }

        @Override public void postFrame(Runnable r) {
            frame = r;
            frameAt = now + 16;
        }

        @Override public void postDelayed(Runnable r, long delayMs) {
            tasks.add(r);
            due.add(now + delayMs);
        }

        @Override public void cancel(Runnable r) {
            if (frame == r) frame = null;
            int i = tasks.indexOf(r);
            while (i >= 0) {
                tasks.remove(i);
                due.remove(i);
                i = tasks.indexOf(r);
            }
        }

        int pending() { return (frame != null ? 1 : 0) + tasks.size(); }

        void advance(long ms) {
            long end = now + ms;
            while (true) {
                long next = Long.MAX_VALUE;
                int which = -2;
                if (frame != null) { next = frameAt; which = -1; }
                for (int i = 0; i < due.size(); i++) {
                    if (due.get(i) < next) { next = due.get(i); which = i; }
                }
                if (which == -2 || next > end) break;
                now = Math.max(now, next);
                if (which == -1) {
                    Runnable r = frame;
                    frame = null;
                    r.run();
                } else {
                    Runnable r = tasks.remove(which);
                    due.remove(which);
                    r.run();
                }
            }
            now = end;
        }
    }

    /** Counts frames and keeps the last copy. */
    static final class Probe implements FaceDirector.Listener {
        int frames;
        float[] a, w;

        @Override public void onFrame(float[] accent, float[] white) {
            frames++;
            a = accent.clone();
            w = white.clone();
        }
    }

    private final FakeClock clock = new FakeClock();

    private FaceDirector director(long seed) {
        return new FaceDirector(clock, new Random(seed));
    }

    @Test
    public void readyInactiveSchedulesNothing() {
        FaceDirector d = director(1);
        Probe hero = new Probe();
        d.addPageListener(FaceParams.HERO, hero);
        assertEquals(0, clock.pending());
        clock.advance(60_000);
        assertEquals(0, clock.pending());
        assertEquals(1, hero.frames);
    }

    @Test
    public void readyActiveHasOnlyTheIdleTimerAndGoingInactiveClearsIt() {
        FaceDirector d = director(2);
        d.addPageListener(FaceParams.HERO, new Probe());
        d.setActive(true);
        assertEquals(null, clock.frame);
        assertEquals(1, clock.tasks.size());
        d.setActive(false);
        assertEquals(0, clock.pending());
    }

    @Test
    public void loopsAndMorphsStopWhenThePageGoesAway() {
        FaceDirector d = director(3);
        d.addPageListener(FaceParams.HERO, new Probe());
        d.setActive(true);
        d.setState(FaceState.LISTENING);
        assertTrue(clock.frame != null);
        d.setActive(false);
        assertEquals(0, clock.pending());
    }

    @Test
    public void idleGesturesKeepTheReportIntervals() {
        FaceDirector d = director(47017);
        class Event { FaceGesture g; long start; long end; }
        ArrayList<Event> log = new ArrayList<>();
        d.setGestureObserver((g, at) -> {
            Event e = new Event();
            e.g = g;
            e.start = at;
            e.end = at + (long) (g.durationSeconds() * 1000);
            log.add(e);
        });
        d.addPageListener(FaceParams.MINI, new Probe());
        d.setActive(true);
        long activated = clock.now;
        while (log.size() < 1000) clock.advance(10_000);
        int blinks = 0, doubles = 0;
        for (int i = 0; i < log.size(); i++) {
            Event e = log.get(i);
            if (e.g != FaceGesture.GLANCE) {
                blinks++;
                if (e.g == FaceGesture.DOUBLE_BLINK) doubles++;
            }
            long since = i == 0 ? e.start - activated : e.start - log.get(i - 1).end;
            if (i == 0) {
                if (e.g != FaceGesture.GLANCE) assertTrue("first blink " + since, since >= 3500 && since <= 7500);
                continue;
            }
            Event p = log.get(i - 1);
            if ((p.g == FaceGesture.GLANCE) != (e.g == FaceGesture.GLANCE)) {
                assertTrue("glance and blink " + since + " apart", since >= 1500);
            } else if (e.g != FaceGesture.GLANCE) {
                assertTrue("blink interval " + since, since >= 3500 && since <= 7500);
            }
        }
        // A glance comes every 12 to 24 s; a blink between can push it out by the 1.5 s guard.
        long lastGlanceEnd = -1;
        int glances = 0;
        for (Event e : log) {
            if (e.g != FaceGesture.GLANCE) continue;
            glances++;
            if (lastGlanceEnd >= 0) {
                long gap = e.start - lastGlanceEnd;
                assertTrue("glance interval " + gap, gap >= 12_000 && gap <= 24_000 + 1500 + 600);
            }
            lastGlanceEnd = e.end;
        }
        assertTrue("glances " + glances, glances > 50);
        double share = doubles / (double) blinks;
        assertTrue("double blink share " + share, share > .09 && share < .16);
    }

    @Test
    public void stateChangeMidBlinkContinuesFromTheLastBlinkFrame() {
        FaceDirector d = director(5);
        long[] blinkAt = {-1};
        d.setGestureObserver((g, at) -> { if (blinkAt[0] < 0) blinkAt[0] = at; });
        Probe hero = new Probe();
        d.addPageListener(FaceParams.HERO, hero);
        d.setActive(true);
        while (blinkAt[0] < 0) clock.advance(100);
        long target = blinkAt[0] + 400;
        clock.advance(Math.max(0, target - clock.now));
        float[] a = hero.a.clone();
        float[] w = hero.w.clone();
        d.setState(FaceState.THINKING);
        int before = hero.frames;
        clock.advance(17);
        assertTrue(hero.frames > before);
        float worst = 0;
        for (int i = 0; i < a.length; i++) {
            worst = Math.max(worst, Math.abs(hero.a[i] - a[i]));
            worst = Math.max(worst, Math.abs(hero.w[i] - w[i]));
        }
        assertTrue("first morph frame jumped " + worst, worst <= .05f);
    }

    @Test
    public void reducedMotionDrawsOneFramePerStateChange() {
        FaceDirector d = director(6);
        Probe hero = new Probe();
        d.addPageListener(FaceParams.HERO, hero);
        d.setReducedMotion(true);
        d.setActive(true);
        int base = hero.frames;
        d.setState(FaceState.LISTENING);
        assertEquals(base + 1, hero.frames);
        assertEquals(0, clock.pending());
        d.setState(FaceState.THINKING);
        assertEquals(base + 2, hero.frames);
        assertEquals(0, clock.pending());
        clock.advance(60_000);
        assertEquals(base + 2, hero.frames);
    }

    @Test
    public void thinkingStopsSchedulingAtThirtySeconds() {
        FaceDirector d = director(7);
        Probe hero = new Probe();
        d.addPageListener(FaceParams.HERO, hero);
        d.setActive(true);
        d.setState(FaceState.THINKING);
        clock.advance(29_000);
        assertTrue(clock.frame != null);
        clock.advance(2_000);
        assertEquals(0, clock.pending());
        int frames = hero.frames;
        clock.advance(60_000);
        assertEquals(frames, hero.frames);
    }

    @Test
    public void barSeesFramesOnlyWhileARequestRunsAndOneLastWhenItEnds() {
        FaceDirector d = director(8);
        Probe bar = new Probe();
        d.addBarListener(bar);
        d.addPageListener(FaceParams.HERO, new Probe());
        // The page is away (never active).
        assertEquals(1, bar.frames);
        clock.advance(60_000);
        assertEquals(1, bar.frames);
        assertEquals(0, clock.pending());

        d.setState(FaceState.THINKING);
        assertTrue(clock.frame != null);
        float[] prevA = bar.a.clone();
        int moves = 0;
        for (int i = 0; i < 200; i++) {
            int before = bar.frames;
            clock.advance(16);
            if (bar.frames != before) {
                moves++;
                boolean differs = false;
                for (int k = 0; k < prevA.length; k++) differs |= prevA[k] != bar.a[k];
                assertTrue("a delivered frame must be a changed frame", differs);
                prevA = bar.a.clone();
            }
        }
        assertTrue("frames " + moves, moves > 20);

        d.setState(FaceState.ANSWERING);
        clock.advance(2000);
        assertTrue(clock.frame != null);

        int before = bar.frames;
        d.setState(FaceState.READY);
        assertEquals(before + 1, bar.frames);
        for (int i = 0; i < bar.a.length; i++) {
            assertEquals(FaceMark.READY[i], Math.min(1f, bar.a[i] + bar.w[i]), 1e-4f);
        }
        clock.advance(10_000);
        assertEquals(before + 1, bar.frames);
        assertEquals(0, clock.pending());
    }

    @Test
    public void barHoldsAtTheThinkingCapAndStops() {
        FaceDirector d = director(9);
        Probe bar = new Probe();
        d.addBarListener(bar);
        d.setState(FaceState.THINKING);
        clock.advance(29_000);
        assertTrue(clock.frame != null);
        clock.advance(2_000);
        assertEquals(0, clock.pending());
        int frames = bar.frames;
        clock.advance(60_000);
        assertEquals(frames, bar.frames);
        d.setState(FaceState.READY);
        assertEquals(frames + 1, bar.frames);
        assertFalse(clock.frame != null);
    }

    @Test
    public void releaseLeavesNothingPending() {
        FaceDirector d = director(10);
        d.addPageListener(FaceParams.HERO, new Probe());
        d.addBarListener(new Probe());
        d.setActive(true);
        d.setState(FaceState.THINKING);
        d.release();
        assertEquals(0, clock.pending());
    }
}
