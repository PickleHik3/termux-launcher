package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The pages domain: each added page a step in the one history, Undo and Revert taking them away. */
public class PagesJournalTest {

    /**
     * Home pages as a list of letters (a letter is the page's name, its id is held beside it);
     * Workspaces as a list of letters, numbers from 1, each letter's key its pane.
     */
    static class Pages implements PagesJournal.Ops {
        final List<String> home = new ArrayList<>(Arrays.asList("a", "b", "c"));
        final List<Integer> ids = new ArrayList<>(Arrays.asList(10, 11, 12));
        final List<String> workspaces = new ArrayList<>(Arrays.asList("x", "y"));
        /** A page's look and how much it holds, by name. */
        final java.util.Map<String, String> looks = new java.util.HashMap<>();
        final java.util.Map<String, Integer> contents = new java.util.HashMap<>();
        int nextId = 100;
        char nextWorkspace = 'z';
        boolean refuse;
        boolean refuseClose;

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
        @Override public boolean moveWorkspace(int from, int to) {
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
            if (refuse || home.size() == 1 || contents.getOrDefault(home.get(index), 0) > 0) return false;
            home.remove(index);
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
            return new String[] {home.get(index), looks.get(home.get(index))};
        }
        @Override public int putBackHomePage(Object kept, int at) {
            String[] page = (String[]) kept;
            int index = Math.min(at, home.size());
            home.add(index, page[0]);
            ids.add(index, nextId);
            if (page[1] != null) looks.put(page[0], page[1]);
            return nextId++;
        }

        /** Adds a Home page after the others, called {@code name}, as a step of {@code domain}. */
        void addHomePage(String name, PagesJournal domain) {
            int at = addHomePage(home.size());
            home.set(at, name);
            domain.addedHomePage(at);
        }
    }

    private final Pages pages = new Pages();
    private final EditJournal journal = new EditJournal();
    private final PagesJournal domain = new PagesJournal(pages);

    private void open() {
        domain.attach(journal);
    }

    @Test public void undoTakesTheNewestPageAwayAndRevertTheRest() {
        open();
        pages.addHomePage("d", domain);
        domain.addedWorkspace(pages.addWorkspace());
        pages.addHomePage("e", domain);

        assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c", "d"), pages.home);
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertFalse("Revert is no step of its own", journal.canUndo());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
    }

    @Test public void undoAfterTheRevertButtonMakesEveryPageAgain() {
        open();
        pages.addHomePage("d", domain);
        pages.looks.put("d", "glass");
        domain.addedWorkspace(pages.addWorkspace());

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(0, journal.changes());
        pages.looks.clear();

        assertTrue(journal.undo());
        assertEquals("under the name it had", Arrays.asList("a", "b", "c", "d"), pages.home);
        assertEquals("and in its own look", "glass", pages.looks.get("d"));
        assertEquals(3, pages.workspaces.size());

        // The steps before the Revert still know their pages, made again under new ids.
        while (journal.canUndo()) assertTrue(journal.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
    }

    @Test public void aWorkspaceThatStaysOpenLeavesTheRevertRefused() {
        open();
        domain.addedWorkspace(pages.addWorkspace());
        pages.addHomePage("d", domain);
        pages.refuseClose = true;

        assertEquals(EditJournal.RevertResult.REFUSED, journal.revertAsStep());
        assertEquals("what could go did", Arrays.asList("a", "b", "c"), pages.home);
        assertEquals(3, pages.workspaces.size());
        assertTrue("the Workspace that stayed is still a change", journal.changes() > 0);

        pages.refuseClose = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(Arrays.asList("x", "y"), pages.workspaces);
        assertEquals(0, journal.changes());
    }

    @Test public void aRefusedUndoKeepsTheStepForALaterRevert() {
        open();
        pages.addHomePage("d", domain);
        pages.refuse = true;

        assertFalse(journal.undo());
        assertEquals(EditJournal.RevertResult.REFUSED, journal.revert());

        pages.refuse = false;
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
    }

    /** The page Home had went with its last widget: the added one is all there is. */
    @Test public void anAddedPageLeftAloneStays() {
        pages.home.subList(1, 3).clear();
        pages.ids.subList(1, 3).clear();
        open();
        pages.addHomePage("d", domain);
        pages.home.remove(0);
        pages.ids.remove(0);

        assertTrue("there is nothing more to take", journal.undo());
        assertEquals("Home keeps a page", Arrays.asList("d"), pages.home);
        assertFalse(journal.canUndo());
    }

    @Test public void aNewVisitStartsWithNoSteps() {
        open();
        pages.addHomePage("d", domain);
        EditJournal next = new EditJournal();
        domain.attach(next);
        assertEquals(0, next.size());
        assertEquals(EditJournal.RevertResult.NOTHING, next.revert());
        assertEquals("the last visit's page stands", 4, pages.home.size());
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
        pages.addHomePage("d", domain);
        journal.recorded(widgets, widgets.step());
        pages.addHomePage("e", domain);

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
        assertEquals(Arrays.asList("a", "b", "c", "d"), pages.home);
        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("widget 1"), undone);
        assertTrue(rebuilt.undo());
        assertEquals(Arrays.asList("a", "b", "c"), pages.home);
        assertFalse(rebuilt.canUndo());
    }

    @Test public void aNewVisitDoesNotTakeAnotherVisitsParkedSteps() {
        open();
        pages.addHomePage("d", domain);
        domain.park();
        domain.attach(null);
        PagesJournal next = new PagesJournal(pages);
        EditJournal fresh = new EditJournal();
        next.attach(fresh);
        assertFalse(fresh.canUndo());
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
