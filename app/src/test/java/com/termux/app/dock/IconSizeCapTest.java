package com.termux.app.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.place.layout.IconSize;

import org.junit.Test;

import java.util.Collection;
import java.util.EnumSet;

/**
 * The pinned-app count caps the one icon size (ADR 0020 §3, developer 2026-11-01): a step is
 * offered only where the pinned apps fit at it on the designs shown, both styles; the drawn step
 * is the largest no bigger than the choice that fits, and the choice comes back on unpinning.
 */
public class IconSizeCapTest {

    private static final float GRID_EDGE_DP = 16f;
    private static final int GRID_COLUMNS = 4;

    private static IconSize cap(int count, int widthDp, boolean floating) {
        return IconSizeCap.largestFitting(count, widthDp, GRID_EDGE_DP, GRID_COLUMNS, floating);
    }

    @Test
    public void theCapPerStepWidthAndCountFloating() {
        // 412 dp, the developer's phone, Floating: XL fits 5, L fits 6, M fits 7, 8 only at S.
        assertEquals(IconSize.XL, cap(4, 412, true));
        assertEquals(IconSize.XL, cap(5, 412, true));
        assertEquals(IconSize.L, cap(6, 412, true));
        assertEquals(IconSize.M, cap(7, 412, true));
        assertEquals(IconSize.S, cap(8, 412, true));
        // 360 dp: L fits 5, 6 only at M, 7 only at S.
        assertEquals(IconSize.L, cap(5, 360, true));
        assertEquals(IconSize.M, cap(6, 360, true));
        assertEquals(IconSize.S, cap(7, 360, true));
    }

    @Test
    public void anEighthPinDropsTheDrawnStepAndUnpinningBringsTheChoiceBack() {
        IconSize chosen = IconSize.M;
        assertEquals(IconSize.M, IconSizeCap.effective(chosen, cap(7, 412, false)));
        assertEquals(IconSize.S, IconSizeCap.effective(chosen, cap(8, 412, false)));
        assertEquals(IconSize.M, IconSizeCap.effective(chosen, cap(7, 412, false)));
        // A smaller choice is never raised by a roomier cap.
        assertEquals(IconSize.S, IconSizeCap.effective(IconSize.S, cap(4, 412, false)));
    }

    @Test
    public void theMostThatFitShrinksAsTheIconsGrowAndAgreesWithTheCap() {
        int small = IconSizeCap.mostFitting(IconSize.S, 10, 412,
            GRID_EDGE_DP, GRID_COLUMNS, false);
        int large = IconSizeCap.mostFitting(IconSize.XL, 10,
            412, GRID_EDGE_DP, GRID_COLUMNS, false);
        assertTrue(small + " at S, " + large + " at XL", small >= large);
        assertTrue(large > 0);
        assertTrue("no pins always fit", IconSizeCap.fits(IconSize.XL, 0, 412, GRID_EDGE_DP, GRID_COLUMNS, false));
        // The most that fit at a step fits it; one more is the cap's step down.
        assertTrue(IconSizeCap.fits(IconSize.XL,
            large, 412, GRID_EDGE_DP, GRID_COLUMNS, false));
        if (large < 10)
            assertFalse(IconSizeCap.fits(
                IconSize.XL, large + 1, 412, GRID_EDGE_DP,
                GRID_COLUMNS, false));
    }

    @Test
    public void publishingTellsTheListener() {
        int[] told = {0};
        try {
            IconSizeCap.setPublishListener(() -> told[0]++);
            IconSizeCap.publish(IconSize.M, 3);
            assertEquals(1, told[0]);
        } finally {
            IconSizeCap.setPublishListener(null);
            IconSizeCap.publish(IconSize.XL, 0);
        }
    }
}
