package com.termux.app.place;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.LayoutStyle;

import org.junit.Test;

public class ArrangementStyleWatchTest {

    /** The Dock card's Form to Floating moves the held arrangements, and its Undo moves them back. */
    @Test public void theFirstReadAndEveryChangeMove() {
        ArrangementStyleWatch watch = new ArrangementStyleWatch();
        assertTrue(watch.moved(LayoutStyle.DOCKED));
        assertFalse(watch.moved(LayoutStyle.DOCKED));
        assertTrue(watch.moved(LayoutStyle.FLOATING));
        assertFalse(watch.moved(LayoutStyle.FLOATING));
        assertTrue(watch.moved(LayoutStyle.DOCKED));
    }
}
