package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.TilingStack;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The pages domain: each change a step in the one history, Undo and Revert putting the order back. */
public class PagesJournalTest {

    /** Home pages as a list of letters; Workspaces as a list of letters, numbers from 1. */
    private static final class Pages implements PagesJournal.Ops {
        final List<String> home = new ArrayList<>(Arrays.asList("a", "b", "c"));
        final List<String> workspaces = new ArrayList<>(Arrays.asList("x", "y"));
        boolean refuse;

        @Override public boolean moveHomePage(int from, int to) {
            if (refuse) return false;
            home.add(to, home.remove(from));
            return true;
        }
        @Override public boolean moveWorkspace(int from, int to) {
            if (refuse) return false;
            workspaces.add(to - 1, workspaces.remove(from - 1));
            return true;
        }
        @Override public int addHomePage(int at) {
            int index = Math.min(at, home.size());
            home.add(index, "new");
            return index;
        }
        @Override public boolean removeEmptyHomePage(int index) {
            if (!"new".equals(home.get(index))) return false;
            home.remove(index);
            return true;
        }
        @Override public boolean removeFreshWorkspace(int number) {
            workspaces.remove(number - 1);
            return true;
        }
    }

    private final Pages pages = new Pages();
    private final EditJournal journal = new EditJournal();
    private final PagesJournal domain = new PagesJournal(pages);

    private void open() {
        domain.attach(journal);
    }

    @Test public void undoTakesTheNewestPageStepBack() {
        open();
        pages.moveHomePage(0, 2);
        domain.movedHomePage(0, 2);
        pages.moveWorkspace(1, 2);
        domain.movedWorkspace(1, 2);
        assertEquals(2, journal.size());

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(Arrays.asList("b", "c", "a"), pages.home);
        assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertFalse(journal.canUndo());
    }

    @Test public void revertRestoresTheOpeningOrderAfterAddsMovesAndRemovals() {
        open();
        int at = pages.addHomePage(3);
        domain.addedHomePage(at);
        pages.moveHomePage(at, 0);
        domain.movedHomePage(at, 0);
        pages.workspaces.add("z");
        domain.addedWorkspace(3);
        pages.moveWorkspace(3, 1);
        domain.movedWorkspace(3, 1);

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(0, journal.size());
    }

    @Test public void aRemovedEmptyPageComesBackAtItsPlaceOnUndo() {
        pages.home.set(1, "new");
        open();
        pages.home.remove(1);
        domain.removedEmptyHomePage(1);

        assertTrue(journal.undo());

        assertEquals(Arrays.asList("a", "new", "c"), pages.home);
    }

    @Test public void aRefusedUndoKeepsTheStepForALaterRevert() {
        open();
        pages.moveHomePage(0, 1);
        domain.movedHomePage(0, 1);
        pages.refuse = true;

        assertFalse(journal.undo());
        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        pages.refuse = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
    }

    @Test public void aNewVisitStartsWithNoSteps() {
        open();
        domain.movedHomePage(0, 1);
        EditJournal next = new EditJournal();
        domain.attach(next);
        assertEquals(0, next.size());
        assertEquals(EditJournal.RevertResult.NOTHING, next.revert());
    }

    @Test public void cardsSplitHomePagesFromWorkspacesAndSkipTheWaitingOne() {
        TilingStack stack = TilingStack.empty(2);
        PagesModel model = PagesModel.of(StackOverviewModel.of(stack));
        assertEquals(2, model.homePages().size());
        assertTrue("an empty stack has only the waiting Workspace, which has no card",
            model.workspaces().isEmpty());
        assertTrue(model.canMove(model.homePages().get(0)));
    }

    @Test public void aDragLandsOnTheNearestSlotAndRowsFollowTheAxis() {
        float[] centres = {50f, 150f, 250f};
        assertEquals(1, PagesModel.slotAt(centres, 3, 170f));
        assertEquals(2, PagesModel.slotAt(centres, 3, 900f));
        assertEquals(-1, PagesModel.slotAt(centres, 0, 10f));
        assertTrue(PagesModel.oneRow(StackAxis.BESIDE));
        assertFalse(PagesModel.oneRow(StackAxis.BELOW));
    }
}
