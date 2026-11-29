package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class TrackpadGestureTest {

    private static final class Log implements TrackpadGesture.Sink {
        final List<String> events = new ArrayList<>();
        boolean takeHold;

        @Override public void moved(float x, float y, long time) {
            events.add("move " + Math.round(x) + "," + Math.round(y));
        }

        @Override public void button(int button, boolean down, long time) {
            events.add((down ? "down " : "up ") + button);
        }

        @Override public void scroll(float dx, float dy, long time) {
            events.add("scroll " + Math.round(dx) + "," + Math.round(dy));
        }

        @Override public boolean hold(float x, float y, long time) {
            events.add("hold");
            return takeHold;
        }

        @Override public void holdEnded(boolean drop, long time) {
            events.add(drop ? "drop" : "cancel");
        }

        @NonNull String last() {
            return events.get(events.size() - 1);
        }
    }

    private TrackpadGesture g;
    private Log log;

    @Before
    public void setUp() {
        g = new TrackpadGesture();
        g.configure(8f, 16f);
        g.setArea(0f, 0f, 1000f, 800f);
        log = new Log();
    }

    private void one(int action, float x, float y, long t) {
        g.event(action, 1, x, y, 0f, 0f, t, log);
    }

    private void two(int action, float x0, float y0, float x1, float y1, long t) {
        g.event(action, 2, x0, y0, x1, y1, t, log);
    }

    @Test
    public void startsInTheMiddleOfTheArea() {
        assertEquals(500f, g.x(), 0f);
        assertEquals(400f, g.y(), 0f);
    }

    @Test
    public void aTapClicksLeftWhereTheCursorIs() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        one(TrackpadGesture.UP, 10f, 10f, 100L);
        assertEquals(java.util.Arrays.asList("down 1", "up 1"), log.events);
        assertTrue(g.idle());
    }

    @Test
    public void aSlowFingerMovesTheCursorRelativelyNotToTheFinger() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        one(TrackpadGesture.MOVE, 20f, 10f, 10L);
        // 10 px past the start, gain 1 + 10/16.
        assertEquals(500f + 10f * (1f + 10f / 16f), g.x(), 0.01f);
        assertEquals(400f, g.y(), 0f);
        one(TrackpadGesture.UP, 20f, 10f, 400L);
        assertFalse(log.events.contains("down 1"));
    }

    @Test
    public void accelerationIsCappedAsLinuxTouchPointersIs() {
        assertEquals(1f, TrackpadGesture.gain(0f, 16f), 0f);
        assertEquals(2.5f, TrackpadGesture.gain(1000f, 16f), 0f);
    }

    @Test
    public void theCursorStaysInsideTheArea() {
        one(TrackpadGesture.DOWN, 0f, 0f, 0L);
        one(TrackpadGesture.MOVE, 5000f, 5000f, 10L);
        assertEquals(999f, g.x(), 0f);
        assertEquals(799f, g.y(), 0f);
    }

    @Test
    public void aShrinkingAreaPullsTheCursorBackInside() {
        assertTrue(g.setArea(0f, 0f, 1000f, 300f));
        assertEquals(299f, g.y(), 0f);
        assertFalse(g.setArea(0f, 0f, 1000f, 300f));
    }

    @Test
    public void tapThenDragHoldsTheLeftButton() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        one(TrackpadGesture.UP, 10f, 10f, 100L);
        one(TrackpadGesture.DOWN, 10f, 10f, 250L);
        assertEquals("down 1", log.last());
        assertTrue(g.pressed());
        one(TrackpadGesture.MOVE, 40f, 10f, 260L);
        assertTrue(log.last().startsWith("move"));
        one(TrackpadGesture.UP, 40f, 10f, 400L);
        assertEquals("up 1", log.last());
    }

    @Test
    public void aLateSecondTouchIsNotADrag() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        one(TrackpadGesture.UP, 10f, 10f, 100L);
        one(TrackpadGesture.DOWN, 10f, 10f, 100L + TrackpadGesture.DOUBLE_TAP_MS + 1L);
        assertFalse(g.pressed());
    }

    @Test
    public void twoFingersTappedTogetherRightClick() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        two(TrackpadGesture.POINTER_DOWN, 10f, 10f, 60f, 10f, 20L);
        two(TrackpadGesture.POINTER_UP, 10f, 10f, 60f, 10f, 120L);
        assertEquals(java.util.Arrays.asList("down 2", "up 2"), log.events);
    }

    @Test
    public void aRestingFingerWithASecondTapMiddleClicks() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        two(TrackpadGesture.POINTER_DOWN, 10f, 10f, 60f, 10f, 600L);
        two(TrackpadGesture.POINTER_UP, 10f, 10f, 60f, 10f, 700L);
        assertEquals(java.util.Arrays.asList("down 3", "up 3"), log.events);
    }

    @Test
    public void twoFingersScrollAndEndTheScroll() {
        one(TrackpadGesture.DOWN, 10f, 100f, 0L);
        two(TrackpadGesture.POINTER_DOWN, 10f, 100f, 60f, 100f, 10L);
        two(TrackpadGesture.MOVE, 10f, 80f, 60f, 80f, 20L);
        assertEquals("scroll 0,20", log.last());
        two(TrackpadGesture.POINTER_UP, 10f, 80f, 60f, 80f, 30L);
        assertEquals("scroll 0,0", log.last());
        one(TrackpadGesture.UP, 10f, 80f, 40L);
        assertFalse(log.events.contains("down 1"));
    }

    @Test
    public void aTakenHoldCarriesAndDropsOnLift() {
        log.takeHold = true;
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        assertEquals(TrackpadGesture.HOLD_MS, g.holdAt());
        g.holdDue(TrackpadGesture.HOLD_MS, log);
        assertTrue(g.holding());
        one(TrackpadGesture.MOVE, 60f, 10f, 500L);
        assertTrue(log.last().startsWith("move"));
        one(TrackpadGesture.UP, 60f, 10f, 600L);
        assertEquals("drop", log.last());
        assertFalse(log.events.contains("down 1"));
    }

    @Test
    public void aCancelledHoldPutsTheWindowBack() {
        log.takeHold = true;
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        g.holdDue(500L, log);
        one(TrackpadGesture.CANCEL, 10f, 10f, 600L);
        assertEquals("cancel", log.last());
    }

    @Test
    public void aRefusedHoldIsNeitherACarryNorATap() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        g.holdDue(500L, log);
        assertFalse(g.holding());
        one(TrackpadGesture.UP, 10f, 10f, 600L);
        assertEquals(java.util.Arrays.asList("hold"), log.events);
    }

    @Test
    public void aMovedFingerOffersNoHold() {
        one(TrackpadGesture.DOWN, 10f, 10f, 0L);
        one(TrackpadGesture.MOVE, 40f, 10f, 100L);
        g.holdDue(500L, log);
        assertFalse(log.events.contains("hold"));
    }
}
