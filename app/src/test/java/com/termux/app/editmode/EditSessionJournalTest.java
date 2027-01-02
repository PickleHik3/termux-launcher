package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.edit.DockEditSession;
import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.journal.EditJournal;
import com.termux.app.look.MemoryLookStore;
import com.termux.app.look.StoredTrmxLookStore;
import com.termux.app.look.TrmxLookStore;
import com.termux.app.look.TrmxProperty;
import com.termux.app.look.TrmxSurface;

import androidx.annotation.NonNull;

import org.junit.Test;

/** EditSession and DockEditSession report to one journal, which orders their Undo. */
public class EditSessionJournalTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static final TrmxSurface KEYBOARD = TrmxSurface.KEYBOARD;
    private static final TrmxProperty OPACITY = TrmxProperty.OPACITY;
    private static final TrmxProperty BLUR = TrmxProperty.BLUR;
    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    private final TrmxLookStore store = new StoredTrmxLookStore(new MemoryLookStore());
    private final EditJournal journal = new EditJournal();

    private void drag(EditSession session, TrmxProperty property, int value) {
        session.dragStarted(KEYBOARD, property);
        session.set(KEYBOARD, property, value);
        session.dragEnded(KEYBOARD, property);
    }

    private static final class Dock {
        // The Terminal as one row with room to add keys: the shipped rows fill their cells.
        final DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false).with(T, DockLayout.of(java.util.Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, java.util.Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("home")), 0, C))))));
        DockLayouts live = shipped;
        boolean refuse;
        final DockEditSession session = new DockEditSession(shipped, shipped,
            new DockEditSession.Sink() {
                @Override public boolean save(@NonNull DockLayouts layouts) {
                    if (refuse) return false;
                    live = layouts;
                    return true;
                }

                @NonNull @Override public DockLayouts live() {
                    return live;
                }
            });

        void addKey(String name) {
            assertEquals(null, session.apply(
                DockEdit.add(session.current(), T, 0, 0, DockButton.of(DockAct.key(name)))));
        }
    }

    @Test
    public void looksAndDockStepsUndoInTheOrderTheyWereMade() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);

        drag(looks, OPACITY, 40);
        dock.addKey("esc");
        drag(looks, BLUR, 7);
        dock.addKey("tab");
        assertEquals(4, journal.size());

        assertTrue(journal.undo());   // the second Dock key
        assertEquals(1, dock.session.changes());
        assertEquals(7, store.value(KEYBOARD, BLUR));
        assertTrue(journal.undo());   // the Blur drag
        assertFalse(store.holdsOwn(KEYBOARD, BLUR));
        assertEquals(40, store.value(KEYBOARD, OPACITY));
        assertTrue(journal.undo());   // the first Dock key
        assertEquals(0, dock.session.changes());
        assertTrue(journal.undo());   // the Opacity drag
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
        assertFalse(journal.undo());
    }

    @Test
    public void aSettingWrittenFromOutsideStaysAndItsStepIsSkipped() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);

        drag(looks, OPACITY, 40);
        dock.addKey("esc");
        store.setOwn(KEYBOARD, OPACITY, 20);   // launcherctl, terl.conf, Settings...

        assertEquals(1, journal.size());
        assertTrue(journal.undo());
        assertEquals(0, dock.session.changes());
        assertFalse(journal.undo());
        assertEquals(20, store.value(KEYBOARD, OPACITY));
    }

    @Test
    public void theSessionsOwnButtonsStillWorkAndTheJournalSkipsWhatTheyTook() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        drag(looks, OPACITY, 40);
        drag(looks, BLUR, 7);

        looks.undo();

        assertEquals(1, journal.size());
        assertTrue(journal.undo());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
    }

    @Test
    public void revertPutsEveryDomainBackAndLeavesNoStep() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        drag(looks, OPACITY, 40);
        dock.addKey("esc");

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
        assertFalse(dock.session.dirty());
        // The journal's Revert is no step of any domain: the history ends at the start.
        assertEquals(0, journal.size());
        assertFalse(journal.undo());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
        assertFalse(dock.session.dirty());
    }

    @Test
    public void undoAfterTheRevertButtonBringsLooksAndDockBack() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        drag(looks, OPACITY, 40);
        dock.addKey("esc");
        DockLayouts edited = dock.live;

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
        assertEquals(dock.shipped, dock.live);
        assertEquals(0, looks.changeCount());
        assertEquals(0, journal.changes());

        assertTrue(journal.undo());
        assertEquals(40, store.value(KEYBOARD, OPACITY));
        assertEquals(edited, dock.live);
        assertTrue("the steps before it can still be undone", journal.undo());
        assertEquals(dock.shipped, dock.live);
        assertTrue(journal.undo());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));
    }

    @Test
    public void aRevertThatPutsTheDockBackLeavesNoStepAndNothingToUndoOrRevert() {
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        dock.addKey("esc");
        dock.addKey("tab");
        assertEquals(2, journal.size());

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals(0, journal.size());
        assertFalse(journal.canUndo());
        assertFalse(dock.session.dirty());
        assertEquals(0, dock.session.changes());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
    }

    @Test
    public void theJournalIsBoundedAcrossDomains() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        for (int i = 0; i < EditJournal.MAX_ENTRIES + 3; i++) drag(looks, OPACITY, 10 + i);

        assertEquals(EditJournal.MAX_ENTRIES, journal.size());
        int undone = 0;
        while (journal.undo()) undone++;
        assertEquals(EditJournal.MAX_ENTRIES, undone);
    }

    @Test
    public void theOrderOfLooksStepsSurvivesARebuildThroughTheSessionCarry() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        drag(looks, OPACITY, 40);
        dock.addKey("esc");
        drag(looks, BLUR, 7);

        String carry = looks.save();
        assertNotNull(carry);

        EditJournal rebuiltJournal = new EditJournal();
        EditSession rebuilt = EditSession.restore(carry, store, null, null);
        assertNotNull(rebuilt);
        rebuilt.attachJournal(rebuiltJournal);

        // The Dock's in-memory step is gone with the pane; the looks' two stay, in order.
        assertEquals(2, rebuiltJournal.size());
        assertTrue(rebuiltJournal.undo());
        assertFalse(store.holdsOwn(KEYBOARD, BLUR));
        assertEquals(40, store.value(KEYBOARD, OPACITY));
        assertTrue(rebuiltJournal.undo());
        assertFalse(store.holdsOwn(KEYBOARD, OPACITY));

        // A step made after the rebuild gets a token that never collides with a carried one.
        drag(rebuilt, OPACITY, 55);
        drag(rebuilt, BLUR, 9);
        assertEquals(2, rebuiltJournal.size());
    }

    @Test
    public void aCarryWithoutAJournalLeavesAnAttachedJournalEmpty() {
        EditSession looks = EditSession.begin(store);
        drag(looks, OPACITY, 40);
        String carry = looks.save();

        EditSession rebuilt = EditSession.restore(carry, store, null, null);
        rebuilt.attachJournal(journal);

        assertEquals(0, journal.size());
        assertTrue(rebuilt.canUndo());
    }

    @Test
    public void theDocksOwnBoundIsKeptAndItsOldestStepIsForgottenByTheJournal() {
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        for (int i = 0; i < DockEditSession.MAX_UNDO_STEPS + 3; i++) {
            dock.session.apply(DockEdit.setSteady(dock.session.current(), T, i % 2 == 0));
        }
        assertTrue(journal.size() <= DockEditSession.MAX_UNDO_STEPS);
        assertEquals(dock.session.changes(), journal.size());
    }

    @Test
    public void rejectedDockRevertKeepsUndoThroughTheRealAdapter() {
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        dock.addKey("esc");
        dock.refuse = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        assertTrue(dock.session.dirty());
        assertEquals(1, journal.size());
        dock.refuse = false;
        assertTrue(journal.undo());
        assertFalse(dock.session.dirty());
    }

    @Test
    public void dockJoinStopsAtInterveningLookStep() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        Object key = new Object();
        assertEquals(null, dock.session.applyJoining(
            DockEdit.add(dock.session.current(), T, 0, 0, DockButton.of(DockAct.key("a"))), key));
        drag(looks, OPACITY, 40);

        assertEquals(null, dock.session.applyJoining(
            DockEdit.add(dock.session.current(), T, 0, 0, DockButton.of(DockAct.key("b"))), key));

        // Two Dock steps with the look between them, not one joined step.
        assertEquals(2, dock.session.changes());
        assertEquals(3, journal.size());
        assertTrue(journal.undo());
        assertEquals(1, dock.session.changes());
        assertEquals(40, store.value(KEYBOARD, OPACITY));
    }

    @Test
    public void detachedDockCannotBeUndoneByOldJournal() {
        Dock dock = new Dock();
        dock.session.attachJournal(journal);
        dock.addKey("esc");

        dock.session.attachJournal(null);
        dock.addKey("tab");

        assertEquals(0, journal.size());
        assertFalse(journal.undo());
        assertEquals(2, dock.session.changes());
    }

    @Test
    public void resavingBeforeAttachmentPreservesJournalOrder() {
        EditSession looks = EditSession.begin(store);
        looks.attachJournal(journal);
        drag(looks, OPACITY, 40);
        drag(looks, BLUR, 7);

        EditSession restored = EditSession.restore(looks.save(), store, null, null);
        assertNotNull(restored);
        String again = restored.save();
        assertNotNull(again);

        EditJournal third = new EditJournal();
        EditSession rebuilt = EditSession.restore(again, store, null, null);
        assertNotNull(rebuilt);
        rebuilt.attachJournal(third);
        assertEquals(2, third.size());
        assertTrue(third.undo());
        assertFalse(store.holdsOwn(KEYBOARD, BLUR));
    }
}
