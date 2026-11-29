package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Direct and Trackpad touch modes: which pointer events a finger's gestures send. */
public class LinuxTouchPointerTest {

    private static final int DOWN = ILinuxWindows.TOUCH_DOWN;
    private static final int UP = ILinuxWindows.TOUCH_UP;
    private static final int MOVE = ILinuxWindows.TOUCH_MOVE;
    private static final int PDOWN = ILinuxWindows.TOUCH_POINTER_DOWN;
    private static final int PUP = ILinuxWindows.TOUCH_POINTER_UP;

    private final List<String> sent = new ArrayList<>();
    private final LinuxTouchPointer.Sink sink = (action, button, x, y, time) ->
        sent.add(name(action, button) + " " + Math.round(x) + "," + Math.round(y));
    private LinuxTouchPointer p;

    @Before
    public void setUp() {
        p = new LinuxTouchPointer();
        p.configure(10f, 16f);
        p.setBounds(1000f, 800f);
    }

    private static String name(int action, int button) {
        String b = button == ILinuxWindows.BTN_RIGHT ? "right" : "left";
        switch (action) {
            case ILinuxWindows.POINTER_MOTION: return "move";
            case ILinuxWindows.POINTER_BUTTON_DOWN: return "press-" + b;
            case ILinuxWindows.POINTER_BUTTON_UP: return "release-" + b;
            case ILinuxWindows.POINTER_SCROLL_FINGER: return "scroll";
            default: return "other" + action;
        }
    }

    private void one(int action, float x, float y, long t) {
        p.event(action, 0, 1, new float[]{x}, new float[]{y}, t, sink);
    }

    private void two(int action, int index, float x0, float y0, float x1, float y1, long t) {
        p.event(action, index, 2, new float[]{x0, x1}, new float[]{y0, y1}, t, sink);
    }

    private void assertSent(String... expected) {
        assertEquals(Arrays.asList(expected), sent);
        sent.clear();
    }

    // ---- Direct -------------------------------------------------------------------------------

    @Test
    public void directTapClicksWhereTheFingerWent() {
        one(DOWN, 100, 200, 0);
        assertSent("move 100,200");
        one(UP, 101, 201, 80);
        assertSent("press-left 100,200", "release-left 100,200");
    }

    @Test
    public void directSlideDragsFromTheTouchPoint() {
        one(DOWN, 100, 200, 0);
        one(MOVE, 104, 200, 10);
        assertSent("move 100,200");
        one(MOVE, 150, 200, 20);
        assertSent("press-left 100,200", "move 150,200");
        one(MOVE, 180, 210, 30);
        assertSent("move 180,210");
        one(UP, 190, 210, 40);
        assertSent("move 190,210", "release-left 190,210");
    }

    @Test
    public void directHoldPressesAfterTheDelay() {
        one(DOWN, 100, 200, 0);
        one(MOVE, 101, 200, LinuxTouchPointer.PRESS_DELAY_MS);
        assertSent("move 100,200", "press-left 100,200", "move 101,200");
    }

    @Test
    public void directTwoFingersScrollAndPressNothing() {
        one(DOWN, 100, 200, 0);
        two(PDOWN, 1, 100, 200, 200, 200, 30);
        two(MOVE, 0, 100, 195, 200, 195, 40);
        assertSent("move 100,200");
        two(MOVE, 0, 100, 180, 200, 180, 50);
        assertSent("scroll 0,20");
        two(MOVE, 0, 100, 170, 200, 170, 60);
        assertSent("scroll 0,10");
        two(PUP, 1, 100, 170, 200, 170, 70);
        assertSent("scroll 0,0");
        one(UP, 100, 170, 80);
        assertSent();
    }

    @Test
    public void directTwoFingerTapRightClicks() {
        one(DOWN, 100, 200, 0);
        two(PDOWN, 1, 100, 200, 160, 200, 40);
        two(PUP, 1, 100, 200, 160, 200, 120);
        one(UP, 100, 200, 130);
        assertSent("move 100,200", "move 100,200", "press-right 100,200", "release-right 100,200");
    }

    @Test
    public void directSecondFingerDuringADragReleasesAndDoesNotRightClick() {
        one(DOWN, 100, 200, 0);
        one(MOVE, 150, 200, 20);
        sent.clear();
        two(PDOWN, 1, 150, 200, 250, 200, 30);
        assertSent("release-left 150,200");
        two(PUP, 1, 150, 200, 250, 200, 60);
        one(UP, 150, 200, 70);
        assertSent();
    }

