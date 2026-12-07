package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.launcher.icon.AppDeckGeometry;

import org.junit.Test;

/** Apps per page stops at what fits (#501); the reflection is sized from the icon and soft by default. */
public class AppDeckPerPageTest {

    @Test
    public void capacityNeverShrinksATargetBelowTheCompactOne() {
        // 300 dp inside the deck: 6 at 48 dp, 6 at 44 dp (6 x 44 = 264; 7 x 44 = 308 does not fit).
        assertEquals(6, AppDeckLayout.capacity(300f));
        assertEquals(7, AppDeckLayout.capacity(308f));
        for (float inner = 100f; inner < 500f; inner += 7f) {
            int most = AppDeckLayout.capacity(inner);
            assertTrue(inner + 1e-3f >= most * AppDeckLayout.COMPACT_TARGET_DP);
            assertEquals(AppDeckLayout.perPage(inner), most);
        }
    }

    @Test
    public void aChoiceIsHeldToTheCapacityAndFewerAppsTakeTheFullTarget() {
        assertEquals(6, AppDeckLayout.perPage(300f, 0));
        assertEquals(6, AppDeckLayout.perPage(300f, 9));
        assertEquals(4, AppDeckLayout.perPage(300f, 4));
        assertEquals(AppDeckLayout.TARGET_DP, AppDeckLayout.targetDp(300f, 4), 0f);
        // 7 at 308 dp only fit compact.
        assertEquals(AppDeckLayout.COMPACT_TARGET_DP, AppDeckLayout.targetDp(308f, 7), 0f);
    }

    @Test
    public void theStepperReadsTheCapacityForAsManyAsFitAndStopsThere() {
        assertEquals(6, AppDeckLayout.shownPerPage(0, 6));
        assertEquals(6, AppDeckLayout.shownPerPage(9, 6));
        assertEquals(6, AppDeckLayout.stepPerPage(0, 1, 6));
        assertEquals(5, AppDeckLayout.stepPerPage(0, -1, 6));
        assertEquals(1, AppDeckLayout.stepPerPage(1, -1, 6));
    }

    @Test
    public void aPlacedDeckHoldsTheChosenCountAndKnowsItsCapacity() {
        AppDeckLayout.Geometry g = new AppDeckLayout.Geometry();
        float density = 2.75f;
        g.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 2, 20, density, 4);
        assertEquals(4, g.perPage);
        assertTrue(g.capacity >= 4);
        assertEquals(5, g.pages);
        AppDeckLayout.Geometry all = new AppDeckLayout.Geometry();
        all.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 2, 20, density);
        assertEquals(all.capacity, all.perPage);
        // The deck's bounds do not depend on the count chosen.
        assertEquals(all.deckLeft, g.deckLeft, 0f);
        assertEquals(all.deckRight, g.deckRight, 0f);
        assertEquals(all.deckBottom, g.deckBottom, 0f);
    }

    @Test
    public void reflectionRunsFromOffToFullWithTodaysSoftGlintByDefault() {
        assertEquals(0f, AppDeckGeometry.reflectionAlpha(0), 0f);
        assertEquals(AppDeckGeometry.REFLECTION_ALPHA, AppDeckGeometry.reflectionAlpha(50), 1e-6f);
        assertEquals(2f * AppDeckGeometry.REFLECTION_ALPHA, AppDeckGeometry.reflectionAlpha(100), 1e-6f);
        assertTrue(AppDeckGeometry.reflectionAlpha(100) <= 1f);
    }

    @Test
    public void reflectionScalesWithTheIcon() {
        assertEquals(2 * AppDeckGeometry.reflectionHeightPx(60), AppDeckGeometry.reflectionHeightPx(120));
    }

    @Test
    public void aScaledDeckHoldsFewerBiggerTargetsAndKeepsTheMostUsedPage() {
        float density = 2.75f;
        AppDeckLayout.Geometry today = new AppDeckLayout.Geometry();
        today.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 0, 0, 10,
            density, 0, 3);
        AppDeckLayout.Geometry one = new AppDeckLayout.Geometry();
        one.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 0, 0, 10,
            density, 0, 3, 1f);
        // Scale 1 is today's deck to the pixel, icons at the screen's density.
        assertTrue(one.samePlace(today));
        assertEquals(density, today.iconDensity, 0f);
        assertEquals(today.perPage, one.perPage);

        float scale = 1.4f;
        AppDeckLayout.Geometry tall = new AppDeckLayout.Geometry();
        tall.place(0f, 380f * density, 0f, 92f * density, 44f * density, 8f * density, 0, 0, 10,
            density, 0, 3, scale);
        assertEquals(density * scale, tall.iconDensity, 1e-4f);
        // Apps per page follow from the width at the grown target, through the same count.
        float innerDp = (380f - 2f * AppDeckLayout.PAD_DP * scale) / scale;
        assertEquals(AppDeckLayout.perPage(innerDp), tall.perPage);
        assertTrue(tall.perPage < today.perPage);
        assertTrue(tall.targetPx >= AppDeckLayout.COMPACT_TARGET_DP * density * scale - 1e-3f);
        // The pins fill their pages and the Most-used apps still stand alone on the page after.
        assertEquals(AppDeckLayout.pageCount(10, tall.perPage) + 1, tall.pages);
        assertEquals(tall.pinnedPages(), tall.pageOf(10));
        assertEquals(3, tall.shownOn(tall.pinnedPages()));
        // Below 1 reads as 1.
        AppDeckLayout.Geometry small = new AppDeckLayout.Geometry();
        small.place(0f, 380f * density, 0f, 68f * density, 44f * density, 8f * density, 0, 0, 10,
            density, 0, 3, 0.5f);
        assertTrue(small.samePlace(today));
    }

    /**
     * A legal narrow block grown three lines tall (three cells of a 12-cell, 360 dp Dock, about
     * 87 dp): it showed a pin at one line, so it still shows one at a time grown.
     */
    @Test
    public void aNarrowTallBlockStillShowsAPin() {
        float density = 2.75f;
        float widthDp = 87f;
        float rowDp = 44f;
        AppDeckLayout.Geometry one = new AppDeckLayout.Geometry();
        one.place(0f, widthDp * density, 0f, rowDp * density, 44f * density, 8f * density, 0, 0, 5, density,
            0, 0, 1f);
        assertTrue(one.perPage >= 1);
        float scale = DockBands.appsScale(3, 3f * rowDp + 2f * 4f);
        assertTrue("the band grows the targets", scale > 1f);
        AppDeckLayout.Geometry grown = new AppDeckLayout.Geometry();
        grown.place(0f, widthDp * density, 0f, 3f * rowDp * density, 44f * density, 8f * density, 0, 0, 5,
            density, 0, 0, scale);
        assertTrue("one pin at a time at least", grown.perPage >= 1);
        assertTrue(grown.shownOn(0) >= 1);
        assertTrue("still grown as far as one target allows", grown.scale > 1f);
    }

    @Test
    public void theGrownScaleIsOneForAOneLineBlockAndCappedWhereOneTargetFits() {
        assertEquals(1f, AppDeckLayout.grownScale(1f, 50f, 0), 0f);
        assertEquals(1f, AppDeckLayout.grownScale(2f, 40f, 0), 0f);
        float fits = 87f / (AppDeckLayout.COMPACT_TARGET_DP + 2f * AppDeckLayout.PAD_DP);
        assertEquals(fits, AppDeckLayout.grownScale(3f, 87f, 0), 1e-4f);
        assertEquals(1.5f, AppDeckLayout.grownScale(1.5f, 400f, 0), 0f);
    }
}
