package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyboardHandleMenuTest {

    @Test
    public void narrowViewportAtLargeFontScale() {
        int viewport = 400;
        int gap = 4;
        int fixed = 90;
        int budget = KeyboardHandleMenu.labelBudget(viewport, 2, gap, fixed);
        int width = 2 * (fixed + budget) + gap;
        assertTrue("both pills fit the viewport", width <= viewport);
        // Placed, the capsule starts inside the viewport and ends inside it.
        int left = KeyboardHandleMenu.fitLeft(350, width, 0, viewport);
        assertTrue(left >= 0 && left + width <= viewport);
    }

    @Test
    public void aViewportTooSmallForThePillsStillGivesANonNegativeBudget() {
        assertEquals(0, KeyboardHandleMenu.labelBudget(100, 2, 4, 90));
        assertEquals(0, KeyboardHandleMenu.labelBudget(100, 0, 4, 90));
    }
}
