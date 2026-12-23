package com.termux.app.chrome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Full screen on the developer's phone (pong): 1080 × 2412 px, every corner 115px, one camera
 * cutout 454..540 × 0..126 with a safe top inset of 126px, no waterfall.
 */
public class FullScreenCornerPolicyTest {

    private static final int W = 1080;
    private static final int H = 2412;
    private static final float R = 115f;
    private static final int HOLE_LEFT = 454;
    private static final int HOLE_RIGHT = 540;
    private static final int SAFE_TOP = 126;
    private static final int BOX_LEFT = HOLE_LEFT - 11;
    private static final int BOX_RIGHT = HOLE_RIGHT + 11;
    private static final int BOX_BOTTOM = SAFE_TOP;
    private static final float E = 0.001f;

    @Test public void cornerInsetFollowsTheCircle() {
        assertEquals(100f, FullScreenCornerPolicy.cornerInsetPx(100f, 0f), 1e-4f);
        assertEquals(100f, FullScreenCornerPolicy.cornerInsetPx(100f, -5f), 1e-4f);
        // r - sqrt(r² - (r - y)²) at y = 50: 100 - sqrt(7500).
        assertEquals(100f - (float) Math.sqrt(7500), FullScreenCornerPolicy.cornerInsetPx(100f, 50f),
            1e-3f);
        assertEquals(0f, FullScreenCornerPolicy.cornerInsetPx(100f, 100f), 0f);
        assertEquals(0f, FullScreenCornerPolicy.cornerInsetPx(100f, 140f), 0f);
        assertEquals(0f, FullScreenCornerPolicy.cornerInsetPx(0f, 0f), 0f);
    }

    /** Every point of a card's corner arc, at the gap the corner asks, is inside the screen's curve. */
    @Test public void theGapACornerAsksKeepsItsArcInsideTheScreensCurve() {
        int gap = FullScreenCornerPolicy.cornerClearGapPx(26, 39.5f, R);
        assertTrue(gap > 5);
        for (int i = 0; i <= 90; i++) {
            double a = Math.toRadians(i);
            double x = 26 + 39.5 - 39.5 * Math.cos(a);
            double y = gap + 39.5 - 39.5 * Math.sin(a);
            assertTrue("arc at " + i + " deg", y + E
                >= FullScreenCornerPolicy.cornerInsetPx(R, (float) x));
        }
    }

    @Test public void aBarHuggingTheSideNeedsTheGapItsCornerAsks() {
        // Flush to the sides with square corners, the corner itself must clear: 115 down.
        assertEquals(115, FullScreenCornerPolicy.cornerClearGapPx(0, 0f, R));
        // A bar whose corner matches the screen's, flush, fits exactly.
        assertEquals(0, FullScreenCornerPolicy.cornerClearGapPx(0, R, R));
        // No screen radius: nothing to clear.
        assertEquals(0, FullScreenCornerPolicy.cornerClearGapPx(0, 0f, 0f));
    }

    @Test public void aKeyboardFrameInTheBottomBandCurvesWithTheScreen() {
        // A 24px chin: the frame's bottom stands at 2388, inside the 115px band.
        assertEquals(115f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 40f, H - 24, H, R), E);
        // At the very bottom too.
        assertEquals(115f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 0f, H, H, R), E);
        // A rounder card keeps its own.
        assertEquals(140f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 140f, H, H, R), E);
    }

    @Test public void theKeyboardClipRaisesOnlyItsBottomCorners() {
        LiveChromeShape.Clip card = LiveChromeShape.cardClip(40f);
        LiveChromeShape.Clip raised = LiveChromeShape.atLeast(card, 0f,
            FullScreenCornerPolicy.bottomCornerRadiusPx(true, 40f, H - 24, H, R));
        assertEquals(40f, raised.topLeft, E);
        assertEquals(40f, raised.topRight, E);
        assertEquals(115f, raised.bottomLeft, E);
        assertEquals(115f, raised.bottomRight, E);
        org.junit.Assert.assertTrue(raised.perCorner);
        // A clip already round enough is handed back as it was: the outline stays a round rect.
        LiveChromeShape.Clip round = LiveChromeShape.cardClip(140f);
        org.junit.Assert.assertSame(round, LiveChromeShape.atLeast(round, 0f, 115f));
    }

    @Test public void aKeyboardFrameAboveTheBandOrOutsideFullScreenKeepsItsRadius() {
        assertEquals(40f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 40f, H - 115, H, R), E);
        assertEquals(40f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 40f, H - 300, H, R), E);
        assertEquals(40f, FullScreenCornerPolicy.bottomCornerRadiusPx(false, 40f, H - 24, H, R), E);
        assertEquals(40f, FullScreenCornerPolicy.bottomCornerRadiusPx(true, 40f, H - 24, H, 0f), E);
    }

    @Test public void aPaneAtTheTopWearsTheScreensTopRadius() {
        assertEquals(115f, FullScreenCornerPolicy.topCornerRadiusPx(true, 28f, 0, R), E);
        assertEquals(28f, FullScreenCornerPolicy.topCornerRadiusPx(true, 28f, 126, R), E);
        assertEquals(28f, FullScreenCornerPolicy.topCornerRadiusPx(false, 28f, 0, R), E);
    }

    @Test public void aPaneTopUnderTheCutoutStartsItsTextBelowTheBox() {
        // The box (CameraHoleGeometry) is the one owner: pong's 443..551 x 0..126, margin in.
        assertEquals(126, FullScreenCornerPolicy.paneTextTopInsetPx(true, 0, 0, W,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
        // A pane whose top already stands 40px down needs only what is left.
        assertEquals(86, FullScreenCornerPolicy.paneTextTopInsetPx(true, 0, 40, W,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
    }

    @Test public void theTextStartsAtTheTracedBoxNotTheSafeInset() {
        // Changed with the camera wrap (2026-11-06, spec section 6 Q4): text used to start at the
        // cutout's safe top (126 on pong) whatever the hole's shape; it now starts at the traced
        // box's bottom, so a punch hole whose shape ends at 90 gives the first row 36 px back.
        assertEquals(90, FullScreenCornerPolicy.paneTextTopInsetPx(true, 0, 0, W, 443, 551, 90));
    }

    @Test public void aPaneBesideTheCutoutOrBelowItsBandKeepsItsText() {
        // The left of a split, 0..440: the box at 443..551 is not over it.
        assertEquals(0, FullScreenCornerPolicy.paneTextTopInsetPx(true, 0, 0, 440,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
        assertEquals(0, FullScreenCornerPolicy.paneTextTopInsetPx(true, 556, 0, W,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
        assertEquals(0, FullScreenCornerPolicy.paneTextTopInsetPx(true, 0, 126, W,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
        assertEquals(0, FullScreenCornerPolicy.paneTextTopInsetPx(false, 0, 0, W,
            BOX_LEFT, BOX_RIGHT, BOX_BOTTOM));
    }

}
