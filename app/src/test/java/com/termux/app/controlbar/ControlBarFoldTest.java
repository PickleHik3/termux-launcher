package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.place.KeyboardScene;

import org.junit.Test;

/** Home's top row folds away over the keyboard's own reveal (calm bar, "Keyboard up"). */
public class ControlBarFoldTest {

    private static final int KEYS = 600;

    /** Parity: the fold is the reveal the stack's translation was drawn from, on every frame. */
    @Test public void theFoldIsTheKeyboardsRevealOnEveryFrame() {
        for (int i = 0; i <= 20; i++) {
            float reveal = i / 20f;
            float translation = KeyboardScene.keyboardTranslationPx(reveal, KEYS);
            // Going up (the launcher's keyboard asked up) and going down (laid out, but down).
            assertEquals("up at " + reveal, reveal,
                ControlBarFold.fraction(true, false, 0, KEYS, translation), 1e-4f);
            assertEquals("down at " + reveal, reveal,
                ControlBarFold.fraction(false, false, KEYS, KEYS, translation), 1e-4f);
        }
    }

    /** Parity: at each rest the ride's fold is the form's settled end, so the layout never waits. */
    @Test public void eachRestFoldsToItsFormsEnd() {
        float downRest = KeyboardScene.keyboardTranslationPx(0f, KEYS);
        float upRest = KeyboardScene.keyboardTranslationPx(1f, KEYS);
        assertEquals(ControlBarFold.settled(false), ControlBarFold.fraction(false, false, KEYS, KEYS, downRest), 0f);
        assertEquals(ControlBarFold.settled(true), ControlBarFold.fraction(true, false, 0, KEYS, upRest), 0f);
        // The typing the form reads (ControlBarForm.of) is the fold's end.
        assertEquals(ControlBarForm.ONE_ROW, ControlBarForm.of(false, true, false));
        assertEquals(1f, ControlBarFold.settled(true), 0f);
        assertEquals(ControlBarForm.TWO_ROWS, ControlBarForm.of(false, false, false));
        assertEquals(0f, ControlBarFold.settled(false), 0f);
    }

    @Test public void theOneRowWithNoRevealToRideIsFolded() {
        // The phone's keyboard or the palette: the launcher's keyboard stays down.
        assertEquals(1f, ControlBarFold.fraction(false, true, KEYS, KEYS, KEYS), 0f);
    }

    @Test public void aKeyboardNotLaidOutHasNotFolded() {
        // Down and not laid out, the stack's translation is 0: that is no reveal.
        assertEquals(0f, ControlBarFold.fraction(false, false, 0, KEYS, 0f), 0f);
        // No keys known: the keyboard's state alone.
        assertEquals(1f, ControlBarFold.fraction(true, false, 0, 0, 0f), 0f);
        assertEquals(0f, ControlBarFold.fraction(false, false, 0, 0, 0f), 0f);
    }

    @Test public void aTranslationPastEitherRestIsHeld() {
        assertEquals(0f, ControlBarFold.fraction(false, false, KEYS, KEYS, KEYS + 200f), 0f);
        assertEquals(1f, ControlBarFold.fraction(true, false, 0, KEYS, -50f), 0f);
    }

    /** Parity: the fold's two heights are the morph's rooms for Home's two rows and its keyboard row. */
    @Test public void theFoldsEndsAreTheRoomsTheLayoutKeeps() {
        for (boolean az : new boolean[] {false, true}) {
            float two = ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME, az, true);
            float one = ControlBarMorph.roomDp(ControlBarMorph.State.KEYBOARD_UP, ControlBarPlacement.Place.HOME,
                az, true);
            assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME,
                az, true), ControlBarFold.heightPx(two, one, 0f), 0f);
            assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.ONE_ROW, ControlBarPlacement.Place.HOME,
                az, true), ControlBarFold.heightPx(two, one, 1f), 0f);
            // Only the top row goes: the app row's height stays.
            assertEquals(ControlBarPlacement.topRowDp(ControlBarPlacement.Place.HOME), two - one, 0f);
        }
    }

    @Test public void theTopRowFadesAsItCollapses() {
        assertEquals(1f, ControlBarFold.topRowAlpha(0f), 0f);
        assertEquals(0.5f, ControlBarFold.topRowAlpha(0.5f), 0f);
        assertEquals(0f, ControlBarFold.topRowAlpha(1f), 0f);
        assertEquals(98f, ControlBarFold.heightPx(120f, 76f, 0.5f), 0f);
    }

    /** The bounds change once each way: both rows' while the fold is off its form's end. */
    @Test public void theBoundsAreTheFormsOnlyAtItsEnd() {
        assertEquals(76f, ControlBarFold.boundsPx(120f, 76f, 1f, true), 0f);
        assertEquals(120f, ControlBarFold.boundsPx(120f, 76f, 0.4f, true), 0f);
        // The keyboard going down: the form is two rows at once; its bounds grow at the start.
        assertEquals(120f, ControlBarFold.boundsPx(120f, 120f, 1f, false), 0f);
        assertEquals(120f, ControlBarFold.boundsPx(120f, 120f, 0f, false), 0f);
        // The keyboard asked up, the fold not started: still both rows.
        assertEquals(120f, ControlBarFold.boundsPx(120f, 76f, 0f, true), 0f);
    }
}
