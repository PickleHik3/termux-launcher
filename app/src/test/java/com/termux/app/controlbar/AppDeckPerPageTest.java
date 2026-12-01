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
}
