package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.editmode.EditSession;

import org.junit.Test;

/** Which of edit mode's rows the display's own settings answer. */
public class DisplayInputSettingsTest {

    @Test
    public void itOwnsOnlyTheDisplayTabsKeys() {
        assertTrue(DisplayInputSettings.owns(EditSession.Keyed.DISPLAY_SCALE));
        assertTrue(DisplayInputSettings.owns(EditSession.Keyed.TOUCH_MODE));
        assertFalse(DisplayInputSettings.owns(EditSession.Keyed.MARGIN));
    }
}
