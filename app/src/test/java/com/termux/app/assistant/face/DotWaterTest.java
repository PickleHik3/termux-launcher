package com.termux.app.assistant.face;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** The dots open a window for the terminal and come back: none is lost, none jumps, none stays over the text. */
public class DotWaterTest {
    private static final float D = 2.625f, W = 392 * D, H = 700 * D;

    private final DotSheet.Place down = new DotSheet.Place(), up = new DotSheet.Place(), corner = new DotSheet.Place();
    private final WindowShape window = new WindowShape();
    private DotWater water;

    @Before
    public void setUp() {
        float cell = 7f * D;
        down.set(W / 2, 168 * D, cell);
        up.set(W / 2, 110 * D, cell / 2);
        window.set(14 * D, 66 * D, W - 28 * D, 198 * D, 20 * D);
        corner.set(W - 72 * D, 118 * D, 2.55f * D);
        water = new DotWater(DotSheet.build(W, H, down, up, true), W, H, window.length(), D);
        water.setPlaces(down, window, corner);
        water.settle(false);
    }

    private float fastest() {
        float most = 0f;
        for (int i = 0; i < water.count; i++) {
            most = Math.max(most, (float) Math.hypot(water.x[i] - water.wasX[i], water.y[i] - water.wasY[i]));
        }
        return most / D;
    }

    /** Runs to the end; the largest step any dot took, dp. */
    private float run() {
        float most = 0f;
        while (water.moving()) {
            water.step();
            most = Math.max(most, fastest());
        }
        return most;
    }

    @Test
    public void anOpenWindowHasNoDotOverItButTheSmallFace() {
        water.begin(true);
        float most = run();
        // 20 dp a frame is a dot that crosses the page in a third of a second.
        assertTrue("fastest " + most, most < 20f);
        for (int i = 0; i < water.count; i++) {
            boolean over = window.distance(water.x[i], water.y[i]) < -1.5f * D;
            if (!over || water.melts[i]) continue;
            float fromFace = (float) Math.hypot(water.x[i] - corner.cx, water.y[i] - corner.cy);
            assertTrue("dot " + i, fromFace < 80 * D);
        }
    }

    @Test
    public void theOutlineIsWholeAndEven() {
        water.begin(true);
        run();
        boolean[] seen = new boolean[Math.round(window.length() / (6.1f * D))];
        float[] at = new float[2];
        for (int s = 0; s < seen.length; s++) {
            window.at(s / (float) seen.length, 0f, at);
            for (int i = 0; i < water.count && !seen[s]; i++) {
                seen[s] = Math.hypot(water.x[i] - at[0], water.y[i] - at[1]) < 3.2f * D;
            }
            assertTrue("a gap at " + s + " of " + seen.length, seen[s]);
        }
    }

    /** The keyboard goes: the sheet is twice as wide, and the outline's dots may belong off the page now. */
    private void keyboardGoesDown() {
        water.setPlaces(down, window, corner);
        water.follow();
    }

    private void openOverTheKeyboard() {
        WindowShape low = new WindowShape();
        low.set(window.x, window.y, window.w, 96 * D, window.r);
        water.setPlaces(up, low, corner);
        water.follow();
        water.begin(true);
    }

    /** Runs to the end; the longest way a dot that stood on the page went in one step, dp. */
    private float farthestOnThePage() {
        float most = 0f;
        while (water.moving()) {
            float[] x = water.x.clone(), y = water.y.clone();
            water.step();
            for (int i = 0; i < water.count; i++) {
                if (x[i] < 0f || y[i] < 0f || x[i] > W || y[i] > H) continue;
                most = Math.max(most, (float) Math.hypot(water.x[i] - x[i], water.y[i] - y[i]) / D);
            }
        }
        return most;
    }

