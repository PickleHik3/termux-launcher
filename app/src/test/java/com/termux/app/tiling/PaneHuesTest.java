package com.termux.app.tiling;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class PaneHuesTest {

    @Test
    public void panesWithDistinctWantsKeepTheirOwnHue() {
        assertArrayEquals(new int[] {0, 1, 2}, PaneHues.assign(new long[] {1, 2, 3}));
    }

    @Test
    public void aYoungerPaneOnATakenHueTakesTheNextFreeOne() {
        // 1 and 7 both want hue 0; 1 is older and keeps it.
        int[] hues = PaneHues.assign(new long[] {7, 1});
        assertEquals(0, hues[1]);
        assertEquals(1, hues[0]);
    }

    @Test
    public void closingAnotherPaneLeavesAPaneItsHue() {
        int before = PaneHues.of(3, new long[] {1, 2, 3});
        int after = PaneHues.of(3, new long[] {1, 3});
        assertEquals(before, after);
    }

    @Test
    public void sixPanesHoldSixHues() {
        int[] hues = PaneHues.assign(new long[] {1, 7, 13, 19, 25, 31});
        boolean[] seen = new boolean[PaneHues.COUNT];
        for (int hue : hues) seen[hue] = true;
        for (boolean s : seen) assertEquals(true, s);
    }

    @Test
    public void aSeventhPaneSharesItsWantedHue() {
        int[] hues = PaneHues.assign(new long[] {1, 2, 3, 4, 5, 6, 8});
        assertEquals(PaneHues.wanted(8), hues[6]);
    }

    @Test
    public void huesReadTheSixAnsiColours() {
        boolean[] seen = new boolean[16];
        for (int hue = 0; hue < PaneHues.COUNT; hue++) seen[PaneHues.ansiIndex(hue)] = true;
        for (int ansi = 1; ansi <= 6; ansi++) assertEquals(true, seen[ansi]);
        assertNotEquals(PaneHues.ansiIndex(0), PaneHues.ansiIndex(1));
    }
}
