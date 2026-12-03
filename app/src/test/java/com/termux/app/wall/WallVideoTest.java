package com.termux.app.wall;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The framing-to-transform maths of a video wallpaper: the home view in the frame from the
 * framing record, the window the pages' pan moves it to, and the rectangle the video program
 * samples. Zero pan is the home view exactly, and a pan of the reach lands on the end of the
 * picture the framing kept.
 */
public class WallVideoTest {

    private static final float EPS = 1e-4f;
    private static final int SW = 1080;
    private static final int SH = 2400;

    /** A 1920 x 1080 frame framed with the standard reach to the right, as Apply would store it. */
    private static float[] framedHome() {
        WallFraming f = new WallFraming();
        f.reset(1920, 1080, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, true);
        f.dragBy(200f, 0f);
        int[] size = new int[2];
        int[] home = new int[4];
        float[] source = new float[4];
        f.storedSizeInto(size);
        f.storedHomeInto(home);
        f.sourceInto(source);
        int[] sourceInt = new int[4];
        for (int i = 0; i < 4; i++) sourceInt[i] = Math.round(source[i]);
        float[] out = new float[4];
        assertTrue(WallVideo.homeFractionsInto(size[0], size[1], home, 1920, 1080, sourceInt, out));
        return out;
    }

    @Test
    public void theHomeViewIsTheFramedPartOfTheFrameAsFractions() {
        WallFraming f = new WallFraming();
        f.reset(1920, 1080, SW, SH, 0f, WallCanvas.STANDARD_REACH_RIGHT, true);
        f.dragBy(200f, 0f);
        float[] home = framedHome();
        assertEquals(f.homeLeft() / 1920f, home[WallCanvas.LEFT], 2e-3f);
        assertEquals(0f, home[WallCanvas.TOP], EPS);
        assertEquals((f.homeLeft() + SW * f.unit()) / 1920f, home[WallCanvas.RIGHT], 2e-3f);
        assertEquals(1f, home[WallCanvas.BOTTOM], 2e-3f);
    }

    @Test
    public void aRecordThatDoesNotSayWhereTheStillCameFromGivesNoHomeView() {
        assertFalse(WallVideo.homeFractionsInto(1080, 2400, new int[] {0, 0, 1080, 2400}, 1920, 1080,
            null, new float[4]));
    }

    @Test
    public void zeroPanIsTheHomeViewExactly() {
        float[] home = framedHome();
        float[] window = new float[4];
        WallVideo.windowInto(home, 0f, 0f, window);
        assertArrayEquals(home, window, EPS);
    }

    @Test
    public void theWindowMovesByTheHomeViewsWidthPerScreenOfPan() {
        float[] home = {0.2f, 0f, 0.4f, 1f};
        float[] window = new float[4];
        WallVideo.windowInto(home, 0.5f, 0f, window);
        assertArrayEquals(new float[] {0.3f, 0f, 0.5f, 1f}, window, EPS);
        WallVideo.windowInto(home, -0.25f, 0f, window);
        assertArrayEquals(new float[] {0.15f, 0f, 0.35f, 1f}, window, EPS);
    }

    @Test
    public void theReachPansExactlyToTheEndOfTheKeptPart() {
        // Framed with the standard reach to the right: the last page's pan is that many screens.
        float[] home = framedHome();
        float reachScreens = WallCanvas.STANDARD_REACH_RIGHT;
        float[] window = new float[4];
        WallVideo.windowInto(home, reachScreens, 0f, window);
        assertTrue(window[WallCanvas.RIGHT] <= 1f + EPS);
        assertEquals(home[WallCanvas.RIGHT] + reachScreens * (home[WallCanvas.RIGHT]
            - home[WallCanvas.LEFT]), window[WallCanvas.RIGHT], 5e-3f);
    }

    @Test
    public void theStacksPanMovesTheWindowDownByTheHomeViewsHeightPerScreen() {
        float[] home = {0.2f, 0.1f, 0.4f, 0.8f};
        float[] window = new float[4];
        WallVideo.windowInto(home, 0f, 0.125f, window);
        assertArrayEquals(new float[] {0.2f, 0.1875f, 0.4f, 0.8875f}, window, EPS);
        WallVideo.windowInto(home, 0f, 5f, window);
        assertArrayEquals("held inside the frame", new float[] {0.2f, 0.3f, 0.4f, 1f}, window, EPS);
    }

    @Test
    public void thePanNeverLeavesTheFrame() {
        float[] home = {0.7f, 0f, 0.9f, 1f};
        float[] window = new float[4];
        WallVideo.windowInto(home, 5f, 0f, window);
        assertArrayEquals(new float[] {0.8f, 0f, 1f, 1f}, window, EPS);
        WallVideo.windowInto(home, -9f, 0f, window);
        assertArrayEquals(new float[] {0f, 0f, 0.2f, 1f}, window, EPS);
        WallVideo.windowInto(home, Float.NaN, 0f, window);
        assertArrayEquals(home, window, EPS);
    }

    @Test
    public void aVideoWithNoReachStaysStill() {
        // The pan rule gives 0 with no reach on either side, whatever the row does.
        float[] home = {0.3f, 0f, 0.5f, 1f};
        float[] window = new float[4];
        float pan = WallCanvas.anchoredPanPx(2.5f, 5, 0, 0, 0) / SW;
        WallVideo.windowInto(home, pan, 0f, window);
        assertArrayEquals(home, window, EPS);
    }

    @Test
    public void theUvRectFlipsToABottomLeftOrigin() {
        float[] uv = new float[4];
        WallVideo.uvRectInto(new float[] {0.25f, 0.1f, 0.75f, 0.9f}, uv);
        assertArrayEquals(new float[] {0.25f, 0.1f, 0.75f, 0.9f}, uv, EPS);
        WallVideo.uvRectInto(new float[] {0.25f, 0f, 0.75f, 0.5f}, uv);
        assertArrayEquals(new float[] {0.25f, 0.5f, 0.75f, 1f}, uv, EPS);
    }

    @Test
    public void aLandscapeTargetKeepsTheCentreCover() {
        float[] window = {0.3f, 0f, 0.5f, 1f}; // 1920 x 1080: 384 x 1080, portrait
        assertTrue(WallVideo.fitsTarget(window, 1920, 1080, 1080, 2400));
        assertFalse(WallVideo.fitsTarget(window, 1920, 1080, 2400, 1080));
        assertFalse(WallVideo.fitsTarget(window, 0, 0, 1080, 2400));
    }

    @Test
    public void aTargetAFewPercentOffTheScreenIsCoveredWithinTheWindow() {
        // 384 x 1080 window (aspect 0.3556); a target 1080 x 2300 (0.4696) is wider: height cut.
        float[] window = {0.3f, 0f, 0.5f, 1f};
        WallVideo.coverWithin(window, 1920, 1080, 1080, 2300);
        float aspect = (window[2] - window[0]) * 1920 / ((window[3] - window[1]) * 1080);
        assertEquals(1080f / 2300f, aspect, 1e-3f);
        assertEquals(0.4f, (window[0] + window[2]) / 2f, EPS);
        assertEquals(0.5f, (window[1] + window[3]) / 2f, EPS);
        // The same aspect changes nothing.
        float[] same = {0.3f, 0f, 0.5f, 1f};
        WallVideo.coverWithin(same, 1920, 1080, 384, 1080);
        assertArrayEquals(new float[] {0.3f, 0f, 0.5f, 1f}, same, EPS);
    }
}
