package com.termux.app.dock;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The dock's size as the icon it draws (issue #46). The stored dock height scale moves the icon
 * only inside a stretch per Style; the size controls stay inside it, so every step of them moves
 * the icon and the band formed around it, and the icon is read back out as the scale went in.
 */
public class DockIconSizeScaleTest {

    private static final float[] DENSITIES = {1f, 2f, 2.625f, 2.75f, 3f, 3.5f};
    private static final boolean[] STYLES = {false, true};

    /** The icon of a row sharing its container; DockLoneRowIconTest has the lone row's. */
    private static int icon(boolean capsule, float scale, float density) {
        return DockLayoutPolicy.iconPxForScale(capsule, false, scale, density);
    }

    @Test
    public void theUsefulStretchIsWhereTheCurveIsNotPinned() {
        assertEquals(1.45f, DockLayoutPolicy.minUsefulScale(), 0f);
        // Floating's curve runs to the top of the stored range; Docked's is a notch ahead and
        // caps first, at 1.45 + (1.38 - 0.27). They were 2.45 and 2.36 before the top grew.
        assertEquals(TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT,
            DockLayoutPolicy.maxUsefulScale(true), 1e-5f);
        assertEquals(2.56f, DockLayoutPolicy.maxUsefulScale(false), 1e-5f);
        for (boolean capsule : STYLES) {
            float min = DockLayoutPolicy.minUsefulScale();
            float max = DockLayoutPolicy.maxUsefulScale(capsule);
            // Past either end the icon stands still: that is the dead band the controls avoid.
            assertEquals(icon(capsule, min, 2.75f), icon(capsule, 0.4f, 2.75f));
            assertEquals(icon(capsule, max, 2.75f),
                icon(capsule, TERMUX_APP.MAX_APP_LAUNCHER_BAR_HEIGHT, 2.75f));
            // Inside, both ends still move it.
            assertTrue(icon(capsule, min + 0.05f, 2.75f) > icon(capsule, min, 2.75f));
            assertTrue(icon(capsule, max - 0.05f, 2.75f) < icon(capsule, max, 2.75f));
            assertEquals(min, DockLayoutPolicy.clampToUsefulScale(capsule, 0.4f), 0f);
            assertEquals(max, DockLayoutPolicy.clampToUsefulScale(capsule, 9f), 0f);
        }
    }

    /**
     * Issue: the largest size was too small. Both Styles now top out at about 55-56dp on every
     * density (they were 47dp Docked and 45dp Floating), and every size inside the old stretch
     * draws exactly the icon it always did.
     */
    @Test
    public void theLargestIconIsAboutFiftySixDpOnBothStyles() {
        for (float density : DENSITIES) {
            for (boolean capsule : STYLES) {
                float topDp = icon(capsule, DockLayoutPolicy.maxUsefulScale(capsule), density)
                    / density;
                assertTrue("density " + density + " capsule " + capsule + ": " + topDp,
                    topDp >= 54.5f && topDp <= 56.5f);
            }
        }
        // The old tops and the shipped default, pinned at 440dpi: unchanged.
        assertEquals(128, icon(false, 2.36f, 2.75f));
        assertEquals(122, icon(true, 2.45f, 2.75f));
        assertEquals(110, icon(false, 2.18f, 2.75f));
        assertEquals(108, icon(true, 2.18f, 2.75f));
    }

    /**
     * It only ever wobbles by the pixels its rounded figures can disagree by, never more: one for
     * Docked, two for Floating, whose row padding is rounded as well as its
     * icon figures, and where the padding gains a pixel the icon can lose two. That is the
     * shipped curve, not the longer top: sampled finely, Floating at density 2 already steps
     * back two pixels near 1.77. The size control is unaffected, since it stores the smallest
     * scale that draws the icon asked for.
     */
    @Test
    public void theIconGrowsWithTheScaleAcrossTheStretch() {
        for (float density : DENSITIES) {
            for (boolean capsule : STYLES) {
                float min = DockLayoutPolicy.minUsefulScale();
                float max = DockLayoutPolicy.maxUsefulScale(capsule);
                int wobblePx = capsule ? 2 : 1;
                int highest = 0;
                for (int i = 0; i <= 200; i++) {
                    int px = icon(capsule, min + (max - min) * i / 200f, density);
                    assertTrue("density " + density + " capsule " + capsule + " step " + i,
                        px >= highest - wobblePx);
                    highest = Math.max(highest, px);
                }
                assertTrue(icon(capsule, max, density) > icon(capsule, min, density));
            }
        }
    }

    /** Every icon the stretch reaches comes back from its own scale; the rest go to the nearest. */
    @Test
    public void theInverseRoundTripsEveryIconTheStretchReaches() {
        for (float density : DENSITIES) {
            for (boolean capsule : STYLES) {
                float min = DockLayoutPolicy.minUsefulScale();
                float max = DockLayoutPolicy.maxUsefulScale(capsule);
                int lo = icon(capsule, min, density);
                int hi = icon(capsule, max, density);
                for (int px = lo - 3; px <= hi + 3; px++) {
                    float scale = DockLayoutPolicy.scaleForIconPx(capsule, false, px, density);
                    assertTrue("inside the stretch", scale >= min && scale <= max);
                    int back = icon(capsule, scale, density);
                    int target = Math.max(lo, Math.min(hi, px));
                    assertTrue("density " + density + " capsule " + capsule + " px " + px
                        + " came back as " + back, Math.abs(back - target) <= 1);
                }
                // The ends map to the ends.
                assertEquals(lo, icon(capsule, DockLayoutPolicy.scaleForIconPx(capsule, false,
                    lo, density), density));
                assertEquals(hi, icon(capsule, DockLayoutPolicy.scaleForIconPx(capsule, false,
                    hi, density), density));
            }
        }
    }

}
