package com.termux.app.tiling.navigation;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Where a pan in navigation mode comes to rest (#433): the window nearest the view's centre. */
public class NavigationSettleTest {

    private static final long NONE = NavigationSettle.NO_WINDOW;

    private static NavigationSettle.Candidate window(int level, long id, float l, float t, float r, float b) {
        return new NavigationSettle.Candidate(level, id, l, t, r, b);
    }

    private static NavigationSettle.Candidate place(int level, float l, float t, float r, float b) {
        return new NavigationSettle.Candidate(level, NONE, l, t, r, b);
    }

    @Test
    public void theWindowUnderTheCentreWins() {
        // Two half columns side by side, the view's centre in the right one.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(1, 10L, 0f, 0f, 490f, 1000f),
            window(1, 11L, 510f, 0f, 1000f, 1000f));
        NavigationSettle.Target target = NavigationSettle.nearest(all, 600f, 500f);
        assertEquals(1, target.level);
        assertEquals(11L, target.windowId);
    }

    @Test
    public void betweenWindowsTheNearerEdgeWins() {
        // The centre falls in the gap, nearer the left column's edge.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(1, 10L, -400f, 0f, 495f, 1000f),
            window(1, 11L, 510f, 0f, 1400f, 1000f));
        assertEquals(10L, NavigationSettle.nearest(all, 500f, 500f).windowId);
    }

    @Test
    public void acrossPlacesTheNearestPlaceWins() {
        // Workspace 1 slid most of the way up: Workspace 2's window holds the centre.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(1, 10L, 0f, -700f, 1000f, 300f),
            window(2, 20L, 0f, 340f, 1000f, 1340f));
        NavigationSettle.Target target = NavigationSettle.nearest(all, 500f, 500f);
        assertEquals(2, target.level);
        assertEquals(20L, target.windowId);
    }

    @Test
    public void besideSlowReleaseIgnoresClippedNeighbourBay() {
        // Workspace 2's viewport is 1000..2000; its own scroll leaves a bay at 450..1050, mostly
        // outside it. Uncut, that bay holds the centre; cut, only 1000..1050 shows, so the
        // Workspace 1 window nearest the centre wins.
        NavigationSettle.Candidate here = window(1, 10L, 0f, 0f, 440f, 1000f);
        NavigationSettle.Candidate stray = window(2, 20L, 450f, 0f, 1050f, 1000f);
        assertEquals(20L, NavigationSettle.nearest(Arrays.asList(here, stray), 500f, 500f).windowId);
        NavigationSettle.Candidate clipped = stray.clippedTo(1000f, 2000f);
        assertEquals(1000f, clipped.left, 0f);
        assertEquals(10L, NavigationSettle.nearest(Arrays.asList(here, clipped), 500f, 500f).windowId);
        assertNull("wholly outside shows nothing", stray.clippedTo(1100f, 2000f));
    }

    @Test
    public void besideVerticalFlickSettlesNearest() {
        // On Home's line (between Home and Workspace 1) a hard vertical flick is no throw Beside.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(1, 10L, -400f, 0f, 560f, 1000f),
            window(2, 20L, 600f, 0f, 1600f, 1000f));
        float density = 2f;
        float flick = NavigationSettle.FLICK_DP_PER_SEC * density;
        float vy = flick * 4f;
        float beside = com.termux.app.tiling.StackAxis.BESIDE.settleCrossVelocity(vy, 0.5f);
        assertEquals(10L, NavigationSettle.settle(all, 500f, 500f, 0f, beside, density).windowId);
        // Below, the same flick still picks along the vertical.
        float below = com.termux.app.tiling.StackAxis.BELOW.settleCrossVelocity(vy, 0.5f);
        assertEquals(vy, below, 0f);
        List<NavigationSettle.Candidate> stack = Arrays.asList(
            window(1, 10L, 0f, -500f, 1000f, 500f),
            window(2, 20L, 0f, 540f, 1000f, 1540f));
        assertEquals(2, NavigationSettle.settle(stack, 500f, 500f, 0f, -vy, density).level);
    }

    @Test
    public void homeHasNoWindowsAndSettlesOnItself() {
        // Home's whole screen is its candidate; Workspace 1 is below most of the screen.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            place(0, 0f, -300f, 1000f, 700f),
            window(1, 10L, 0f, 730f, 1000f, 1700f));
        NavigationSettle.Target target = NavigationSettle.nearest(all, 500f, 500f);
        assertEquals(0, target.level);
        assertEquals(NONE, target.windowId);
    }

    @Test
    public void anEmptyWorkspaceSettlesOnItself() {
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(2, 20L, 0f, -900f, 1000f, 100f),
            place(3, 0f, 130f, 1000f, 1130f));
        NavigationSettle.Target target = NavigationSettle.nearest(all, 500f, 500f);
        assertEquals(3, target.level);
        assertEquals(NONE, target.windowId);
    }

    @Test
    public void twoWindowsHoldingTheCentreGoToTheOneWhoseMiddleIsNearer() {
        // A Float-sized overlap: both rectangles hold the centre.
        List<NavigationSettle.Candidate> all = Arrays.asList(
            window(1, 10L, 0f, 0f, 1000f, 1000f),
            window(1, 11L, 400f, 400f, 640f, 640f));
        assertEquals(11L, NavigationSettle.nearest(all, 530f, 530f).windowId);
    }

    @Test
    public void nothingToSettleOnIsNull() {
        assertNull(NavigationSettle.nearest(Collections.<NavigationSettle.Candidate>emptyList(), 0f, 0f));
        assertNull(NavigationSettle.settle(Collections.<NavigationSettle.Candidate>emptyList(), 0f, 0f,
            0f, -5000f, 2f));
    }

    // Two places 1000 tall over a 1000 by 1000 view, centre (500, 500), density 2: a flick is 800 px/s.
    private static final float DENSITY = 2f;
    private static final float FLICK = NavigationSettle.FLICK_DP_PER_SEC * DENSITY;

    /** Workspace 1 and 2, the view dragged {@code shown} of a place toward 2 (the finger went up). */
    private static List<NavigationSettle.Candidate> placesShowing(float shown) {
        float top = -shown * 1000f;
        return Arrays.asList(
            window(1, 10L, 0f, top, 1000f, top + 1000f),
            window(2, 20L, 0f, top + 1000f, 1000f, top + 2000f));
    }

    @Test
    public void aSlowLiftShortOfHalfwayGoesBack() {
        assertEquals(1, NavigationSettle.settle(placesShowing(0.3f), 500f, 500f, 0f, -(FLICK - 1f), DENSITY).level);
        assertEquals(2, NavigationSettle.settle(placesShowing(0.6f), 500f, 500f, 0f, 0f, DENSITY).level);
    }

    @Test
    public void aFlickShortOfHalfwayMovesOnePlaceTheWayItThrows() {
        // The finger flicked up: the stack follows it, so the place below comes in.
        assertEquals(2, NavigationSettle.settle(placesShowing(0.15f), 500f, 500f, 0f, -FLICK, DENSITY).level);
        // A flick back down from past halfway returns to where the pan began.
        assertEquals(1, NavigationSettle.settle(placesShowing(0.6f), 500f, 500f, 0f, FLICK, DENSITY).level);
    }

    @Test
    public void aFlickPastHalfwayNeverSkipsAPlace() {
        List<NavigationSettle.Candidate> three = Arrays.asList(
            window(1, 10L, 0f, -600f, 1000f, 400f),
            window(2, 20L, 0f, 400f, 1000f, 1400f),
            window(3, 30L, 0f, 1400f, 1000f, 2400f));
        assertEquals(2, NavigationSettle.settle(three, 500f, 500f, 0f, -FLICK * 3f, DENSITY).level);
    }

    @Test
    public void aFlickWithNothingThatWaySettlesOnTheNearest() {
        // At the last place, flicked further down the stack: nothing lies below.
        assertEquals(2, NavigationSettle.settle(placesShowing(1.1f), 500f, 500f, 0f, -FLICK, DENSITY).level);
    }

    @Test
    public void aSidewaysFlickStepsOneWindowAlongTheStrip() {
        // Three columns, the view on the middle one moved 100 px toward the right one.
        List<NavigationSettle.Candidate> strip = Arrays.asList(
            window(1, 10L, -1100f, 0f, -100f, 1000f),
            window(1, 11L, -100f, 0f, 900f, 1000f),
            window(1, 12L, 900f, 0f, 1900f, 1000f));
        assertEquals("slow: the nearest", 11L,
            NavigationSettle.settle(strip, 500f, 500f, -300f, 0f, DENSITY).windowId);
        assertEquals("flicked left: the window to the right comes in", 12L,
            NavigationSettle.settle(strip, 500f, 500f, -FLICK, 10f, DENSITY).windowId);
        assertEquals("flicked back right: the window the pan began on", 11L,
            NavigationSettle.settle(strip, 500f, 500f, FLICK, 0f, DENSITY).windowId);
        assertEquals("flicked right from rest: the window to the left", 10L,
            NavigationSettle.settle(Arrays.asList(
                window(1, 10L, -1000f, 0f, 0f, 1000f),
                window(1, 11L, 0f, 0f, 1000f, 1000f),
                window(1, 12L, 1000f, 0f, 2000f, 1000f)), 480f, 500f, FLICK, 0f, DENSITY).windowId);
    }
}