    @Test
    public void directCancelReleasesTheButton() {
        one(DOWN, 100, 200, 0);
        one(MOVE, 150, 200, 20);
        sent.clear();
        p.event(ILinuxWindows.TOUCH_CANCEL, 0, 0, new float[1], new float[1], 30, sink);
        assertSent("release-left 150,200");
    }

    // ---- Trackpad -----------------------------------------------------------------------------

    @Test
    public void trackpadStartsMidViewAndMovesByTheFingersMovement() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        assertSent("move 500,400");
        assertTrue(p.pointerShown());
        one(MOVE, 15, 10, 10);
        assertSent();
        // Past the slop: the whole 20 px since the touch, fast enough for gain 1 + 20/16.
        one(MOVE, 30, 10, 20);
        assertSent("move 545,400");
        one(MOVE, 31, 10, 30);
        float g = LinuxTouchPointer.gain(1f, 16f);
        assertSent("move " + Math.round(545 + g) + ",400");
        one(UP, 31, 10, 40);
        assertSent();
    }

    @Test
    public void trackpadPointerStaysInTheView() {
        p.setTrackpad(true);
        one(DOWN, 500, 400, 0);
        one(MOVE, -2000, 400, 10);
        assertSent("move 500,400", "move 0,400");
        assertEquals(0f, p.pointerX(), 0f);
    }

    @Test
    public void trackpadTapClicksAtThePointer() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        one(UP, 12, 10, 100);
        assertSent("move 500,400", "press-left 500,400", "release-left 500,400");
    }

    @Test
    public void trackpadLongTouchDoesNotClick() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        one(UP, 10, 10, LinuxTouchPointer.TAP_MS + 1);
        assertSent("move 500,400");
    }

    @Test
    public void trackpadTapThenSlideDrags() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        one(UP, 10, 10, 50);
        sent.clear();
        one(DOWN, 10, 10, 200);
        assertSent("press-left 500,400");
        one(MOVE, 12, 10, 210);
        assertSent();
        one(MOVE, 30, 10, 220);
        assertSent("move 545,400");
        one(UP, 30, 10, 230);
        assertSent("release-left 545,400");
    }

    @Test
    public void trackpadDoubleTapDoubleClicksAndStopsThere() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        one(UP, 10, 10, 50);
        one(DOWN, 10, 10, 200);
        one(UP, 10, 10, 250);
        assertSent("move 500,400", "press-left 500,400", "release-left 500,400",
            "press-left 500,400", "release-left 500,400");
        one(DOWN, 10, 10, 400);
        one(UP, 10, 10, 450);
        assertSent("press-left 500,400", "release-left 500,400");
    }

    @Test
    public void trackpadTwoFingerTapRightClicksAtThePointer() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        two(PDOWN, 1, 10, 10, 60, 10, 20);
        two(PUP, 1, 10, 10, 60, 10, 100);
        one(UP, 10, 10, 110);
        assertSent("move 500,400", "press-right 500,400", "release-right 500,400");
    }

    @Test
    public void trackpadTwoFingersScrollWithoutMovingThePointer() {
        p.setTrackpad(true);
        one(DOWN, 10, 100, 0);
        two(PDOWN, 1, 10, 100, 60, 100, 20);
        two(MOVE, 0, 10, 130, 60, 130, 40);
        two(UP, 0, 10, 130, 60, 130, 50);
        assertSent("move 500,400", "scroll 0,-30", "scroll 0,0");
        assertEquals(500f, p.pointerX(), 0f);
    }

    @Test
    public void switchingModesHidesThePointerAndDropsTheGesture() {
        p.setTrackpad(true);
        one(DOWN, 10, 10, 0);
        p.setTrackpad(false);
        assertFalse(p.pointerShown());
        one(UP, 10, 10, 50);
        assertSent("move 500,400");
    }

    @Test
    public void gainRisesWithSpeedAndIsCapped() {
        assertEquals(1f, LinuxTouchPointer.gain(0f, 16f), 0f);
        assertEquals(1.5f, LinuxTouchPointer.gain(8f, 16f), 1e-6f);
        assertEquals(1f + LinuxTouchPointer.MAX_EXTRA_GAIN, LinuxTouchPointer.gain(1000f, 16f), 0f);
    }
}
