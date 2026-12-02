package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where Home's App deck, its tools pill, targets and rail stand (control bar refinement). */
public class AppDeckLayoutTest {

    private static final float EPS = 1e-3f;

    @Test
    public void wholeFortyEightDpTargetsFitWhenCompactWinsNoMore() {
        assertEquals(48f, AppDeckLayout.targetDp(246f), EPS);
        assertEquals(5, AppDeckLayout.perPage(246f));
    }

    @Test
    public void fortyFourDpTargetsWhenThatWinsOneMoreIcon() {
        // 274 dp: five at 48, six at 44.
        assertEquals(44f, AppDeckLayout.targetDp(274f), EPS);
        assertEquals(6, AppDeckLayout.perPage(274f));
    }

    @Test
    public void targetsNeverShrinkBelowFortyFourToForceACount() {
        // 43 dp holds no target at all; nothing is squeezed in.
        assertEquals(0, AppDeckLayout.perPage(43f));
        assertEquals(1, AppDeckLayout.perPage(44f));
    }

    @Test
    public void aWidthOfExactlyNTargetsHoldsN() {
        assertEquals(5, AppDeckLayout.perPage(240f));
    }

    @Test
    public void pinnedAppsFlowOntoPages() {
        assertEquals(1, AppDeckLayout.pageCount(0, 5));
        assertEquals(1, AppDeckLayout.pageCount(5, 5));
        assertEquals(2, AppDeckLayout.pageCount(6, 5));
        assertEquals(3, AppDeckLayout.pageCount(11, 5));
        assertEquals(1, AppDeckLayout.pageCount(4, 0));
    }

    @Test
    public void theToolsPillIsReservedFirstAndSharesTheDecksEdges() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        // A 360 dp bar at density 1: content from 6 to 354, bottom row 48 to 116.
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 12, 1f);
        assertEquals(266f, g.pillLeft, EPS);
        assertEquals(354f, g.pillRight, EPS);
        assertEquals(6f, g.deckLeft, EPS);
        assertEquals(260f, g.deckRight, EPS);
        assertEquals(50f, g.deckTop, EPS);
        assertEquals(114f, g.deckBottom, EPS);
        assertEquals("five cells share the deck's 246 dp inside", 246f / 5f, g.targetPx, EPS);
        assertEquals(5, g.perPage);
        assertEquals(3, g.pages);
        // The icons sit centred above the rail's 17 dp band, and the rail in it.
        assertEquals(50f + (64f - 17f) / 2f, g.iconCentreY, EPS);
        assertEquals(114f - 8.5f, g.railCentreY, EPS);
        // The cells spread from the deck's inner edge, the icons evenly apart.
        assertEquals(6f + 4f, g.firstSlotLeft, EPS);
    }

    @Test
    public void aWiderBarHoldsMoreIcons() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 406f, 48f, 116f, 40f, 6f, 2, 6, 1f);
        assertEquals(312f, g.deckRight, EPS);
        assertEquals(6, g.perPage);
        assertEquals(298f / 6f, g.targetPx, EPS);
        assertEquals(1, g.pages);
        assertEquals(0f, g.railWidth(1f), EPS);
    }

    @Test
    public void theRailIsCentredUnderTheIconsAndItsActiveSegmentTravelsWithTheSwipe() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        g.place(6f, 354f, 48f, 116f, 40f, 6f, 2, 6, 2f);
        assertEquals(3, g.pages);
        float width = (3 * 18f + 2 * 4f) * 2f;
        assertEquals(width, g.railWidth(2f), EPS);
        assertEquals((g.deckLeft + g.deckRight) / 2f, g.railLeft(2f) + width / 2f, EPS);
        assertEquals(g.railLeft(2f) + 0.5f * 22f * 2f, g.activeSegmentLeft(0.5f, 2f), EPS);
    }

    @Test
    public void aSwipeFollowsTheFingerAndHoldsAtTheEnds() {
        assertEquals(0.5f, AppDeckLayout.dragPosition(0, -100f, 200f, 3), EPS);
        assertEquals(0f, AppDeckLayout.dragPosition(0, 100f, 200f, 3), EPS);
        assertEquals(2f, AppDeckLayout.dragPosition(2, -100f, 200f, 3), EPS);
    }

    @Test
    public void lettingGoFlipsAfterAFifthOrAQuickFlick() {
        assertEquals(1, AppDeckLayout.settlePage(0, -41f, 200f, 600L, 8f, 3));
        assertEquals(0, AppDeckLayout.settlePage(0, -39f, 200f, 600L, 8f, 3));
        assertEquals(1, AppDeckLayout.settlePage(0, -20f, 200f, 120L, 8f, 3));
        assertEquals(0, AppDeckLayout.settlePage(1, 60f, 200f, 600L, 8f, 3));
        assertEquals("never past the last", 2, AppDeckLayout.settlePage(2, -100f, 200f, 100L, 8f, 3));
        assertEquals("never before the first", 0, AppDeckLayout.settlePage(0, 100f, 200f, 100L, 8f, 3));
    }

    @Test
    public void theToolsPillGlyphsStandOnTheCapsulesCentreNotTheIconLine() {
        for (float density : new float[] {1f, 2.625f, 3.5f}) {
            AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
            float row = 68f * density;
            g.place(0f, 400f * density, 0f, row, 40f * density, 6f * density, 2, 4, density);
            float capsuleCentre = (g.deckTop + g.deckBottom) / 2f;
            assertEquals(capsuleCentre, g.pillCentreY(), EPS);
            // The icons' line sits above the rail band; the pill's glyphs must not follow it.
            assertEquals(AppDeckLayout.RAIL_BAND_DP * density / 2f, capsuleCentre - g.iconCentreY, EPS);
            // A glyph cell centred on the pill: left and right of the capsule are equal around the cells.
            float cells = 2 * 40f * density;
            assertEquals(g.pillRight - g.pillLeft, cells + 2f * AppDeckLayout.PILL_PAD_DP * density, EPS);
        }
    }
}