    @Test
    public void theOutlineFlowsBackAfterTheKeyboardWentDownUnderIt() {
        openOverTheKeyboard();
        run();
        keyboardGoesDown();
        water.begin(false);
        float most = farthestOnThePage();
        assertTrue("a dot jumped " + most, most < 20f);
    }

    @Test
    public void theOutlineFormsWithoutAJumpWhenTheKeyboardGoesDownMeanwhile() {
        openOverTheKeyboard();
        for (int i = 0; i < 40; i++) water.step();
        keyboardGoesDown();
        float most = farthestOnThePage();
        assertTrue("a dot jumped " + most, most < 20f);
    }

    @Test
    public void aWindowOpenedAgainWhileItClosesDoesNotJump() {
        openOverTheKeyboard();
        run();
        keyboardGoesDown();
        water.begin(false);
        for (int i = 0; i < 60; i++) water.step();
        float[] x = water.x.clone(), y = water.y.clone();
        water.begin(true);
        water.step();
        for (int i = 0; i < water.count; i++) {
            float way = (float) Math.hypot(water.x[i] - x[i], water.y[i] - y[i]) / D;
            boolean seen = water.x[i] > 0f && water.y[i] > 0f && water.x[i] < W && water.y[i] < H;
            assertTrue("dot " + i + " jumped " + way, !seen || way < 20f);
        }
    }

    @Test
    public void everyDotComesBackToItsPlace() {
        water.begin(true);
        run();
        water.begin(false);
        run();
        for (int i = 0; i < water.count; i++) {
            assertEquals(water.homeX[i], water.x[i], 0f);
            assertEquals(water.homeY[i], water.y[i], 0f);
            assertEquals(0f, water.look[i], 0f);
        }
    }

    /** At the end every dot is put exactly where it belongs: it was all but there. */
    @Test
    public void theEndIsNoJump() {
        for (boolean opens : new boolean[] {true, false}) {
            water.begin(opens);
            float[] x = water.x.clone(), y = water.y.clone();
            while (water.moving()) {
                System.arraycopy(water.x, 0, x, 0, x.length);
                System.arraycopy(water.y, 0, y, 0, y.length);
                water.step();
            }
            for (int i = 0; i < water.count; i++) {
                assertEquals("dot " + i, 0f, (float) Math.hypot(water.x[i] - x[i], water.y[i] - y[i]) / D, .6f);
            }
        }
    }

    @Test
    public void closedHalfWayItTurnsBackFromWhereItIs() {
        water.begin(true);
        for (int i = 0; i < 50; i++) water.step();
        float[] x = water.x.clone();
        water.begin(false);
        water.step();
        for (int i = 0; i < water.count; i++) assertEquals(x[i], water.x[i], 20f * D);
        run();
        assertEquals(water.homeX[10], water.x[10], 0f);
    }

    @Test
    public void theTerminalShowsOnlyWhereTheWaterOpened() {
        byte[] mask = new byte[DotWater.MASK_W * DotWater.MASK_H];
        water.begin(true);
        water.step();
        water.mask(mask);
        for (byte b : mask) assertEquals(0, b);
        for (int i = 0; i < 180; i++) water.step();
        water.mask(mask);
        for (byte b : mask) assertEquals((byte) 255, b);
        water.begin(false);
        run();
        water.mask(mask);
        for (byte b : mask) assertEquals(0, b);
    }

    @Test
    public void theOutlinesPointsGoOnceRound() {
        float[] a = new float[2], b = new float[2];
        for (int i = 0; i < 400; i++) {
            window.at(i / 400f, 0f, a);
            window.at((i + 1) / 400f, 0f, b);
            assertEquals("on it", 0f, window.distance(a[0], a[1]), .02f * D);
            assertEquals("even", window.length() / 400f, (float) Math.hypot(a[0] - b[0], a[1] - b[1]), .06f * D);
        }
        window.at(.3f, 9f * D, a);
        assertEquals(9f * D, window.distance(a[0], a[1]), .02f * D);
    }
}
