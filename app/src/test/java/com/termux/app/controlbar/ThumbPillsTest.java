package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The thumb switcher's pills around the thumb, kept on screen as a group (mockup C). */
public class ThumbPillsTest {

    /** Pong portrait at 2.625 density, roughly: 1080x2400 px with a 16 dp gutter and the bar's top. */
    private static final float D = 2.625f;
    private static final float GUTTER = 16f * D;
    private static final float W = 1080f;
    private static final float TOP = 40f * D + GUTTER;
    private static final float BAR_TOP = 2150f;

    private static ThumbPills.Layout at(float thumbX, int places, int picked, int windows, int pickedWindow) {
        return ThumbPills.place(GUTTER, TOP, W - GUTTER, BAR_TOP, thumbX, BAR_TOP + 60f, true,
            places, picked, windows, pickedWindow, D);
    }

    private static void inside(ThumbPills.Layout layout) {
        for (ThumbPills.Box box : layout.places) {
            assertTrue("place pill on screen", box.left >= GUTTER - 0.01f && box.right <= W - GUTTER + 0.01f);
            assertTrue(box.top >= TOP - 0.01f);
        }
        for (ThumbPills.Box box : layout.windows) {
            assertTrue("window pill on screen", box.left >= GUTTER - 0.01f && box.right <= W - GUTTER + 0.01f);
        }
    }

    @Test
    public void theJoystickSitsAtTheThumbAndTheColumnAboveIt() {
        ThumbPills.Layout layout = at(540f, 4, 1, 2, 0);
        assertEquals(540f, layout.joyX, 0f);
        assertEquals(BAR_TOP + 60f, layout.joyY, 0f);
        assertEquals(ThumbPills.JOY_R_DP * D, layout.joyR, 1e-3f);
        ThumbPills.Box last = layout.places[layout.places.length - 1];
        assertEquals(layout.joyY - (ThumbPills.JOY_R_DP + ThumbPills.JOY_GAP_DP) * D, last.bottom, 1e-3f);
        for (ThumbPills.Box box : layout.places) assertEquals("centred above the thumb", 540f, box.centerX(), 1e-3f);
    }

    @Test
    public void placesRunTopToBottomAndThePickedOneIsLarger() {
        ThumbPills.Layout layout = at(540f, 4, 1, 0, -1);
        assertEquals(4, layout.places.length);
        assertEquals(0, layout.firstPlace);
        for (int i = 1; i < layout.places.length; i++) {
            assertTrue(layout.places[i].top > layout.places[i - 1].bottom);
        }
        assertEquals(ThumbPills.PICKED_W_DP * D, layout.places[1].width(), 1e-3f);
        assertEquals(ThumbPills.PLACE_W_DP * D, layout.places[0].width(), 1e-3f);
    }

    @Test
    public void theColumnIsShortAndKeepsThePickedPlace() {
        ThumbPills.Layout layout = at(540f, 30, 20, 0, -1);
        assertEquals(ThumbPills.MAX_PLACES, layout.places.length);
        assertTrue(layout.firstPlace <= 20 && 20 < layout.firstPlace + layout.places.length);
        ThumbPills.Layout end = at(540f, 30, 29, 0, -1);
        assertEquals(25, end.firstPlace);
    }

    @Test
    public void windowsStandEitherSideOfThePickedPlaceInMarkOrder() {
        ThumbPills.Layout layout = at(540f, 3, 1, 2, 0);
        ThumbPills.Box picked = layout.places[1];
        assertEquals(2, layout.windows.length);
        assertEquals(1, layout.leftWindows);
        assertTrue(layout.windows[0].right < picked.left);
        assertTrue(layout.windows[1].left > picked.right);
        assertEquals(picked.centerY(), layout.windows[0].centerY(), 1e-3f);
        assertEquals(layout.windows[0].right + ThumbPills.GAP_DP * D, picked.left, 1e-3f);
    }

    @Test
    public void manyWindowsShowTheOnesAroundThePickedOne() {
        ThumbPills.Layout layout = at(540f, 3, 1, 9, 7);
        assertEquals(2 * ThumbPills.MAX_WINDOWS_SIDE, layout.windows.length);
        assertTrue(layout.firstWindow <= 7 && 7 < layout.firstWindow + layout.windows.length);
        assertEquals(5, layout.firstWindow);
    }

    @Test
    public void nearAnEdgeThePillsShiftAsAGroupAndTheJoystickStays() {
        ThumbPills.Layout layout = at(70f, 3, 1, 4, 1);
        inside(layout);
        assertEquals(70f, layout.joyX, 0f);
        assertEquals(GUTTER, layout.bounds.left, 1e-3f);
        ThumbPills.Layout right = at(W - 30f, 3, 1, 4, 1);
        inside(right);
        assertEquals(W - GUTTER, right.bounds.right, 1e-3f);
        // The group keeps its shape: the column is still centred on the picked pill.
        assertEquals(right.places[0].centerX(), right.places[1].centerX(), 1e-3f);
    }

