package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyboardSheetLookTest {

    private static final float EPS = 1e-4f;

    @Test
    public void shutDrawerLeavesTheKeyboardItsOwnLook() {
        assertEquals(0f, KeyboardSheetLook.glassFraction(true, 0f), EPS);
    }

    @Test
    public void theLookFollowsTheDrawersFractionWithNoStepAtEitherEnd() {
        float prev = 0f;
        for (int i = 1; i <= 10; i++) {
            float f = KeyboardSheetLook.glassFraction(true, i / 10f);
            assertTrue(f >= prev);
            assertTrue(f - prev <= 0.1001f);
            prev = f;
        }
        assertEquals(1f, prev, EPS);
    }

    @Test
    public void aKeyboardThatIsDownWearsNothing() {
        assertEquals(0f, KeyboardSheetLook.glassFraction(false, 1f), EPS);
    }

    @Test
    public void nonsenseFractionIsHeldInRange() {
        assertEquals(1f, KeyboardSheetLook.glassFraction(true, 3f), EPS);
        assertEquals(0f, KeyboardSheetLook.glassFraction(true, -1f), EPS);
        assertEquals(0f, KeyboardSheetLook.glassFraction(true, Float.NaN), EPS);
    }

    @Test
    public void dimFollowsTheDrawersDimAtTheGlassFraction() {
        // The drawer's own dim at full progress (0x54), none while the glass is not worn.
        assertEquals(0x54, KeyboardSheetLook.dimAlpha(1f, 1f));
        assertEquals(0, KeyboardSheetLook.dimAlpha(0f, 1f));
        assertEquals(0, KeyboardSheetLook.dimAlpha(1f, 0f));
        assertEquals(Math.round(0x54 * 0.5f), KeyboardSheetLook.dimAlpha(0.5f, 1f));
        assertEquals(0x54 / 2, KeyboardSheetLook.dimAlpha(1f, 0.5f), 1);
        assertEquals(0, KeyboardSheetLook.dimAlpha(Float.NaN, 1f));
    }

    /**
     * Docked with the Dock standing on the keyboard: the Dock's bottom is square, so the
     * keyboard's top is too, with no wallpaper wedge between them (emulator, 2026-12-13). The
     * drawer's sheet hides the Dock, and the keyboard is its own card again.
     */
    @Test
    public void aKeyboardUnderTheDockedDockIsSquareAtItsTop() {
        KeyboardShape.Clip slice = KeyboardShape.docked(63f, false);
        KeyboardShape.Clip under = KeyboardSheetLook.outline(slice, false, true, true);
        assertEquals(0f, under.topLeft, EPS);
        assertEquals(0f, under.topRight, EPS);
        KeyboardShape.Clip sheet = KeyboardSheetLook.outline(slice, true, true, true);
        assertEquals(63f, sheet.topLeft, EPS);
        org.junit.Assert.assertSame(slice, KeyboardSheetLook.outline(slice, false, false, false));
        org.junit.Assert.assertNull(KeyboardSheetLook.outline(null, false, true, true));
        // A rail on the right stands on the keyboard's right end only (emulator, landscape).
        KeyboardShape.Clip rail = KeyboardSheetLook.outline(slice, false, false, true);
        assertEquals(63f, rail.topLeft, EPS);
        assertEquals(0f, rail.topRight, EPS);
    }

    @Test
    public void theKeyboardKeepsItsOwnClipWithoutTheSheet() {
        KeyboardShape.Clip slice = KeyboardShape.docked(63f, false);
        org.junit.Assert.assertSame(slice, KeyboardSheetLook.outline(slice, false, false, false));
        KeyboardShape.Clip card = KeyboardShape.card(40f);
        org.junit.Assert.assertSame(card, KeyboardSheetLook.outline(card, true, false, false));
    }

    @Test
    public void theSheetDressesTheFloatingFrameNotTheKeysHost() {
        Object keys = "keys";
        Object frame = "frame";
        assertEquals(frame, KeyboardSheetLook.dressTarget(keys, frame, true));
        assertEquals(keys, KeyboardSheetLook.dressTarget(keys, frame, false));
        assertEquals("no frame yet, nothing wears it", null,
            KeyboardSheetLook.dressTarget(keys, null, true));
    }
}
