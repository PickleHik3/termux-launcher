package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.ChromeEdgeRule;
import com.termux.app.look.TrmxSurface;

import org.junit.Test;

public class DockedSheetTest {

    /**
     * The bar's glass is the sheet behind the keyboard only Docked in a row, the bar shown, the
     * keyboard wearing plain glass in the stack, no rows drawn there and Android 13 or later; and
     * one sheet draws no hairline where the keyboard meets the bar.
     */
    @Test
    public void theBarsGlassIsTheSheetOnlyWhereOnePictureCanHoldTheKeyboard() {
        int t = DockedSheet.PATH_OUTLINE_SDK;
        assertTrue(DockedSheet.sheetBehindKeyboard(true, false, true, true, false, t));
        assertFalse("Floating", DockedSheet.sheetBehindKeyboard(false, false, true, true, false, t));
        assertFalse("a rail", DockedSheet.sheetBehindKeyboard(true, true, true, true, false, t));
        assertFalse("the bar hidden", DockedSheet.sheetBehindKeyboard(true, false, false, true, false, t));
        assertFalse("a floating keyboard or the Display's bed",
            DockedSheet.sheetBehindKeyboard(true, false, true, false, false, t));
        assertFalse("rows in the stack", DockedSheet.sheetBehindKeyboard(true, false, true, true, true, t));
        assertFalse("Android 12", DockedSheet.sheetBehindKeyboard(true, false, true, true, false, t - 1));
        assertTrue(DockedSheet.keyboardSeam(true, false, false, 1f, false));
        assertFalse("one picture has no seam", DockedSheet.keyboardSeam(true, false, false, 1f, true));
    }

    @Test
    public void aRailMeetsOnlyTheKeyboardEndItsEdgeStandsOn() {
        // A 2400 px keyboard from x 0; a 200 px rail flush right meets the right end only.
        assertTrue(DockedSheet.railMeetsKeyboardEnd(false, 2200, 200, 0, 2400, 60f));
        assertFalse(DockedSheet.railMeetsKeyboardEnd(true, 2200, 200, 0, 2400, 60f));
        // Flush left, a pixel off by rounding: still meets.
        assertTrue(DockedSheet.railMeetsKeyboardEnd(true, 1, 200, 0, 2400, 60f));
        // The camera's room stands it in, still on the keyboard's rounded corner.
        assertTrue(DockedSheet.railMeetsKeyboardEnd(false, 2189, 200, 0, 2400, 60f));
        assertTrue(DockedSheet.railMeetsKeyboardEnd(true, 11, 200, 0, 2400, 60f));
        // Further in, on the flat of its top: meets neither end.
        assertFalse(DockedSheet.railMeetsKeyboardEnd(true, 146, 200, 0, 2400, 60f));
        assertFalse(DockedSheet.railMeetsKeyboardEnd(false, 146, 200, 0, 2400, 60f));
    }

    /**
     * Docked with the keyboard in the stack: the row squares both of the keyboard's top corners, a
     * rail only an end its edge meets (a rail pushed in by a cutout squares none); nothing under
     * Floating, a floating keyboard or a hidden bar (emulator, 2026-12-13).
     */
    @Test
    public void theBarSquaresTheKeyboardsTopWhereItStandsOnIt() {
        assertTrue("the row", DockedSheet.barSquaresKeyboardTop(true, false, false, true, false));
        assertTrue("a rail at this end", DockedSheet.barSquaresKeyboardTop(true, true, false, true, true));
        assertFalse("a rail off this end", DockedSheet.barSquaresKeyboardTop(true, true, false, true, false));
        assertFalse("Floating", DockedSheet.barSquaresKeyboardTop(false, false, false, true, true));
        assertFalse("a floating keyboard", DockedSheet.barSquaresKeyboardTop(true, false, true, true, true));
        assertFalse("the bar hidden", DockedSheet.barSquaresKeyboardTop(true, false, false, false, true));
    }

    @Test
    public void docked_paletteOpen_hairlineBetweenPaletteAndRow() {
        assertTrue(DockedSheet.paletteSeam(true, false, true));
        assertFalse(DockedSheet.paletteSeam(true, false, false));
    }

