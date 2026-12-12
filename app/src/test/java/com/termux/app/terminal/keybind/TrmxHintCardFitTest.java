package com.termux.app.terminal.keybind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How the hint card fits its room (pong round 4): columns by width, steps down, scroll last. */
public class TrmxHintCardFitTest {

    @Test
    public void aPhoneInPortraitHoldsTwoColumnsAndLandscapeUpToFour() {
        // pong: 411 dp wide, less the card's side gaps and padding.
        assertEquals(2, TrmxHintCardFit.columnsFor(411f - 12f - 24f));
        assertEquals(4, TrmxHintCardFit.columnsFor(915f - 12f - 24f));
        assertEquals("a narrow window still has one", 1, TrmxHintCardFit.columnsFor(120f));
    }

    @Test
    public void theRoomiestStepThatFitsIsTaken() {
        TrmxHintCardFit.Choice fit = TrmxHintCardFit.choose(900, step -> Math.round(1000 * step));
        assertEquals(0.9f, fit.step, 0f);
        assertFalse(fit.scrolls);
        assertEquals(1f, TrmxHintCardFit.choose(1000, step -> 1000).step, 0f);
    }

    @Test
    public void aCardTooTallAtTheFloorScrollsAtTheFloor() {
        TrmxHintCardFit.Choice fit = TrmxHintCardFit.choose(300, step -> Math.round(1000 * step));
        assertEquals(0.8f, fit.step, 0f);
        assertTrue(fit.scrolls);
    }

    @Test
    public void typeNeverGoesUnderTheFloor() {
        assertEquals(10f, TrmxHintCardFit.typeSp(11f, 0.8f), 0f);
        assertEquals(12.5f, TrmxHintCardFit.typeSp(12.5f, 1f), 0f);
    }

    @Test
    public void sectionsSplitWholeSoTheTallestColumnIsShortest() {
        // Round 3's card: Open & close 5, Focus 4, Move 3, Resize & split 8, Workspaces 4, Layout 5, Tools 4.
        int[] sizes = {5, 4, 3, 8, 4, 5, 4};
        org.junit.Assert.assertArrayEquals(new int[] {0, 4}, TrmxHintCardFit.columnStarts(sizes, 2));
        org.junit.Assert.assertArrayEquals(new int[] {0}, TrmxHintCardFit.columnStarts(sizes, 1));
        assertEquals("never more columns than sections", 2, TrmxHintCardFit.columnStarts(new int[] {3, 3}, 4).length);
    }

    @Test
    public void aRailDownASideIsStoodBesideAndABarAcrossIsNot() {
        org.junit.Assert.assertArrayEquals(new int[] {0, 160}, TrmxHintCardFit.sideClearPx(2400, 2240, 2400));
        org.junit.Assert.assertArrayEquals(new int[] {170, 0}, TrmxHintCardFit.sideClearPx(2400, 10, 170));
        org.junit.Assert.assertArrayEquals(new int[] {0, 0}, TrmxHintCardFit.sideClearPx(1080, 16, 1064));
    }
}
