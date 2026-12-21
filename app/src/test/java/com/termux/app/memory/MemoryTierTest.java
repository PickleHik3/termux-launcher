package com.termux.app.memory;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MemoryTierTest {

    private static final long GB = 1024L * 1024L * 1024L;

    @Test
    public void aPhonesRamPicksItsTierAndAStepDownTakesTheOneBelow() {
        assertEquals(MemoryTier.HIGH, MemoryTier.of(8 * GB, false, false));
        assertEquals(MemoryTier.MID, MemoryTier.of(6 * GB, false, false));
        assertEquals(MemoryTier.LOW, MemoryTier.of(4 * GB, false, false));
        assertEquals("a low-RAM phone is low whatever its RAM", MemoryTier.LOW, MemoryTier.of(8 * GB, true, false));
        assertEquals("unknown RAM keeps the budgets as written", MemoryTier.HIGH, MemoryTier.of(0, false, false));
        assertEquals(MemoryTier.MID, MemoryTier.of(12 * GB, false, true));
        assertEquals(MemoryTier.LOW, MemoryTier.of(6 * GB, false, true));
        assertEquals("nothing is below low", MemoryTier.LOW, MemoryTier.of(3 * GB, false, true));
    }

    @Test
    public void aBudgetIsTheStoresOwnFigureOnTheTier() {
        long blurFrames = 72L * 1024L * 1024L;
        assertEquals(blurFrames, MemoryTier.HIGH.budget(blurFrames));
        assertEquals(blurFrames * 3 / 4, MemoryTier.MID.budget(blurFrames));
        assertEquals(blurFrames / 2, MemoryTier.LOW.budget(blurFrames));
    }
}
