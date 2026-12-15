package com.termux.app.chrome.wallpaper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The wallpaper's steps in the one Undo journal: one per pick, undone newest first, engine events honoured. */
public class WallpaperStepsTest {

    private static WallpaperSteps.Back logging(List<String> log, String name) {
        return () -> {
            log.add(name);
            return true;
        };
    }

    @Test public void eachPickIsOneJournalStepUndoneNewestFirst() {
        EditJournal journal = new EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        List<String> log = new ArrayList<>();
        steps.record(WallpaperSteps.Kind.PHOTO, logging(log, "a"));
        steps.record(WallpaperSteps.Kind.OTHER, logging(log, "video"));
        assertEquals(2, journal.size());
        assertTrue(journal.undo());
        assertEquals("video", log.get(0));
        assertEquals(1, steps.size());
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(2, log.size());
        assertEquals("a", log.get(1));
        assertEquals(0, steps.size());
        assertEquals("Revert is no step of its own", 0, journal.size());
        assertFalse(journal.canUndo());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
    }

    @Test public void noJournalKeepsNothing() {
        WallpaperSteps steps = new WallpaperSteps();
        assertEquals(0L, steps.record(WallpaperSteps.Kind.PHOTO, () -> true));
        assertEquals(0, steps.size());
    }

    @Test public void aRefusedUndoKeepsTheStep() {
        EditJournal journal = new EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        steps.record(WallpaperSteps.Kind.PHOTO, () -> false);
        assertFalse(journal.undo());
        assertEquals(1, steps.size());
    }

    @Test public void anAbandonedPreviewDropsOnlyPhotoSteps() {
        EditJournal journal = new EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        List<String> log = new ArrayList<>();
        steps.record(WallpaperSteps.Kind.PHOTO, logging(log, "a"));
        steps.record(WallpaperSteps.Kind.OTHER, logging(log, "clock"));
        steps.record(WallpaperSteps.Kind.PHOTO, logging(log, "b"));
        steps.abandoned();
        assertEquals(1, steps.size());
        // The journal prunes the dead photo entries: the next Undo is the clock's.
        assertTrue(journal.undo());
        assertEquals("clock", log.get(0));
        assertFalse(journal.canUndo());
    }

    @Test public void theEnginesDroppedCandidateTakesTheOldestPhotoStep() {
        EditJournal journal = new EditJournal();
        WallpaperSteps steps = new WallpaperSteps();
        steps.attach(journal);
        List<String> log = new ArrayList<>();
        steps.record(WallpaperSteps.Kind.OTHER, logging(log, "clock"));
        steps.record(WallpaperSteps.Kind.PHOTO, logging(log, "a"));
        steps.record(WallpaperSteps.Kind.PHOTO, logging(log, "b"));
        steps.dropped();
        assertEquals(2, steps.size());
        assertTrue(journal.undo());
        assertTrue(journal.undo());
        assertEquals("b", log.get(0));
        assertEquals("clock", log.get(1));
    }
}
