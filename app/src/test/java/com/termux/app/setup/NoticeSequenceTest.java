package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The order of the one-time notices on Home. */
public class NoticeSequenceTest {

    @Test
    public void homeArrivalWithEveryNoticeDue() {
        assertEquals(NoticeSequence.Next.RESET_CARD, NoticeSequence.onHomeArrival(true, true, true, true));
        assertEquals(NoticeSequence.Next.GLASS_NUDGE, NoticeSequence.onHomeArrival(false, true, true, true));
        assertEquals(NoticeSequence.Next.TRMX_EDITION, NoticeSequence.onHomeArrival(false, false, true, true));
        assertEquals(NoticeSequence.Next.EXTRA_KEYS_NOTICE, NoticeSequence.onHomeArrival(false, false, false, true));
        assertEquals(NoticeSequence.Next.NONE, NoticeSequence.onHomeArrival(false, false, false, false));
    }

    @Test
    public void resetCardOpenDefersExtraKeysNotice() {
        NoticeSequence sequence = new NoticeSequence();
        assertFalse(sequence.extraKeysBlocked(false));
        sequence.resetCardOpened();
        // The editor is still opening, then up: the notice stays away from it.
        assertTrue(sequence.extraKeysBlocked(false));
        assertTrue(sequence.extraKeysBlocked(true));
        // It closed: the notice is asked again and may show.
        assertTrue(sequence.onEditorClosed());
        assertFalse(sequence.extraKeysBlocked(false));
        assertFalse(sequence.onEditorClosed());
    }

    @Test
    public void aHoldWhoseEditorNeverCameIsLetGoOnResume() {
        NoticeSequence sequence = new NoticeSequence();
        sequence.resetCardOpened();
        sequence.onResume(false);
        assertFalse(sequence.extraKeysBlocked(false));
    }

    @Test
    public void resumeWhileEditorIsOpenKeepsHold() {
        NoticeSequence sequence = new NoticeSequence();
        sequence.resetCardOpened();
        assertTrue(sequence.extraKeysBlocked(true));
        sequence.onResume(true);
        assertTrue(sequence.extraKeysBlocked(true));
        assertTrue(sequence.onEditorClosed());
        assertFalse(sequence.extraKeysBlocked(false));
    }

    /** Trmx's edit mode is an editor too: leaving it asks for the notice with no other resume. */
    @Test
    public void resetOpenThenLeaveEditMode() {
        NoticeSequence sequence = new NoticeSequence();
        sequence.resetCardOpened();
        assertTrue(sequence.extraKeysBlocked(false));
        assertTrue(sequence.extraKeysBlocked(true));
        assertTrue(sequence.onEditorClosed());
        assertFalse(sequence.extraKeysBlocked(false));
    }

    @Test
    public void dockEditorOpenedFromSettingsDefersMigrationNotice() {
        NoticeSequence sequence = new NoticeSequence();
        // Nothing waits when the editor is not up, and nothing is owed on a close.
        assertFalse(sequence.extraKeysBlockedByDockEditor(false));
        assertFalse(sequence.onDockEditorClosed());
        // Opened from Settings while the notice is due: it waits, and Done offers it again once.
        assertTrue(sequence.extraKeysBlockedByDockEditor(true));
        assertTrue(sequence.onDockEditorClosed());
        assertFalse(sequence.extraKeysBlockedByDockEditor(false));
        assertFalse(sequence.onDockEditorClosed());
    }

    @Test
    public void dockWaitRetriesOnEditModeExit() {
        NoticeSequence sequence = new NoticeSequence();
        // The Dock is edited in edit mode: a notice that waited for it is asked again when edit mode is left.
        assertTrue(sequence.extraKeysBlockedByDockEditor(true));
        assertTrue(sequence.onEditModeLeft());
        assertFalse(sequence.onEditModeLeft());
        // Leaving with nothing held asks nothing; a reset card's hold is let go the same way.
        sequence.resetCardOpened();
        assertTrue(sequence.extraKeysBlocked(true));
        assertTrue(sequence.onEditModeLeft());
        assertFalse(sequence.extraKeysBlocked(false));
    }
}
