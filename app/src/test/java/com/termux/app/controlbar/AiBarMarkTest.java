package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.assistant.face.FaceClock;
import com.termux.app.assistant.face.FaceDirector;
import com.termux.app.assistant.face.FaceMark;
import com.termux.app.assistant.face.FaceState;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Random;

public class AiBarMarkTest {

    /** Virtual time: a frame runs 16 ms after it is posted, a delayed task when due. */
    private static final class Clock implements FaceClock {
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

    private final Clock clock = new Clock();
    private final FaceDirector director = new FaceDirector(clock, new Random(3));
    private FaceDirector live = director;
    private int invalidates;
    private int updateRequests;
    private final AiBarMark mark = new AiBarMark(() -> invalidates++, () -> updateRequests++);

    private void show() {
        mark.source(new ControlBar.AiPage() {
            @Override public boolean on() { return true; }
            @Override public boolean front() { return false; }
            @Override public void show() { }
            @Override public FaceDirector face() { return live; }
        });
        mark.attached(true);
        mark.rows(ControlBarRows.of(ControlBarFront.home(2, 0, true, false)));
    }

    @Test
    public void followsTheFaceOnlyWhileTheAiPipIsShown() {
        show();
        assertSame(director, mark.director());
        mark.rows(ControlBarRows.of(ControlBarFront.home(2, 0)));
        assertNull(mark.director());
        mark.rows(ControlBarRows.of(ControlBarFront.home(2, 0, true, false)));
        assertSame(director, mark.director());
        mark.attached(false);
        assertNull(mark.director());
    }

    @Test
    public void atRestItSchedulesNothingAndHoldsTheReadyFace() {
        show();
        int first = invalidates;
        assertEquals(0, clock.pending());
        clock.advance(120_000);
        assertEquals(0, clock.pending());
        assertEquals(first, invalidates);
        assertTrue(java.util.Arrays.equals(FaceMark.READY, mark.frame()));
    }

    @Test
    public void duringARequestItRedrawsWhenTheFrameChangesAndStopsWhenItEnds() {
        show();
        int rest = invalidates;
        director.setState(FaceState.THINKING);
        clock.advance(2_000);
        int running = invalidates;
        assertTrue(running > rest);
        // No more redraws than the 16 ms ticks that ran.
        assertTrue(running - rest <= 2_000 / 16 + 1);
        director.setState(FaceState.READY);
        clock.advance(3_000);
        int ended = invalidates;
        clock.advance(60_000);
        assertEquals(ended, invalidates);
        assertEquals(0, clock.pending());
    }

    @Test
    public void atTheThinkingCapItDrawsOnceMoreAndStops() {
        show();
        director.setState(FaceState.THINKING);
        clock.advance(FaceDirector.THINKING_CAP_MS + 2_000);
        int held = invalidates;
        clock.advance(60_000);
        assertEquals(held, invalidates);
        assertEquals(0, clock.pending());
    }

    @Test
    public void whenThePageIsDestroyedItLetsGoOfTheDirector() {
        show();
        director.release();
        live = null;
        // A draw sees the director gone and asks for an update; the update drops it.
        mark.frame();
        assertEquals(1, updateRequests);
        mark.frame();
        assertEquals(1, updateRequests);
        mark.update();
        assertNull(mark.director());
        assertTrue(java.util.Arrays.equals(FaceMark.READY, mark.frame()));
        int before = invalidates;
        director.setState(FaceState.THINKING);
        clock.advance(2_000);
        assertEquals(before, invalidates);
    }
}
