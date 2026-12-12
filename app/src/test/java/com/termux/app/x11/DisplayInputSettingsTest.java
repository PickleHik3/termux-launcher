package com.termux.app.x11;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.editmode.EditSession;
import com.termux.app.place.PlaceLayout.KeyboardMode;

import org.junit.Test;

/** The Display tab's keyboard row speaks for both orientations and keeps them apart when they differ. */
public class DisplayInputSettingsTest {

    @Test
    public void oneValueWhileTheOrientationsAgree() {
        assertEquals(DisplayInputSettings.MODE_RESIZE,
            DisplayInputSettings.modeValue(KeyboardMode.RESIZE, KeyboardMode.RESIZE));
        assertArrayEquals(new KeyboardMode[] {KeyboardMode.RESIZE, KeyboardMode.RESIZE},
            DisplayInputSettings.modesOf(DisplayInputSettings.MODE_RESIZE));
    }

    /** An Undo back to two different modes puts each orientation back as it was. */
    @Test
    public void differingOrientationsRoundTrip() {
        String mixed = DisplayInputSettings.modeValue(KeyboardMode.OVERLAY, KeyboardMode.RESIZE);
        assertArrayEquals(new KeyboardMode[] {KeyboardMode.OVERLAY, KeyboardMode.RESIZE},
            DisplayInputSettings.modesOf(mixed));
        assertFalse("no chip reads as lit", mixed.equals(DisplayInputSettings.MODE_OVERLAY)
            || mixed.equals(DisplayInputSettings.MODE_RESIZE));
    }

    @Test
    public void itOwnsOnlyTheDisplayTabsKeys() {
        assertTrue(DisplayInputSettings.owns(EditSession.Keyed.DISPLAY_SCALE));
        assertTrue(DisplayInputSettings.owns(EditSession.Keyed.TOUCH_MODE));
        assertTrue(DisplayInputSettings.owns(EditSession.Keyed.DISPLAY_KEYBOARD_MODE));
        assertFalse(DisplayInputSettings.owns(EditSession.Keyed.MARGIN));
    }
}
