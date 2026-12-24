package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The pages domain: each change a step in the one history, Undo and Revert putting the order back. */
public class PagesJournalTest {

    /**
     * Home pages as a list of letters (a letter is the page's name, its id is held beside it);
     * Workspaces as a list of letters, numbers from 1, each letter's key its pane.
     */
    static class Pages implements PagesJournal.Ops {
        final List<String> home = new ArrayList<>(Arrays.asList("a", "b", "c"));
        final List<Integer> ids = new ArrayList<>(Arrays.asList(10, 11, 12));
        final List<String> workspaces = new ArrayList<>(Arrays.asList("x", "y"));
        /** A page's look and what it holds, by name. */
        final java.util.Map<String, String> looks = new java.util.HashMap<>();
        final java.util.Map<String, Integer> contents = new java.util.HashMap<>();
        int nextId = 100;
        char nextWorkspace = 'z';
        boolean refuse;
        boolean refuseClose;
        boolean locked;

        @Override public int homePageCount() { return home.size(); }
        @Override public int homePageId(int index) { return index >= 0 && index < ids.size() ? ids.get(index) : -1; }
        @Override public int homePageIndex(int id) { return ids.indexOf(id); }
        @Override public int workspaceCount() { return workspaces.size(); }
        @Override public long workspaceKey(int number) {
            return number >= 1 && number <= workspaces.size() ? workspaces.get(number - 1).charAt(0) : 0;
        }
        @Override public int workspaceNumber(long key) {
            for (int i = 0; i < workspaces.size(); i++) if (workspaces.get(i).charAt(0) == key) return i + 1;
            return 0;
        }
        @Override public boolean moveHomePage(int from, int to) {
            if (refuse || locked) return false;
            home.add(to, home.remove(from));
            ids.add(to, ids.remove(from));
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
            ids.add(index, nextId++);
            return index;
        }
        @Override public int homePageContents(int index) { return contents.getOrDefault(home.get(index), 0); }
        @Override public boolean removeEmptyHomePage(int index) {
            if (home.size() == 1 || contents.getOrDefault(home.get(index), 0) > 0) return false;
            home.remove(index);
            ids.remove(index);
            return true;
        }
        @Override public boolean removeHomePage(int index) {
            // Home always has a page.
            if (home.size() == 1) return false;
            contents.remove(home.remove(index));
            ids.remove(index);
            return true;
        }
        @Override public int addWorkspace() {
            workspaces.add(String.valueOf(nextWorkspace++));
            return workspaces.size();
        }
        @Override public long newestPaneId() { return 0; }
        @Override public long freshPane(int number) { return workspaceKey(number); }
        @Override public boolean removeFreshWorkspace(int number, long paneId) {
            if (refuseClose) return false;
            workspaces.remove(number - 1);
            return true;
        }
        @Override public Object keepHomePage(int index) {
            String name = home.get(index);
            return new String[] {name, looks.get(name), String.valueOf(contents.getOrDefault(name, 0))};
        }
        @Override public int putBackHomePage(Object kept, int at) {
            String[] page = (String[]) kept;
            int index = Math.min(at, home.size());
            home.add(index, page[0]);
            ids.add(index, nextId);
            if (page[1] != null) looks.put(page[0], page[1]);
            contents.put(page[0], Integer.parseInt(page[2]));
            return nextId++;
        }

        /** Removes Home page {@code index} as the view does, with what it held, as a step of {@code domain}. */
        void removeHomePage(int index, PagesJournal domain) {
            int id = ids.get(index);
            Object kept = keepHomePage(index);
            String name = home.remove(index);
            ids.remove(index);
            looks.remove(name);
            contents.remove(name);
            domain.removedHomePage(id, index, kept);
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
        assertFalse("Revert is no step of its own", journal.canUndo());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
    }

