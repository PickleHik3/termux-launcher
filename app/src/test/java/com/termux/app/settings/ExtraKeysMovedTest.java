package com.termux.app.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.TermuxActivity;
import com.termux.app.fragments.settings.termux.SettingsEditorDoors;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class ExtraKeysMovedTest {

    @Test public void everyDoorIntoTheOldEditorOpensTheDockEditorOnlyUnderTerl() {
        assertTrue(ExtraKeysMoved.opensDockEditor(true));
        assertFalse(ExtraKeysMoved.opensDockEditor(false));
    }

    @Test public void theNoticeIsDueOnlyWithTerlOnTheStripOnAndNotSettled() {
        assertTrue(ExtraKeysMoved.noticeDue(true, true, false));
        assertFalse("terl off", ExtraKeysMoved.noticeDue(false, true, false));
        assertFalse("the strip was off", ExtraKeysMoved.noticeDue(true, false, false));
        assertFalse("settled by dismiss or the action", ExtraKeysMoved.noticeDue(true, true, true));
        assertFalse("a new install", ExtraKeysMoved.noticeDue(true, false, false));
    }

    @Test public void settingsArrangeTheDockThroughTheKeysEditorDoor() {
        Context context = ApplicationProvider.getApplicationContext();
        Intent intent = SettingsEditorDoors.dockEditorIntent(context);
        assertEquals(TermuxActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue(intent.getBooleanExtra(TermuxActivity.EXTRA_EDIT_EXTRA_KEYS, false));
    }

    /** The notice is asked again when Home comes to the front and when the reset card settles. */
    @Test public void retriesWhenHomeBecomesEligible() {
        // Resumed on a Workspace: not shown there, shown once Home is in front.
        assertFalse(ExtraKeysMoved.mayShowNow(true, false, false, false, false));
        assertTrue(ExtraKeysMoved.mayShowNow(true, true, false, false, false));
        // Resumed on Home with the Appearance reset card due: waits, then shows once it settles.
        assertFalse(ExtraKeysMoved.mayShowNow(true, true, true, false, false));
        assertTrue(ExtraKeysMoved.mayShowNow(true, true, false, false, false));
        // Never over the wizard or its cards, and never again once settled.
        assertFalse(ExtraKeysMoved.mayShowNow(true, true, false, true, false));
        assertFalse(ExtraKeysMoved.mayShowNow(true, true, false, false, true));
        assertFalse(ExtraKeysMoved.mayShowNow(false, true, false, false, false));
    }
}
