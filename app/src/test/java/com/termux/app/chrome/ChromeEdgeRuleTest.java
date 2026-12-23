package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Docked edges touching the screen or a system-bar strip are seams and draw no stroke; the capsule is unchanged. */
public class ChromeEdgeRuleTest {

    private static final int TOP_ROW =
        ChromeEdgeRule.TOP | ChromeEdgeRule.LEFT | ChromeEdgeRule.RIGHT;
    private static final int BOTTOM_ROW =
        ChromeEdgeRule.BOTTOM | ChromeEdgeRule.LEFT | ChromeEdgeRule.RIGHT;

    @Test
    public void theEdgeBitsAreTheRefractionSeams() {
        assertEquals(GlassRefraction.SEAM_LEFT, ChromeEdgeRule.LEFT);
        assertEquals(GlassRefraction.SEAM_TOP, ChromeEdgeRule.TOP);
        assertEquals(GlassRefraction.SEAM_RIGHT, ChromeEdgeRule.RIGHT);
        assertEquals(GlassRefraction.SEAM_BOTTOM, ChromeEdgeRule.BOTTOM);
    }

    @Test
    public void dockedTheStrokeRunsOnlyAlongTheInnerEdge() {
        assertEquals(ChromeEdgeRule.BOTTOM,
            ChromeEdgeRule.strokeEdges(false, true, true, TOP_ROW, 0));
        assertEquals("a window bar under another band keeps its top line",
            ChromeEdgeRule.TOP | ChromeEdgeRule.BOTTOM,
            ChromeEdgeRule.strokeEdges(false, true, true,
                ChromeEdgeRule.LEFT | ChromeEdgeRule.RIGHT, 0));
        assertEquals("an inner edge that never had a stroke gets none",
            ChromeEdgeRule.NONE, ChromeEdgeRule.strokeEdges(false, true, false, BOTTOM_ROW, 0));
        assertFalse(ChromeEdgeRule.strokes(false, true, false, BOTTOM_ROW, 0));
        assertEquals("a docked card standing clear keeps its whole rim",
            ChromeEdgeRule.ALL, ChromeEdgeRule.strokeEdges(false, true, true, 0, 0));
    }

    @Test
    public void theCapsuleKeepsItsWholeStroke() {
        assertEquals(ChromeEdgeRule.ALL, ChromeEdgeRule.strokeEdges(true, true, false, TOP_ROW, 0));
        assertEquals(ChromeEdgeRule.NONE,
            ChromeEdgeRule.strokeEdges(true, false, true, TOP_ROW, 0));
    }

    @Test
    public void onlyADockedSurfaceWithAnOuterEdgeSquaresItsOuterCorners() {
        assertTrue(ChromeEdgeRule.innerCornersOnly(false, ChromeEdgeRule.TOP));
        assertFalse(ChromeEdgeRule.innerCornersOnly(false, 0));
        assertFalse(ChromeEdgeRule.innerCornersOnly(true, ChromeEdgeRule.TOP));
    }

    @Test
    public void aLoneBandIsAWholeCard() {
        // The extra keys alone, nothing above or below: a stroke all round.
        assertEquals(ChromeEdgeRule.ALL, ChromeEdgeRule.strokeEdges(true, true, false, 0, 0));
        assertFalse(ChromeEdgeRule.innerCornersOnly(true, 0));
        // Docked it is a slice of the frame along the bottom: with nothing above it, its
        // inner edge keeps the rim.
        assertEquals(ChromeEdgeRule.TOP,
            ChromeEdgeRule.strokeEdges(false, true, true, BOTTOM_ROW, 0));
    }
}