    @Test public void undoAfterTheRevertButtonMakesEveryPageStepAgain() {
        pages.contents.put("b", 2);
        open();
        int at = pages.addHomePage(3);
        domain.addedHomePage(at);
        pages.moveHomePage(at, 0);
        domain.movedHomePage(at, 0);
        pages.removeHomePage(2, domain);
        int number = pages.addWorkspace();
        domain.addedWorkspace(number);
        pages.moveWorkspace(number, 1);
        domain.movedWorkspace(number, 1);
        assertEquals(Arrays.asList("new", "a", "c"), pages.home);

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals("what b held is back with it", 2, (int) pages.contents.get("b"));
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(0, journal.changes());

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("new", "a", "c"), pages.home);
        assertEquals("a new Workspace stands where it was moved to", 3, pages.workspaces.size());
        assertEquals(Arrays.asList("x", "y"), pages.workspaces.subList(1, 3));

        // The steps before the Revert still know their pages, made again under new names.
        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(2, (int) pages.contents.get("b"));
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
    }

    @Test public void leavingAfterTheRevertButtonTakesOnlyWhatCameAfterIt() {
        open();
        pages.moveHomePage(0, 2);
        domain.movedHomePage(0, 2);
        journal.revertAsStep();
        pages.moveHomePage(2, 0);
        domain.movedHomePage(2, 0);

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertFalse(journal.canUndo());
    }

    @Test public void aWorkspaceThatStaysOpenLeavesTheRevertRefused() {
        open();
        int number = pages.addWorkspace();
        domain.addedWorkspace(number);
        pages.moveHomePage(0, 1);
        domain.movedHomePage(0, 1);
        pages.refuseClose = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revertAsStep());
        assertEquals("what could go back did", Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(3, pages.workspaces.size());
        assertTrue("the Workspace that stayed is still a change", journal.changes() > 0);

        pages.refuseClose = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(0, journal.changes());

        // Each Revert's Undo brings back what it took, the move with the first.
        assertTrue(journal.undo());
        assertEquals(3, pages.workspaces.size());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertTrue(journal.undo());
        assertEquals(Arrays.asList("b", "a", "c"), pages.home);
        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
    }

    @Test public void aRemovedEmptyPageComesBackAtItsPlaceOnUndo() {
        pages.home.set(1, "new");
        open();
        pages.removeHomePage(1, domain);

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

    @Test public void undoAddAfterEarlierPageWasDeleted() {
        open();
        int at = pages.addHomePage(3);
        domain.addedHomePage(at);
        // An earlier page goes (as a step of its own): the added page now stands one place lower.
        pages.removeHomePage(0, domain);
        assertEquals(Arrays.asList("b", "c", "new"), pages.home);

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c", "new"), pages.home);
        assertTrue(journal.undo());
        assertEquals("the added page goes, not the one at its old index",
            Arrays.asList("a", "b", "c"), pages.home);
    }

    @Test public void undoAddAfterEarlierPageWentOutsideTheJournal() {
        open();
        int at = pages.addHomePage(3);
        domain.addedHomePage(at);
        pages.home.remove(0);
        pages.ids.remove(0);

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("b", "c"), pages.home);
    }

    @Test public void undoMoveFollowsTheWorkspaceAfterRenumbering() {
        pages.workspaces.add("z");
        open();
        pages.moveWorkspace(3, 2);
        domain.movedWorkspace(3, 2);
        assertEquals(Arrays.asList("x", "z", "y"), pages.workspaces);
        // Workspace 1 closes on its own: the others renumber.
        pages.workspaces.remove(0);

        assertTrue(journal.undo());
        assertEquals("z goes back below y, not whatever now stands at 2",
            Arrays.asList("y", "z"), pages.workspaces);
    }

    /** Workspaces as a real stack does it: identity of its own, the empty one waiting at the end. */
    private static final class StackPages extends Pages {
        final TilingStack stack = TilingStack.empty(0);

        long open(int workspace) {
            return stack.openIn(Place.workspace(workspace), PaneSpec.shell("/"), false);
        }

