package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * A band that stands alone, such as the card under the keyboard, is one short strip of glass, and
 * the Fancier Glass program must draw it as a whole card: no seam along its centre line and no
 * chevron at its ends, whatever its Corners and however deep the slab's lens zone reaches.
 *
 * <p>The numbers are the developer's phone's: bend 21 dp, edge width 14 dp, Corners 3 dp.</p>
 */
public class GlassLoneBandTest {

    private static final float D = 2.625f;
    private static final GlassRefraction.Look LOOK = new GlassRefraction.Look(21, 14, 10);
    private static final float DEPTH = LOOK.thicknessPx(D);
    private static final GlassSlab SLAB = GlassSlab.DEFAULT;
    private static final float CORNERS = 3f * D;
    /** The strip's half width and half height: 340 x 40 dp. */
    private static final float BX = 170f * D;
    private static final float BY = 20f * D;

    @Test
    public void theBendIsGoneOnALoneBandsCentreLine() {
        // On the centre line both halves have bent to nothing, or the upper half's picture and the
        // lower half's meet torn apart there: a 40 dp row, and a 24 dp one.
        for (float half : new float[] {BY, 12f * D}) {
            float w = GlassRefraction.lensZonePx(SLAB, half, D, 1f);
            float t = GlassRefraction.lensThicknessPx(SLAB, DEPTH, half, D, 1f);
            assertEquals(0f, SLAB.shiftPx(half, w, t), 0f);
        }
    }

    @Test
    public void aZoneIsHeldAtHalfTheShortSideAndNoDeeper() {
        assertTrue(GlassRefraction.lensZonePx(SLAB, BY, D, 1f) <= BY);
        assertEquals("the size lens grows it no deeper", BY,
            GlassRefraction.lensZonePx(SLAB, BY, D, 4f), 0f);
        assertEquals("a tall slab keeps its zone", SLAB.lensPx(D),
            GlassRefraction.lensZonePx(SLAB, 200f * D, D, 1f), 1e-4f);
        // And its deepest bend never crosses the centre line, however deep the Depth.
        float t = GlassRefraction.lensThicknessPx(SLAB, 30f * D, BY, D, 1f);
        assertTrue(SLAB.shiftPx(0f, BY, t) <= BY + 1e-3f);
    }

    @Test
    public void theBendsDirectionTurnsRoundACornerAtLeastAsDeepAsTheZone() {
        // A zone past the half height: the direction eases over the whole half height, which
        // leaves no rect for it to snap on.
        assertEquals(BY, GlassRefraction.bendNormalRadiusPx(CORNERS, 1.5f * BY, BY), 0f);
        // A tall surface's 3 dp corner under the 16 dp zone: the zone's depth.
        float ring = SLAB.lensPx(D);
        assertEquals(SLAB.lensPx(D), GlassRefraction.bendNormalRadiusPx(CORNERS, ring, 200f * D), 1e-4f);
        // A corner rounder than the zone is the drawn arc exactly, held at the half side.
        assertEquals(40f * D, GlassRefraction.bendNormalRadiusPx(40f * D, ring, 200f * D), 1e-3f);
        assertEquals(BY, GlassRefraction.bendNormalRadiusPx(BY, ring, BY), 0f);
    }

    @Test
    public void aLoneBandHasNoSeamAndNoChevron() {
        // A 24 dp row is shorter than the ring.
        assertNoTear(BX, 12f * D, CORNERS);
        assertNoTear(BX, BY, CORNERS);
    }

    @Test
    public void aCapsuleBandStaysWhole() {
        assertNoTear(BX, BY, BY);
    }

    @Test
    public void theProgramHoldsEveryZoneAndEasesTheBendsDirection() {
        String agsl = GlassRefraction.AGSL;
        assertTrue(agsl.contains("    float hs = min(b.x, b.y);\n"));
        assertTrue(agsl.contains("        float wr = min(w, hs);\n"));
        assertTrue(agsl.contains("        float slabT = min(uDepth * sizeK * sizeShare, hs * kSlabHold);\n"));
        assertTrue(agsl.contains("        nb = rectNormal(p, b, min(max(cr, w), hs));\n"));
        assertTrue(agsl.contains("        e = clamp(inside / max(wr, 0.001), 0.0, 1.0);\n"));
        assertTrue(agsl.contains("float2 sampleCoord = fragCoord - nb * shiftG;"));
        // The light keeps its normal round the drawn corner.
        assertTrue(agsl.contains("float2 n = rectNormal(p, b, min(cr, min(b.x, b.y)));"));
        assertTrue(agsl.contains("float rc = dot(n, kKeyLight);"));
        assertTrue(agsl.contains("float3 hv = kHalf;"));
        assertTrue(agsl.contains("float nh = max(dot(float3(n * slope, 1.0) * cv, hv), 0.0);"));
    }

    /**
     * Walks the two places a short band tore: across its centre line, and across the 45 degree
     * line in from each corner, comparing each pair of pixels a pixel apart that lie equally far
     * in. Their samples may only differ by the bend's direction's gentle turn, never by a bend's
     * worth: the snapped normal tore these pairs by 8 to 40 px.
     */
    private static void assertNoTear(float bx, float by, float cr) {
        float[] a = new float[2], b = new float[2];
        float worst = 0f;
        String where = "";
        // The centre line, end to end.
        for (float x = -bx + 0.5f; x < bx; x += 1f) {
            offset(a, x, 0.5f, bx, by, cr);
            offset(b, x, -0.5f, bx, by, cr);
            float tear = distance(a, b);
            if (tear > worst) {
                worst = tear;
                where = "centre line at x " + x;
            }
        }
        // The line in from each of the four corners, as far as the half height.
        for (float d = 0.5f; d < by; d += 1f) {
            for (int sx = -1; sx <= 1; sx += 2) {
                for (int sy = -1; sy <= 1; sy += 2) {
                    offset(a, sx * (bx - (d - 0.5f)), sy * (by - (d + 0.5f)), bx, by, cr);
                    offset(b, sx * (bx - (d + 0.5f)), sy * (by - (d - 0.5f)), bx, by, cr);
                    float tear = distance(a, b);
                    if (tear > worst) {
                        worst = tear;
                        where = "corner " + sx + "," + sy + " at " + d;
                    }
                }
            }
        }
        assertTrue("torn by " + worst + " px at " + where, worst < 3f);
    }

    private static void offset(float[] out, float x, float y, float bx, float by, float cr) {
        GlassRefraction.restBendOffset(out, x, y, bx, by, cr, DEPTH, D);
    }

    private static float distance(float[] a, float[] b) {
        return (float) Math.hypot(a[0] - b[0], a[1] - b[1]);
    }
}
