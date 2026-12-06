package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.ChromeEdgeRule;
import com.termux.app.look.TerlSurface;

import org.junit.Test;

public class DockedSheetTest {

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
    public void docked_keyboardUp_hairlineAlongBarBottom() {
        assertTrue(DockedSheet.keyboardSeam(true, false, true, false));
        // Keyboard down (or the phone's keyboard up, which is not the launcher's): none.
        assertFalse(DockedSheet.keyboardSeam(true, false, false, false));
    }

    @Test
    public void keyboardHairline_notForFloatingFormRailOrFloatingKeyboard() {
        assertFalse(DockedSheet.keyboardSeam(false, false, true, false));
        assertFalse(DockedSheet.keyboardSeam(true, true, true, false));
        assertFalse(DockedSheet.keyboardSeam(true, false, true, true));
    }

    @Test
    public void docked_keyboardWearsTheBarsLook_floatingKeepsItsOwn() {
        assertEquals(TerlSurface.CONTROL_BAR, DockedSheet.keyboardLook(true, false));
        assertEquals(TerlSurface.KEYBOARD, DockedSheet.keyboardLook(false, false));
        // A floating keyboard is a card of its own under either Form.
        assertEquals(TerlSurface.KEYBOARD, DockedSheet.keyboardLook(true, true));
    }

    @Test
    public void docked_keyboardTopEdgeIsPlain_otherEdgesAsTheModelSays() {
        int model = ChromeEdgeRule.TOP | ChromeEdgeRule.LEFT;
        assertEquals(ChromeEdgeRule.LEFT, DockedSheet.keyboardRimEdges(true, model));
        assertEquals(model, DockedSheet.keyboardRimEdges(false, model));
        assertEquals(ChromeEdgeRule.NONE, DockedSheet.keyboardRimEdges(true, ChromeEdgeRule.TOP));
    }
}