        @Override public int workspaceCount() { return stack.movableWorkspaceCount(); }
        @Override public long newestPaneId() { return stack.newestPaneId(); }
        @Override public long freshPane(int number) {
            return stack.workspace(number) == null || stack.workspace(number).panes().size() != 1 ? 0
                : stack.workspace(number).panes().get(0).id();
        }
        @Override public boolean removeFreshWorkspace(int number, long paneId) {
            if (freshPane(number) != paneId) return true;
            stack.close(paneId);
            return stack.pane(paneId) == null;
        }
        @Override public long workspaceKey(int number) {
            return stack.workspace(number) == null || stack.workspace(number).isEmpty() ? 0
                : stack.workspace(number).uid();
        }
        @Override public int workspaceNumber(long key) { return stack.numberOfUid(key); }
        @Override public boolean moveWorkspace(int from, int to) { return stack.moveWorkspace(from, to); }
    }

    @Test public void undoMoveAfterAnchorCloses() {
        StackPages pages = new StackPages();
        long a = pages.open(1);
        long b1 = pages.open(2);
        long b2 = pages.open(2);
        long c = pages.open(3);
        PagesJournal domain = new PagesJournal(pages);
        domain.attach(journal);
        assertTrue(pages.moveWorkspace(2, 1));
        domain.movedWorkspace(2, 1);
        assertEquals(Place.workspace(1), pages.stack.placeOf(b1));
        // The pane that stood for Workspace B closes; B goes on by its other.
        pages.stack.close(b1);

        assertTrue(journal.undo());

        assertEquals("B is back at 2", Place.workspace(2), pages.stack.placeOf(b2));
        assertEquals(Place.workspace(1), pages.stack.placeOf(a));
        assertEquals(Place.workspace(3), pages.stack.placeOf(c));
        assertFalse(journal.canUndo());
    }

    @Test public void undoMoveToTheFrontNeverTargetsTheWaitingWorkspace() {
        StackPages pages = new StackPages();
        long a = pages.open(1);
        long b = pages.open(2);
        long c = pages.open(3);
        PagesJournal domain = new PagesJournal(pages);
        domain.attach(journal);
        assertEquals("A, B, C and the one waiting", 4, pages.stack.workspaceCount());
        assertTrue(pages.moveWorkspace(3, 1));
        domain.movedWorkspace(3, 1);
        // A closes on its own: C, B and the waiting one remain.
        pages.stack.close(a);

        assertTrue(journal.undo());

        assertEquals(Place.workspace(1), pages.stack.placeOf(b));
        assertEquals("C goes back below B, not into the waiting slot", Place.workspace(2), pages.stack.placeOf(c));
        assertFalse("the step is consumed", journal.canUndo());
    }

    @Test public void undoRemoveRestoresNamedHomePage() {
        pages.looks.put("b", "dim 40");
        open();
        pages.removeHomePage(1, domain);
        assertEquals(Arrays.asList("a", "c"), pages.home);

        assertTrue(journal.undo());

        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals("dim 40", pages.looks.get("b"));
    }

    @Test public void undoRemoveOfAPopulatedPagePutsItsContentsBack() {
        pages.contents.put("c", 3);
        open();
        pages.removeHomePage(2, domain);

        assertTrue(journal.undo());

        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(3, (int) pages.contents.get("c"));
    }

    @Test public void aPageThatCannotComeBackIsNoStep() {
        open();
        domain.removedHomePage(10, 0, null);
        assertFalse(journal.canUndo());
    }

    @Test public void stepsBeforeARemovalFollowThePagePutBack() {
        open();
        pages.moveHomePage(0, 2);
        domain.movedHomePage(0, 2);
        pages.removeHomePage(2, domain);
        assertEquals(Arrays.asList("b", "c"), pages.home);

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
    }

    /** Home "a", "b": "b" is removed, a page added, and "a" then goes for good, which leaves the added one alone. */
    private void leaveTheAddedPageAlone() {
        pages.removeHomePage(2);
        open();
        pages.removeHomePage(1, domain);
        domain.addedHomePage(pages.addHomePage(1));
        pages.removeHomePage(0);
        assertEquals(Arrays.asList("new"), pages.home);
    }

    @Test public void revertLeavesNoBlankAddedPageBesideTheOneItPutsBack() {
        leaveTheAddedPageAlone();

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("b"), pages.home);
        assertEquals(0, journal.changes());

