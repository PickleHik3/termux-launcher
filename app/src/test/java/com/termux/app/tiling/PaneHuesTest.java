package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PaneHuesTest {

    @Test
    public void aPaneTakesTheHueItsIdWantsWhenItIsFree() {
        assertEquals(PaneHues.wanted(3), PaneHues.pick(3, new boolean[PaneHues.COUNT]));
    }

    @Test
    public void aPaneOnAHeldHueTakesTheNextFreeOne() {
        boolean[] taken = new boolean[PaneHues.COUNT];
        taken[PaneHues.wanted(9)] = true;
        assertEquals((PaneHues.wanted(9) + 1) % PaneHues.COUNT, PaneHues.pick(9, taken));
    }

    @Test
    public void withEveryHueHeldAPaneSharesItsWantedHue() {
        boolean[] taken = new boolean[PaneHues.COUNT];
        java.util.Arrays.fill(taken, true);
        assertEquals(PaneHues.wanted(8), PaneHues.pick(8, taken));
    }

    @Test
    public void huesReadTheSixAnsiColours() {
        boolean[] seen = new boolean[16];
        for (int hue = 0; hue < PaneHues.COUNT; hue++) seen[PaneHues.ansiIndex(hue)] = true;
        for (int ansi = 1; ansi <= 6; ansi++) assertTrue(seen[ansi]);
        assertNotEquals(PaneHues.ansiIndex(0), PaneHues.ansiIndex(1));
    }
}
