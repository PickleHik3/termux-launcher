package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The real-slab experiment's optics (debug.tl.glass_edge=real): each term vs the turn and scale. */
public class GlassRealOpticsTest {

    private static final float DENSITY = 2.625f;

    private static float sine(double degrees) {
        return (float) Math.sin(Math.toRadians(degrees));
    }

    @Test
    public void realAlsoWearsTheThinEdge() {
        assertTrue(GlassEdgeModel.isReal("real"));
        assertTrue(GlassEdgeModel.isThin("real"));
        assertFalse(GlassEdgeModel.isReal("thin"));
        assertFalse(GlassEdgeModel.isReal(null));
    }

    @Test
    public void theShiftThroughTheSlabGrowsWithTheTurnAsThicknessTimesTheTangents() {
        assertEquals(0f, GlassRealOptics.shiftPx(0f, DENSITY), 0f);
        float last = 0f;
        for (int deg = 5; deg <= 80; deg += 5) {
            float shift = GlassRealOptics.shiftPx(sine(deg), DENSITY);
            assertTrue("grows at " + deg, shift > last);
            last = shift;
        }
        // 30 degrees through 6 dp of glass at 1.5: tan 30 - tan 19.47 = 0.2239.
        assertEquals(GlassRealOptics.THICKNESS_DP * 0.2239f * DENSITY,
            GlassRealOptics.shiftPx(sine(30), DENSITY), 0.01f * DENSITY);
        assertTrue(GlassRealOptics.shiftPx(1f, DENSITY)
            <= GlassRealOptics.MAX_SHIFT_DP * DENSITY + 1e-3f);
    }

    @Test
    public void fresnelBrightensTheFarRimAsTheTurnGrowsAndNeverTheNearOne() {
        assertEquals(GlassRealOptics.F0, GlassRealOptics.fresnel(0.0), 1e-6f);
        assertEquals(1f, GlassRealOptics.fresnel(Math.PI / 2), 1e-6f);
        assertEquals(0f, GlassRealOptics.rimFresnel(0f, 1f), 0f);
        assertEquals(0f, GlassRealOptics.rimFresnel(sine(20), -1f), 0f);
        assertEquals(0f, GlassRealOptics.rimFresnel(sine(20), 0f), 0f);
        float last = 0f;
        for (int deg = 5; deg <= 30; deg += 5) {
            float far = GlassRealOptics.rimFresnel(sine(deg), 1f);
            assertTrue("grows at " + deg, far > last);
            last = far;
        }
        assertTrue(GlassRealOptics.rimFresnel(sine(20), 0.5f) < GlassRealOptics.rimFresnel(sine(20), 1f));
    }

    @Test
    public void theGlintIsOffFlatAndTravelsAcrossTheFaceAsTheNormalSweeps() {
        float[] g = new float[4];
        GlassRealOptics.glint(0f, 0f, DENSITY, g);
        assertEquals(0f, g[3], 0f);
        float[] a = new float[4];
        float[] b = new float[4];
        GlassRealOptics.glint(sine(5), 0f, DENSITY, a);
        GlassRealOptics.glint(sine(15), 0f, DENSITY, b);
        assertEquals(GlassRealOptics.GLINT_PEAK, a[3], 1e-6f);
        // Turning so the right edge goes away swings the normal right: the glint moves left.
        assertTrue(b[0] < a[0]);
        assertTrue("mostly along the turn", Math.abs(a[1] - b[1]) < Math.abs(a[0] - b[0]) / 4f);
        // About 2 x VIEW_DP x 10 degrees of travel.
        float travelDp = (a[0] - b[0]) / DENSITY;
        assertTrue("travel " + travelDp, travelDp > 100f && travelDp < 400f);
        // A turn too small to see fades it in rather than popping it on.
        GlassRealOptics.glint(sine(1), 0f, DENSITY, g);
        assertTrue(g[3] > 0f && g[3] < GlassRealOptics.GLINT_PEAK * 0.3f);
    }

    @Test
    public void everySideKeepsItsBaselineUnderAHorizontalTurn() {
        float[][] normals = {{0f, -1f}, {0f, 1f}, {-1f, 0f}, {1f, 0f}};
        float[] key = new float[2];
        // At rest the top, facing the key light up and to the left, is the brightest of the four.
        GlassRefraction.keyLight(0f, 0f, 0f, 0f, DENSITY, key);
        float top = GlassEdgeModel.specShare(dot(normals[0], key));
        for (float[] n : normals) {
            float white = GlassEdgeModel.specShare(dot(n, key));
            assertTrue(white >= GlassEdgeModel.BASE);
            assertTrue(top >= white);
        }
        for (float sign : new float[] {-1f, 1f}) {
            float s = sine(30) * sign;
            GlassRefraction.keyLight(s, 0f, 0f, 0f, DENSITY, key);
            for (float[] n : normals) {
                float along = n[0] * sign;
                float white = GlassEdgeModel.specShare(dot(n, key))
                    + GlassRealOptics.rimFresnel(Math.abs(s), along);
                assertTrue("baseline at " + n[0] + "," + n[1] + " turned " + sign,
                    white >= GlassEdgeModel.BASE);
                assertTrue("never outshines by much", white <= GlassEdgeModel.BASE
                    + GlassEdgeModel.SPEC + GlassRealOptics.FRESNEL_MAX + 1e-6f);
            }
        }
        assertTrue(GlassRealOptics.rimFresnel(1f, 1f) < GlassRealOptics.FRESNEL_MAX);
    }

    private static float dot(float[] n, float[] k) {
        return n[0] * k[0] + n[1] * k[1];
    }

    @Test
    public void scaleMagnifiesALittleAndMovesTheLines() {
        assertEquals(1f, GlassRealOptics.magnify(1f), 0f);
        assertEquals(1f, GlassRealOptics.lineScale(1f), 0f);
        assertTrue(GlassRealOptics.magnify(0.85f) < 1f);
        assertTrue(GlassRealOptics.magnify(1.2f) > 1f);
        assertTrue(GlassRealOptics.magnify(5f) <= 1.1f);
        assertTrue(GlassRealOptics.lineScale(0.85f) > 1f);
        assertEquals(1f, GlassRealOptics.magnify(Float.NaN), 0f);
    }
}
