package com.termux.app.terminal.keybind;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How the hint strip fits its room: lines broken where the next item does not fit, steps down, scroll last. */
public class TrmxHintCardFitTest {

    @Test
    public void itemsRunAlongALineAndBreakWhereTheNextDoesNotFit() {
        org.junit.Assert.assertArrayEquals(new int[] {0, 2, 3},
            TrmxHintCardFit.lineStarts(new int[] {40, 50, 80, 30}, 10, 100));
        org.junit.Assert.assertArrayEquals("exactly filling a line is fitting it", new int[] {0},
            TrmxHintCardFit.lineStarts(new int[] {40, 50}, 10, 100));
        org.junit.Assert.assertArrayEquals("one wider than the line has a line to itself", new int[] {0, 1, 2},
            TrmxHintCardFit.lineStarts(new int[] {20, 300, 20}, 10, 100));
        assertEquals(0, TrmxHintCardFit.lineStarts(new int[0], 10, 100).length);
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
    public void aRailDownASideIsStoodBesideAndABarAcrossIsNot() {
        org.junit.Assert.assertArrayEquals(new int[] {0, 160}, TrmxHintCardFit.sideClearPx(2400, 2240, 2400));
        org.junit.Assert.assertArrayEquals(new int[] {170, 0}, TrmxHintCardFit.sideClearPx(2400, 10, 170));
        org.junit.Assert.assertArrayEquals(new int[] {0, 0}, TrmxHintCardFit.sideClearPx(1080, 16, 1064));
    }
}