        assertTrue(journal.undo());
        assertEquals("the Revert's Undo adds the page again", Arrays.asList("new"), pages.home);
    }

    @Test public void discardLeavesNoBlankAddedPageBesideTheOneItPutsBack() {
        leaveTheAddedPageAlone();

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(Arrays.asList("b"), pages.home);
    }

    @Test public void undoLeavesNoBlankAddedPageBesideTheOneItPutsBack() {
        leaveTheAddedPageAlone();

        assertTrue(journal.undo());
        assertEquals("Home keeps a page", Arrays.asList("new"), pages.home);
        assertTrue(journal.undo());
        assertEquals(Arrays.asList("b"), pages.home);
        assertFalse(journal.canUndo());
    }

    /** The Revert after an Undo that left the added page alone: its Undo, and Discard after that, do not double "b". */
    @Test public void undoOfTheRevertBringsTheBlankPageBackForTheOneThatGoesAgain() {
        leaveTheAddedPageAlone();
        assertTrue(journal.undo());
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("b"), pages.home);

        assertTrue(journal.undo());
        assertEquals("Home is as it was before the Revert", Arrays.asList("new"), pages.home);

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(Arrays.asList("b"), pages.home);
    }

    /** The other page went for good since the Revert, so the removal's page is alone until the added one follows. */
    @Test public void undoOfTheRevertPutsNoBlankPageBesideTheAddedOne() {
        open();
        pages.removeHomePage(2, domain);
        pages.removeHomePage(1);
        domain.addedHomePage(pages.addHomePage(1));
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("a", "c"), pages.home);
        pages.removeHomePage(0);
        int added = pages.nextId;

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("new"), pages.home);
        assertTrue("it is the added one, put back last", pages.ids.get(0) > added);

        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("c"), pages.home);
    }

    /** The added page goes again too in that Undo, so the blank one stays; it is still only standing in. */
    @Test public void theBlankPageOfARevertsUndoGoesAsAPageComesBack() {
        open();
        pages.removeHomePage(2);
        pages.removeHomePage(0, domain);
        domain.addedHomePage(pages.addHomePage(0));
        pages.removeHomePage(0, domain);
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("a", "b"), pages.home);
        pages.removeHomePage(1);

        assertTrue(journal.undo());
        assertEquals("Home keeps a page", Arrays.asList("new"), pages.home);
        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("a"), pages.home);
    }

    @Test public void theBlankPageLeftAloneStillGoesAfterARebuild() {
        leaveTheAddedPageAlone();
        assertTrue(journal.undo());

        String carried = journal.save();
        domain.park();
        domain.attach(null);
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(carried);
        PagesJournal again = new PagesJournal(pages);
        again.attach(rebuilt);

        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("b"), pages.home);
    }

    @Test public void theBlankPageLeftAloneGoesThoughOtherPagesCameAfterIt() {
        leaveTheAddedPageAlone();
        assertTrue(journal.undo());
        domain.addedHomePage(pages.addHomePage(1));
        pages.home.set(1, "newer");
        pages.removeHomePage(1, domain);

        assertTrue(journal.undo());
        assertEquals("it stood beside that page", Arrays.asList("new", "newer"), pages.home);
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("b"), pages.home);

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("new", "newer"), pages.home);
        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("b"), pages.home);
    }

    @Test public void undoAddedWorkspaceCloseRefused() {
        open();
        pages.workspaces.add("z");
        domain.addedWorkspace(3);
        pages.refuseClose = true;

        assertFalse("the close was asked and not answered yes: nothing went", journal.undo());
        assertEquals(Arrays.asList("x", "y", "z"), pages.workspaces);
        assertTrue("the step stands for a later Undo", journal.canUndo());

        pages.refuseClose = false;
        assertTrue(journal.undo());
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
    }

    @Test public void undoOfAMoveIsRefusedWhileHomeIsLocked() {
        open();
        pages.moveHomePage(0, 1);
        domain.movedHomePage(0, 1);
        pages.locked = true;

        assertFalse(journal.undo());
        assertEquals(Arrays.asList("b", "a", "c"), pages.home);
    }

    /** A domain that outlives a rebuild with its steps carried by token, as the widgets' do. */
    private static final class Other implements EditJournal.Domain {
        final List<Long> steps = new ArrayList<>();
        final List<String> undone;
        long next = 1;

        Other(List<String> undone) {
            this.undone = undone;
        }

        long step() {
            steps.add(next);
            return next++;
        }

        @Override public String id() { return EditJournal.DOMAIN_WIDGETS; }
        @Override public boolean hasStep(long token) { return steps.contains(token); }
        @Override public boolean undoLast() {
            undone.add("widget " + steps.remove(steps.size() - 1));
            return true;
        }
        @Override public boolean revertAsStep() { return true; }
        @Override public boolean revertAll() { return true; }
        @Override public void forget(long token) { steps.remove(token); }
        @Override public boolean survivesRebuild() { return true; }
    }

    @Test public void rebuildPreservesInterleavedPageSteps() {
        List<String> undone = new ArrayList<>();
        Other widgets = new Other(undone);
        journal.register(widgets);
        open();
        pages.moveHomePage(0, 2);
        domain.movedHomePage(0, 2);
        journal.recorded(widgets, widgets.step());
        int at = pages.addHomePage(3);
        domain.addedHomePage(at);

        // The window is rebuilt: the journal's order goes as text, the steps are parked.
        String carried = journal.save();
        domain.park();
        domain.attach(null);
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(carried);
        Other widgetsAgain = new Other(undone);
        widgetsAgain.steps.addAll(widgets.steps);
        rebuilt.register(widgetsAgain);
        PagesJournal pagesAgain = new PagesJournal(pages);
        pagesAgain.attach(rebuilt);

        assertEquals(3, rebuilt.size());
        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("b", "c", "a"), pages.home);
        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("widget 1"), undone);
        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertFalse(rebuilt.canUndo());
    }

    @Test public void aNewVisitDoesNotTakeAnotherVisitsParkedSteps() {
        open();
        pages.moveHomePage(0, 1);
        domain.movedHomePage(0, 1);
        domain.park();
        domain.attach(null);
        PagesJournal next = new PagesJournal(pages);
        EditJournal fresh = new EditJournal();
        next.attach(fresh);
        assertFalse(fresh.canUndo());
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

    @Test public void undoAddDoesNotCloseReplacementPane() {
        StackPages pages = new StackPages();
        pages.open(1);
        pages.open(2);
        PagesJournal domain = new PagesJournal(pages);
        domain.attach(journal);
        long fresh = pages.open(3);
        domain.addedWorkspace(3);
        // The user sends another pane in and closes the fresh shell.
        long other = pages.open(1);
        assertTrue(pages.stack.movePane(other, Place.workspace(3)));
        pages.stack.close(fresh);
        assertEquals(Place.workspace(3), pages.stack.placeOf(other));

        assertTrue(journal.undo());

        assertNotNull("the window the user moved in survives", pages.stack.pane(other));
    }

    @Test public void undoAddWithLateFirstPaneRemovesWorkspace() {
        StackPages pages = new StackPages();
        pages.open(1);
        pages.open(2);
        PagesJournal domain = new PagesJournal(pages);
        domain.attach(journal);
        // The step is made before the new Workspace's shell exists.
        domain.addedWorkspace(3);
        long fresh = pages.open(3);

        assertTrue(journal.undo());

        assertNull("the fresh shell is closed with its Workspace", pages.stack.pane(fresh));
        assertEquals(2, pages.workspaceCount());
    }

    @Test public void undoAddDoesNotCloseAnOlderPaneMovedInBeforeTheShell() {
        StackPages pages = new StackPages();
        pages.open(1);
        long older = pages.open(1);
        pages.open(2);
        PagesJournal domain = new PagesJournal(pages);
        domain.attach(journal);
        domain.addedWorkspace(3, domain.paneMark());
        // The user moves an existing pane into the new Workspace; no shell ever arrives.
        assertTrue(pages.stack.movePane(older, Place.workspace(3)));
        domain.learn();

        assertTrue(journal.undo());

        assertNotNull("the user's window survives", pages.stack.pane(older));
    }
}
