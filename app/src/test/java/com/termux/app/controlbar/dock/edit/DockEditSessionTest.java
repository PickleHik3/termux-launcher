package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** The editing session: steps apply at once, Undo and Revert walk back, a refusing store rolls a step back. */
public class DockEditSessionTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    /** The shipped sets with the Terminal as one row with room to add keys: the shipped rows fill theirs. */
    private final DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false).with(T, DockLayout.of(java.util.Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, java.util.Collections.singletonList(
                DockItem.button(DockButton.of(DockAct.key("home")), 0, C))))));
    private final List<DockLayouts> saved = new ArrayList<>();
    private boolean refuse;
    private DockLayouts live = shipped;

    private final DockEditSession.Sink sink = new DockEditSession.Sink() {
        @Override
        public boolean save(@NonNull DockLayouts layouts) {
            if (refuse) return false;
            saved.add(layouts);
            live = layouts;
            return true;
        }

        @NonNull
        @Override
        public DockLayouts live() {
            return live;
        }
    };

    private DockEditSession session() {
        return new DockEditSession(shipped, shipped, sink);
    }

    private static DockEdit.Result addKey(DockEditSession session, String name) {
        return DockEdit.add(session.current(), T, 0, 0, DockButton.of(DockAct.key(name)));
    }

    @Test
    public void aFreshSessionHasNothingToUndoAndIsNotDirty() {
        DockEditSession session = session();
        assertFalse(session.canUndo());
        assertEquals(0, session.changes());
        assertFalse(session.dirty());
        assertEquals(session.start(), session.current());
        assertNotNull(session.undo());
        assertNull(session.revert());
        assertTrue(saved.isEmpty());
    }

    @Test
    public void applySavesAtOnceAndCountsTheStep() {
        DockEditSession session = session();
        assertNull(session.apply(addKey(session, "esc")));
        assertEquals(1, session.changes());
        assertTrue(session.canUndo());
        assertTrue(session.dirty());
        assertEquals(1, saved.size());
        assertEquals(session.current(), saved.get(0));
    }

    @Test
    public void aRefusedOperationIsReturnedAndChangesNothing() {
        DockEditSession session = session();
        DockEdit.Result message = session.apply(DockEdit.remove(session.current(), T, DockEdit.Spot.of(9, 0, 0)));
        assertNotNull(message);
        assertEquals(0, session.changes());
        assertTrue(saved.isEmpty());
        assertNotNull(session.apply(null));
    }

    @Test
    public void aStepThatChangesNothingIsNotKept() {
        DockEditSession session = session();
        assertNull(session.apply(DockEdit.setSteady(session.current(), T, session.current().of(T).steady())));
        assertEquals(0, session.changes());
        assertTrue(saved.isEmpty());
    }

    @Test
    public void undoGoesBackStepByStepAndSavesEach() {
        DockEditSession session = session();
        session.apply(addKey(session, "esc"));
        DockLayouts afterFirst = session.current();
        session.apply(addKey(session, "tab"));
        assertEquals(2, session.changes());
        assertNull(session.undo());
        assertEquals(afterFirst, session.current());
        assertEquals(afterFirst, saved.get(saved.size() - 1));
        assertNull(session.undo());
        assertEquals(shipped, session.current());
        assertFalse(session.dirty());
        assertFalse(session.canUndo());
        assertNotNull(session.undo());
    }

    @Test
    public void theUndoStackIsBounded() {
        DockEditSession session = session();
        int steps = DockEditSession.MAX_UNDO_STEPS + 5;
        for (int i = 0; i < steps; i++) {
            assertNull(session.apply(DockEdit.setSteady(session.current(), T, i % 2 == 0)));
        }
        assertTrue(session.changes() <= DockEditSession.MAX_UNDO_STEPS);
        assertEquals(DockEditSession.MAX_UNDO_STEPS, session.changes());
        int undone = 0;
        while (session.canUndo()) {
            assertNull(session.undo());
            undone++;
        }
        assertEquals(DockEditSession.MAX_UNDO_STEPS, undone);
    }

    @Test
    public void revertGoesBackToTheStartAndUndoTakesItBack() {
        DockEditSession session = session();
        session.apply(addKey(session, "esc"));
        session.apply(addKey(session, "tab"));
        DockLayouts edited = session.current();
        assertNull(session.revert());
        assertEquals(shipped, session.current());
        assertFalse(session.dirty());
        assertEquals(3, session.changes());
        assertNull(session.undo());
        assertEquals(edited, session.current());
        assertTrue(session.dirty());
        assertEquals(edited, saved.get(saved.size() - 1));
    }

    @Test
    public void aRefusingStoreRollsTheStepBack() {
        DockEditSession session = session();
        session.apply(addKey(session, "esc"));
        DockLayouts before = session.current();
        refuse = true;
        DockEdit.Result message = session.apply(addKey(session, "tab"));
        assertNotNull(message);
        assertEquals(before, session.current());
        assertEquals(1, session.changes());
        assertNotNull(session.undo());
        assertEquals(before, session.current());
        assertEquals(1, session.changes());
        assertNotNull(session.revert());
        assertEquals(before, session.current());
        refuse = false;
        assertNull(session.undo());
        assertEquals(shipped, session.current());
    }

    @Test
    public void resetIsAnOrdinaryStep() {
        DockEditSession session = session();
        session.apply(addKey(session, "esc"));
        assertNull(session.apply(DockEdit.reset(session.current(), T, session.shipped())));
        assertEquals(shipped, session.current());
        assertEquals(2, session.changes());
        assertNull(session.undo());
        assertTrue(session.dirty());
    }

    @Test
    public void aStoreChangedElsewhereIsTakenNotOverwritten() {
        DockEditSession session = session();
        assertNull(session.apply(addKey(session, "esc")));
        DockLayouts edited = session.current();
        // The shipped Home changes (a setting moved) while the editor is open.
        live = live.with(DockLayoutKind.HOME, live.of(DockLayoutKind.HOME).withSteady(true));
        DockLayout home = live.of(DockLayoutKind.HOME);
        // Undo takes back this session's step and keeps the Home changed elsewhere.
        assertNull(session.undo());
        assertEquals(home, session.current().of(DockLayoutKind.HOME));
        assertEquals(shipped.of(T), session.current().of(T));
        assertFalse(session.canUndo());
        assertEquals(home, session.start().of(DockLayoutKind.HOME));
        assertFalse(session.dirty());
        assertEquals(session.current(), saved.get(saved.size() - 1));
        assertEquals(edited.of(T), saved.get(saved.size() - 2).of(T));
    }

    /**
     * A setting re-derives one layout mid-visit: a step worked out before it is refused (it would
     * put the old layout back), and Revert still takes this session's edits back over it.
     */
    @Test
    public void applyIsRefusedAndRevertKeepsTheVisitsStartWhenTheStoreMoved() {
        DockEditSession session = session();
        assertNull(session.apply(addKey(session, "esc")));
        DockEdit.Result stale = addKey(session, "tab");
        live = live.with(DockLayoutKind.HOME, live.of(DockLayoutKind.HOME).withSteady(true));
        DockLayout home = live.of(DockLayoutKind.HOME);
        int writes = saved.size();
        assertEquals("The Dock was changed elsewhere. The editor now shows it.", session.apply(stale).message());
        assertEquals(writes, saved.size());
        assertEquals(live, session.current());
        assertEquals(1, session.changes());
        assertNull(session.revert());
        assertEquals(shipped.of(T), live.of(T));
        assertEquals(home, live.of(DockLayoutKind.HOME));
        assertFalse(session.dirty());
        // The revert is a step: Undo brings the key back, still over the Home changed elsewhere.
        assertNull(session.undo());
        assertEquals(home, live.of(DockLayoutKind.HOME));
        assertTrue(session.dirty());
    }

    @Test
    public void stepsOfOneEditingSessionAreOneStepForUndo() {
        DockEditSession session = session();
        Object typing = new Object();
        assertNull(session.applyJoining(addKey(session, "b"), typing));
        assertNull(session.applyJoining(addKey(session, "c"), typing));
        assertEquals(1, session.changes());
        assertEquals(2, saved.size());
        // Another step in between, or another session, starts a step of its own.
        assertNull(session.apply(addKey(session, "d")));
        assertNull(session.applyJoining(addKey(session, "e"), typing));
        assertEquals(3, session.changes());
    }

    @Test
    public void aLabelTypedAndRestoredLeavesNoStepForUndo() {
        DockEditSession session = session();
        assertNull(session.apply(addKey(session, "b")));
        DockLayouts base = session.current();
        Object typing = new Object();
        // A joined session that changes something, then puts it back as it was.
        DockEdit.Result added = addKey(session, "c");
        assertNull(session.applyJoining(added, typing));
        assertEquals(2, session.changes());
        DockEdit.Result back = DockEdit.remove(session.current(), T, added.spot());
        assertEquals(base, back.layouts());
        assertNull(session.applyJoining(back, typing));
        assertEquals(base, session.current());
        assertEquals("the joined step ended equal to its base", 1, session.changes());
        assertNull(session.undo());
        assertEquals("one Undo reverses the ordinary edit", shipped, session.current());
    }
}
