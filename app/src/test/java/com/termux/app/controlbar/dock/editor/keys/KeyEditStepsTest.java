package com.termux.app.controlbar.dock.editor.keys;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.journal.EditJournal;
import com.termux.app.terminal.inappkeyboard.KeyEdits;

import org.junit.Test;

/** The key card's changes are edit mode's Undo steps, and Revert puts back what the visit opened with. */
public class KeyEditStepsTest {

    private KeyEdits mStored = KeyEdits.NONE.with("Char:q", 0, "esc");

    private final KeyEditSteps mSteps = new KeyEditSteps(new KeyEditSteps.Store() {
        @NonNull @Override public KeyEdits read() {
            return mStored;
        }

        @Override public void write(@NonNull KeyEdits edits) {
            mStored = edits;
        }
    });

    @Test
    public void undoTakesBackOneChangeAndRevertTheVisit() {
        EditJournal journal = new EditJournal();
        mSteps.attach(journal);
        KeyEdits opened = mStored;
        KeyEdits first = opened.with("Char:r", 7, KeyEdits.toolKey("pane.split"));
        mSteps.change(first);
        mSteps.change(first.with("Char:r", 8, KeyEdits.NOTHING));

        assertTrue(journal.undo());
        assertEquals(first, mStored);

        mSteps.change(first.reset("Char:r"));
        journal.revert();
        assertEquals(opened, mStored);
    }

    @Test
    public void undoAfterTheRevertButtonBringsTheKeysBack() {
        EditJournal journal = new EditJournal();
        mSteps.attach(journal);
        KeyEdits opened = mStored;
        KeyEdits edited = opened.with("Char:r", 0, "esc");
        mSteps.change(edited);

        journal.revertAsStep();
        assertEquals(opened, mStored);
        assertTrue(journal.undo());
        assertEquals(edited, mStored);
    }

    @Test
    public void undoAndRevertReachAcrossARebuiltWindow() {
        EditJournal journal = new EditJournal();
        mSteps.attach(journal);
        KeyEdits opened = mStored;
        KeyEdits first = opened.with("Char:r", 0, "esc");
        mSteps.change(first);
        mSteps.change(first.with("Char:r", 8, KeyEdits.NOTHING));

        // The window is rebuilt: the journal goes as text, the steps are parked, and the new
        // window's own steps attach to the restored journal.
        String saved = journal.save();
        mSteps.park();
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        KeyEditSteps after = new KeyEditSteps(mSteps.store());
        after.attach(rebuilt);

        assertTrue(rebuilt.undo());
        assertEquals(first, mStored);
        rebuilt.revert();
        assertEquals(opened, mStored);
    }

    @Test
    public void aChangeThatChangesNothingIsNoStep() {
        EditJournal journal = new EditJournal();
        mSteps.attach(journal);
        mSteps.change(mStored);
        assertEquals(0, journal.size());
    }
}
