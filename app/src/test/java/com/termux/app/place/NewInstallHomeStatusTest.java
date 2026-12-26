package com.termux.app.place;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.page.PageKind;
import com.termux.app.place.layout.LayoutKind;
import com.termux.app.place.layout.Layouts;
import com.termux.app.place.layout.LayoutsJson;

import org.junit.Test;

/**
 * Home's status bar is stored hidden on a new install, and what the appearance reset folds is a
 * new install's: a release from before 2.0 brought back finds what it would have written.
 */
public class NewInstallHomeStatusTest {

    @Test public void aNewInstallWritesHomesStatusHiddenInBothOrientationsAndNothingElse() {
        String[] keys = PlaceLayoutUpgrade.newInstallHiddenHomeStatusKeys();
        assertEquals(PlaceOrientation.values().length, keys.length);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            String key = LayoutKeys.kindKey(PageKind.HOME, orientation, Element.STATUS);
            boolean held = false;
            for (String k : keys) held |= k.equals(key);
            assertTrue(key, held);
        }
    }

    @Test public void theAppearanceResetFoldsHomeHiddenAndTheTerminalLeftToItsDefault() {
        Layouts fresh = LayoutReset.newInstall(Layouts.shipped(), null, 360);
        for (PlaceOrientation orientation : PlaceOrientation.values()) {
            assertEquals(Boolean.FALSE, fresh.kind(LayoutKind.HOME).orientation(orientation)
                .get(LayoutsJson.dressField(Element.STATUS)));
            assertNull(fresh.kind(LayoutKind.TERMINAL).orientation(orientation)
                .get(LayoutsJson.dressField(Element.STATUS)));
        }
    }
}
