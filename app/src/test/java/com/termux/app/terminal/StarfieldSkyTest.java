package com.termux.app.terminal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The pane-to-sky map of the Starfield pane look (spec decisions 8 and 9). */
public class StarfieldSkyTest {

    private static final float W = 1080f;
    private static final float H = 2400f;
    private static final float EPS = 1e-5f;

    /** The sample point of {@code layer} at the view's own px (px, py) for a pane at place. */
    private static float[] sample(StarfieldSky.Layer layer, StarfieldSky.Place place, float px,
                                  float py) {
        float[] q = new float[2];
        place.skyPointOf(px, py, q);
        float[] anchor = new float[2];
        place.skyPointOf(0f, 0f, anchor);
        float[] out = new float[2];
        StarfieldSky.layerPoint(layer, place.oneSky > 0.5f, q[0], q[1], anchor[0], anchor[1],
            place.panX, place.panY, place.rootWidth / place.rootHeight, out);
        return out;
    }

    @Test
    public void theRideFactorsAreTheSpecs() {
        assertEquals(0.2f, StarfieldSky.FAR.ride, 0f);
        assertEquals(0.5f, StarfieldSky.MID.ride, 0f);
        assertEquals(1.0f, StarfieldSky.NEAR.ride, 0f);
        assertTrue(StarfieldSky.FAR.inWallpaperSky);
        assertTrue(StarfieldSky.MID.inWallpaperSky);
        assertFalse(StarfieldSky.NEAR.inWallpaperSky);
    }

    @Test
    public void aSkyPointIsInScreenHeightsFromTheBottomLeft() {
        float[] q = new float[2];
        StarfieldSky.skyPoint(H, 0f, H, q);
        assertArrayEquals(new float[] {0f, 0f}, q, EPS);
        StarfieldSky.skyPoint(H, W, 0f, q);
        assertArrayEquals(new float[] {W / H, 1f}, q, EPS);
    }

    @Test
    public void inItsOwnSkyEachLayerFollowsItsShareOfThePanesMove() {
        StarfieldSky.Place at = new StarfieldSky.Place().set(100f, 300f, 1f, 1f, W, H, 0f, 0f, false);
        // The pane dragged 240 px right and 480 px down.
        StarfieldSky.Place moved = new StarfieldSky.Place().set(340f, 780f, 1f, 1f, W, H, 0f, 0f, false);
        float[] screen = {500f, 900f};
        for (StarfieldSky.Layer layer : StarfieldSky.LAYERS) {
            // The same pane pixel: a layer that rides fully reads the same star.
            float[] a = sample(layer, at, 50f, 60f);
            float[] b = sample(layer, moved, 50f, 60f);
            // A star a layer shows moves on screen by ride times the pane's move: the sky point it
            // was read at, shifted by the pane's move, reads the same sample once the pane moved.
            float[] before = sample(layer, at, screen[0] - 100f, screen[1] - 300f);
            float dx = 240f * layer.ride;
            float dy = 480f * layer.ride;
            float[] after = sample(layer, moved, screen[0] + dx - 340f, screen[1] + dy - 780f);
            assertArrayEquals(layer.ride + "", before, after, EPS);
            if (layer.ride == 1f) assertArrayEquals(a, b, EPS);
            else assertNotEquals(a[0], b[0], EPS);
        }
    }

    @Test
    public void overTheStarfieldFarAndMidSitWhereTheWallpaperDrawsThem() {
        float panX = 1.25f;
        float panY = 0.4f;
        StarfieldSky.Place place = new StarfieldSky.Place().set(120f, 640f, 1f, 1f, W, H, panX,
            panY, true);
        float px = 333f;
        float py = 77f;
        // The wallpaper's fragCoord of that screen pixel: GL, y up, over the whole window.
        float fx = 120f + px;
        float fy = H - (640f + py);
        for (StarfieldSky.Layer layer : new StarfieldSky.Layer[] {StarfieldSky.FAR, StarfieldSky.MID}) {
            float[] wall = new float[2];
            StarfieldSky.wallpaperPoint(layer, fx, fy, W, H, panX, panY, wall);
            assertArrayEquals(wall, sample(layer, place, px, py), EPS);
        }
        // At half resolution the wallpaper reads the same point.
        float[] half = new float[2];
        StarfieldSky.wallpaperPoint(StarfieldSky.FAR, fx / 2f, fy / 2f, W / 2f, H / 2f, panX, panY, half);
        assertArrayEquals(half, sample(StarfieldSky.FAR, place, px, py), EPS);
    }

    @Test
    public void overTheStarfieldTheNearLayerRidesWithThePane() {
        StarfieldSky.Place at = new StarfieldSky.Place().set(100f, 300f, 1f, 1f, W, H, 0.5f, 0f, true);
        StarfieldSky.Place moved = new StarfieldSky.Place().set(400f, 100f, 1f, 1f, W, H, 1.5f, 0.2f, true);
        assertArrayEquals(sample(StarfieldSky.NEAR, at, 10f, 20f),
            sample(StarfieldSky.NEAR, moved, 10f, 20f), EPS);
    }

    @Test
    public void aScaledPaneMapsItsPixelsThroughItsScale() {
        StarfieldSky.Place place = new StarfieldSky.Place().set(100f, 200f, 0.5f, 0.5f, W, H, 0f, 0f, true);
        float[] q = new float[2];
        place.skyPointOf(200f, 400f, q);
        float[] expected = new float[2];
        StarfieldSky.skyPoint(H, 200f, 400f, expected);
        assertArrayEquals(expected, q, EPS);
    }

    @Test
    public void inItsOwnSkyThePanIsIgnoredSoItWrapsNothing() {
        StarfieldSky.Place a = new StarfieldSky.Place().set(1f, 2f, 1f, 1f, W, H, 0.3f, 0.1f, false);
        StarfieldSky.Place b = new StarfieldSky.Place().set(1f, 2f, 1f, 1f, W, H, 0.9f, 0.0f, false);
        assertEquals(a, b);
        StarfieldSky.Place c = new StarfieldSky.Place().set(1f, 2f, 1f, 1f, W, H, 0.3f, 0.1f, true);
        StarfieldSky.Place d = new StarfieldSky.Place().set(1f, 2f, 1f, 1f, W, H, 0.9f, 0.0f, true);
        assertNotEquals(c, d);
        StarfieldSky.Place copy = new StarfieldSky.Place();
        copy.copyFrom(d);
        assertEquals(d, copy);
        assertEquals(d.hashCode(), copy.hashCode());
    }
}