    @Test
    public void aShortRoomShowsFewerPlacesAllOnScreen() {
        // Keyboard up: the button sits higher and the room above it is small.
        float thumbY = TOP + 230f;
        ThumbPills.Layout layout = ThumbPills.place(GUTTER, TOP, W - GUTTER, thumbY, 540f, thumbY, true,
            6, 3, 2, 0, D);
        assertTrue(layout.places.length < 5);
        inside(layout);
    }

    @Test
    public void aNarrowRoomShowsFewerWindows() {
        // The landscape rail's side room, say: 220 dp wide.
        ThumbPills.Layout layout = ThumbPills.place(0f, 0f, 220f * D, 1000f, 110f * D, 900f, true,
            3, 1, 6, 2, D);
        assertEquals(0, layout.windows.length);
        ThumbPills.Layout wider = ThumbPills.place(0f, 0f, 260f * D, 1000f, 130f * D, 900f, true,
            3, 1, 6, 2, D);
        assertEquals(2, wider.windows.length);
    }

    @Test
    public void hitsFindThePillUnderTheFinger() {
        ThumbPills.Layout layout = at(540f, 3, 1, 2, 0);
        ThumbPills.Box place = layout.places[2];
        assertEquals(2, layout.placeAt(place.centerX(), place.centerY()));
        ThumbPills.Box window = layout.windows[1];
        assertEquals(1, layout.windowAt(window.centerX(), window.centerY()));
        assertEquals(-1, layout.placeAt(0f, 0f));
    }

    @Test
    public void withoutAJoystickTheColumnStandsJustAboveTheAnchor() {
        ThumbPills.Layout layout = ThumbPills.place(GUTTER, TOP, W - GUTTER, BAR_TOP, 540f, BAR_TOP, false,
            3, 0, 0, -1, D);
        assertEquals(0f, layout.joyR, 0f);
        assertEquals(BAR_TOP - ThumbPills.ANCHOR_GAP_DP * D,
            layout.places[layout.places.length - 1].bottom, 1e-3f);
    }

    @Test
    public void everyPillStaysInsideTheRoomAndClearOfTheJoystick() {
        float floor = 2000f;
        for (float thumbY : new float[] {2100f, 2242f, 2300f}) {
            for (float thumbX : new float[] {80f, 540f, 1000f}) {
                ThumbPills.Layout layout = ThumbPills.place(GUTTER, TOP, W - GUTTER, floor, thumbX, thumbY,
                    true, 5, 2, 4, 1, D);
                java.util.List<ThumbPills.Box> all = new java.util.ArrayList<>();
                java.util.Collections.addAll(all, layout.places);
                java.util.Collections.addAll(all, layout.windows);
                for (ThumbPills.Box b : all) {
                    assertTrue("inside left", b.left >= GUTTER - 0.01f);
                    assertTrue("inside right", b.right <= W - GUTTER + 0.01f);
                    assertTrue("inside top", b.top >= TOP - 0.01f);
                    assertTrue("above the floor", b.bottom <= floor + 0.01f);
                    float nx = Math.max(b.left, Math.min(layout.joyX, b.right));
                    float ny = Math.max(b.top, Math.min(layout.joyY, b.bottom));
                    float d = (float) Math.hypot(nx - layout.joyX, ny - layout.joyY);
                    assertTrue("clear of the joystick", d >= layout.joyR);
                }
            }
        }
    }

    @Test
    public void theKnobFollowsAFingerInsideTheRing() {
        float[] out = new float[2];
        ThumbPills.knobOffset(10f, -20f, 100f, out);
        assertEquals(10f, out[0], 0f);
        assertEquals(-20f, out[1], 0f);
    }

    @Test
    public void theKnobIsHeldOnTheRingAlongTheFingersWay() {
        float[] out = new float[2];
        ThumbPills.knobOffset(300f, 400f, 100f, out);
        assertEquals(60f, out[0], 0.001f);
        assertEquals(80f, out[1], 0.001f);
        ThumbPills.knobOffset(-500f, 0f, 100f, out);
        assertEquals(-100f, out[0], 0.001f);
        assertEquals(0f, out[1], 0.001f);
    }

    @Test
    public void theKnobAtTheCentreStaysThere() {
        float[] out = {5f, 5f};
        ThumbPills.knobOffset(0f, 0f, 100f, out);
        assertEquals(0f, out[0], 0f);
        assertEquals(0f, out[1], 0f);
    }

    @Test
    public void aFloorTooLowForTheThumbShiftsTheGroupUp() {
        ThumbPills.Layout layout = ThumbPills.place(GUTTER, TOP, W - GUTTER, 1500f, 540f, 2300f, false,
            4, 1, 0, -1, D);
        assertTrue(layout.places[layout.places.length - 1].bottom <= 1500f + 0.01f);
    }
}