    @Test
    public void floatingOrRail_noPaletteHairline() {
        assertFalse(DockedSheet.paletteSeam(false, false, true));
        assertFalse(DockedSheet.paletteSeam(true, true, true));
    }

    @Test
    public void docked_keyboardUnderTheBar_hairlineAlongBarBottom() {
        assertTrue(DockedSheet.keyboardSeam(true, false, false, 1f));
        assertTrue("a sliver of the keyboard still under the bar", DockedSheet.keyboardSeam(true, false, false, 0.01f));
        // None of the keyboard drawn (or the phone's keyboard up, which is not the launcher's): none.
        assertFalse(DockedSheet.keyboardSeam(true, false, false, 0f));
    }

    @Test
    public void keyboardHairline_notForFloatingFormRailOrFloatingKeyboard() {
        assertFalse(DockedSheet.keyboardSeam(false, false, false, 1f));
        assertFalse(DockedSheet.keyboardSeam(true, true, false, 1f));
        assertFalse(DockedSheet.keyboardSeam(true, false, true, 1f));
    }

    /**
     * Parity with the keyboard's travel: for every reveal a show, a fall and the rests draw
     * ({@link com.termux.app.place.StackScene#keyboardTranslationPx}), the seam read back off the
     * stack's translation shows exactly while the reveal is above 0, so the line stays on for the
     * whole fall instead of going when the keyboard starts down.
     */
    @Test
    public void keyboardSeam_showsExactlyWhileTheRevealIsAboveZero() {
        int keys = 812;
        float[] reveals = {0f, 0.002f, 0.1f, 0.37f, 0.5f, 0.93f, 0.999f, 1f};
        for (boolean up : new boolean[] {true, false}) {
            for (float reveal : reveals) {
                float translation = com.termux.app.place.StackScene.keyboardTranslationPx(reveal, keys);
                // Up (a show) or going down (a fall): the down keyboard stays laid out.
                float read = DockedSheet.keyboardReveal(up, up ? 0 : keys, keys, translation);
                assertEquals("up=" + up + " reveal=" + reveal, reveal > 0f,
                    DockedSheet.keyboardSeam(true, false, false, read));
            }
        }
        // Settled down: the down rest's translation is the keys' height, nothing under the bar.
        float down = com.termux.app.place.StackScene.restKeyboardDownPx(
            com.termux.app.place.StackEnd.PAGE_KEYBOARD_DOWN, keys, keys);
        assertFalse(DockedSheet.keyboardSeam(true, false, false,
            DockedSheet.keyboardReveal(false, keys, keys, down)));
        // Down and not laid out: no keyboard is drawn at all.
        assertFalse(DockedSheet.keyboardSeam(true, false, false,
            DockedSheet.keyboardReveal(false, 0, keys, 0f)));
        // Settled up.
        assertTrue(DockedSheet.keyboardSeam(true, false, false,
            DockedSheet.keyboardReveal(true, 0, keys, 0f)));
    }

    @Test
    public void docked_keyboardWearsTheBarsLook_floatingKeepsItsOwn() {
        assertEquals(TrmxSurface.CONTROL_BAR, DockedSheet.keyboardLook(true, false));
        assertEquals(TrmxSurface.KEYBOARD, DockedSheet.keyboardLook(false, false));
        // A floating keyboard is a card of its own under either Form.
        assertEquals(TrmxSurface.KEYBOARD, DockedSheet.keyboardLook(true, true));
    }

    @Test
    public void docked_keyboardTopEdgeIsPlain_otherEdgesAsTheModelSays() {
        int model = ChromeEdgeRule.TOP | ChromeEdgeRule.LEFT;
        assertEquals(ChromeEdgeRule.LEFT, DockedSheet.keyboardRimEdges(true, model));
        assertEquals(model, DockedSheet.keyboardRimEdges(false, model));
        assertEquals(ChromeEdgeRule.NONE, DockedSheet.keyboardRimEdges(true, ChromeEdgeRule.TOP));
    }
}
