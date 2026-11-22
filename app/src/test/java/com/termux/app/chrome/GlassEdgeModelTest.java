package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The thin-edge experiment (debug.tl.glass_edge=thin): a narrow bevel that presses the picture
 * together without folding it, thin lines that add no colour, a tilt that moves them a little,
 * and a program that carries it only behind its uniform.
 */
public class GlassEdgeModelTest {

    private static final float DENSITY = 2.625f;
    private static final float HALF_SHORT = 200f;

    @Test
    public void onlyThinPicksTheThinEdge() {
        assertTrue(GlassEdgeModel.isThin("thin"));
        assertFalse(GlassEdgeModel.isThin(null));
        assertFalse(GlassEdgeModel.isThin(""));
        assertFalse(GlassEdgeModel.isThin("wide"));
    }

    @Test
    public void theBevelIsAFewDpAndATiltMovesItModestly() {
        float flat = GlassEdgeModel.bevelPx(DENSITY, HALF_SHORT, 0f);
        assertEquals(GlassEdgeModel.BEVEL_DP * DENSITY, flat, 1e-4f);
        assertTrue(flat <= 4f * DENSITY);
        float rising = GlassEdgeModel.bevelPx(DENSITY, HALF_SHORT, 5f);
        float going = GlassEdgeModel.bevelPx(DENSITY, HALF_SHORT, -5f);
        assertTrue(rising > flat && going < flat);
        assertTrue("a whole lean at most", rising <= flat * (1f + GlassEdgeModel.TILT_BEVEL) + 1e-4f);
        assertTrue(going >= flat * (1f - GlassEdgeModel.TILT_BEVEL) - 1e-4f);
        // Held at half the short side on a tiny surface.
        assertEquals(3f, GlassEdgeModel.bevelPx(DENSITY, 3f, 0f), 0f);
    }

    @Test
    public void theBevelPressesThePictureTogetherAndNeverFoldsIt() {
        float bevel = GlassEdgeModel.bevelPx(DENSITY, HALF_SHORT, 0f);
        assertEquals(GlassEdgeModel.PULL * bevel, GlassEdgeModel.outwardOffsetPx(0f, bevel), 1e-4f);
        assertEquals(0f, GlassEdgeModel.outwardOffsetPx(bevel, bevel), 0f);
        assertEquals(0f, GlassEdgeModel.outwardOffsetPx(bevel * 3f, bevel), 0f);
        assertTrue("small", GlassEdgeModel.outwardOffsetPx(0f, bevel) <= 2f * DENSITY);
        // Where each pixel looks, inward from the outline: always further in, and over more
        // picture than pixels (minified), most at the outline.
        float step = 0.05f;
        float last = -Float.MAX_VALUE;
        float firstSlope = Float.NaN;
        for (float d = 0f; d <= bevel + 1e-3f; d += step) {
            float looks = d - GlassEdgeModel.outwardOffsetPx(d, bevel);
            assertTrue("no fold at " + d, looks > last);
            if (d > 0f) {
                float slope = (looks - last) / step;
                assertTrue("pressed, not stretched, at " + d, slope >= 1f - 1e-3f);
                if (Float.isNaN(firstSlope)) firstSlope = slope;
            }
            last = looks;
        }
        assertTrue("about twice as tight at the outline: " + firstSlope, firstSlope > 1.8f);
    }

    @Test
    public void theLinesAreThinAndATiltMovesThem() {
        float peakAt = GlassEdgeModel.LINE_DP * DENSITY;
        assertEquals(1f, GlassEdgeModel.lineWeight(peakAt, DENSITY, 0f), 1e-5f);
        assertTrue("gone 3 dp in", GlassEdgeModel.lineWeight(3f * DENSITY, DENSITY, 0f) < 0.01f);
        float rising = GlassEdgeModel.LINE_DP * DENSITY * (1f + GlassEdgeModel.TILT_LINE);
        assertEquals(1f, GlassEdgeModel.lineWeight(rising, DENSITY, 1f), 1e-5f);
        assertTrue(GlassEdgeModel.lineWeight(peakAt, DENSITY, 1f) < 1f);
    }

    @Test
    public void whiteFacesTheLightAndDarkFacesAway() {
        assertEquals(GlassEdgeModel.BASE + GlassEdgeModel.SPEC, GlassEdgeModel.specShare(1f), 1e-6f);
        assertEquals(GlassEdgeModel.BASE, GlassEdgeModel.specShare(-1f), 0f);
        assertEquals(GlassEdgeModel.BASE, GlassEdgeModel.specShare(0f), 0f);
        assertTrue(GlassEdgeModel.darkShare(-1f) > GlassEdgeModel.darkShare(1f));
        assertEquals(GlassEdgeModel.DARK, GlassEdgeModel.darkShare(-1f), 1e-6f);
        assertEquals(GlassEdgeModel.DARK * GlassEdgeModel.DARK_ALL, GlassEdgeModel.darkShare(1f), 1e-6f);
    }

    @Test
    public void theLinesAddNoColour() {
        // A saturated magenta under the brightest point of the white line: the channels move
        // toward white together, never apart, and none passes the alpha.
        float a = 1f, r = 0.8f, g = 0.1f, b = 0.7f;
        float spec = GlassEdgeModel.specShare(1f), dark = GlassEdgeModel.darkShare(1f);
        float lr = GlassEdgeModel.lit(r, a, spec, dark, 1f);
        float lg = GlassEdgeModel.lit(g, a, spec, dark, 1f);
        float lb = GlassEdgeModel.lit(b, a, spec, dark, 1f);
        assertTrue("no more saturated", (lr - lg) <= (r - g) + 1e-6f && (lb - lg) <= (b - g) + 1e-6f);
        assertTrue(lr <= a && lg <= a && lb <= a);
        // Off the line nothing changes.
        assertEquals(r, GlassEdgeModel.lit(r, a, spec, dark, 0f), 0f);
    }

    @Test
    public void theProgramCarriesTheThinEdgeOnlyBehindItsUniform() {
        String agsl = GlassRefraction.AGSL;
        assertTrue(agsl.contains("uniform float uThinEdge;\n"));
        assertTrue(agsl.contains("    bool thin = uThinEdge > 0.0 && !beads;\n"));
        // Today's gathered light runs only off the thin edge, and is otherwise untouched.
        assertTrue(agsl.contains("    if (!thin)\n    if (inside < kGlowReachDp * uDensity) {\n"));
        assertEquals("one white-and-dark rim", agsl.indexOf("float tline"), agsl.lastIndexOf("float tline"));
    }
}
