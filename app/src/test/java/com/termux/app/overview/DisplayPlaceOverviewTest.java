package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.tiling.DisplayPlaceEdit;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.WindowSpec;

import org.junit.Test;

import java.util.List;

/** The Display place's card in both Overviews and its add as a step (ADR 0055, slice 1). */
public class DisplayPlaceOverviewTest {

    /** Home, Workspace 1, the Display place, Workspace 2, the waiting one. */
    private static TilingStack stack() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        stack.openInNewWorkspace(WindowSpec.shell("/tmp"));
        stack.addDisplayPlace(2);
        return stack;
    }

    @Test
    public void theOverviewRowIsTheDisplayUnnumberedAndTakesNoWindow() {
        StackOverviewModel model = StackOverviewModel.of(stack());
        List<StackOverviewModel.Row> rows = model.rows();

        StackOverviewModel.Row display = rows.get(2);
        assertTrue(display.display);
        assertEquals(Place.workspace(2), display.place);
        assertEquals(0, display.shownNumber);
        assertFalse(display.takesWindows);
        assertNull("no layout picture", display.layoutFacts);
        assertEquals(1, rows.get(1).shownNumber);
        assertEquals("the Workspace after it keeps its number", 2, rows.get(3).shownNumber);
        assertFalse(rows.get(3).display);
    }

    @Test
    public void aWindowDroppedOnTheDisplayRowDoesNothing() {
        TilingStack stack = stack();
        StackOverviewModel model = StackOverviewModel.of(stack);
        long shell = stack.workspace(1).windows().get(0).id();

        assertEquals(OverviewDropPolicy.StackDrop.NOTHING, OverviewDropPolicy.stackDrop(model, shell, 2, TilingStack.NO_WINDOW));
    }

    @Test
    public void theRowFollowsTheDisplayPlaceAcrossAMove() {
        TilingStack stack = stack();
        StackOverviewModel before = StackOverviewModel.of(stack);
        stack.moveWorkspace(2, 1);

        StackOverviewModel after = StackOverviewModel.of(stack);

        assertEquals(1, before.rowIn(after, 2));
        assertTrue(after.rows().get(1).display);
    }

    @Test
    public void thePagesViewCardStandsAmongTheWorkspaces() {
        PagesModel pages = PagesModel.of(StackOverviewModel.of(stack()));

        assertEquals(3, pages.workspaces().size());
        PagesModel.Item display = pages.workspaces().get(1);
        assertTrue(display.display);
        assertEquals(Place.workspace(2), display.place());
        assertEquals(2, pages.workspaces().get(2).shownNumber);
        assertTrue(pages.hasDisplayPlace());
        assertTrue("it moves like a Workspace", pages.canMove(display));
    }

    @Test
    public void undoTakesTheAddedDisplayPlaceAway() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        PagesJournalTest.Pages pages = new PagesJournalTest.Pages() {
            @Override public long workspaceKey(int number) {
                return stack.workspace(number) == null ? 0 : stack.workspace(number).uid();
            }
            @Override public int workspaceNumber(long key) {
                return stack.numberOfUid(key);
            }
        };
        DisplayPlaceEdit edit = new DisplayPlaceEdit() {
            @Override public int addDisplayPlace(int number) {
                return stack.addDisplayPlace(number);
            }
            @Override public boolean removeDisplayPlace() {
                return stack.removeDisplayPlace();
            }
        };
        EditJournal journal = new EditJournal();
        PagesJournal domain = new PagesJournal(pages);
        domain.setDisplayPlaceEdit(edit);
        domain.attach(journal);

        int at = edit.addDisplayPlace(stack.workspaceCount());
        domain.addedDisplayPlace(at);
        assertEquals(2, stack.displayPlaceNumber());

        assertTrue(journal.undo());
        assertEquals(0, stack.displayPlaceNumber());
    }

    @Test
    public void undoLeavesADisplayPlaceAddedAgainSinceAlone() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        PagesJournalTest.Pages pages = new PagesJournalTest.Pages() {
            @Override public long workspaceKey(int number) {
                return stack.workspace(number) == null ? 0 : stack.workspace(number).uid();
            }
            @Override public int workspaceNumber(long key) {
                return stack.numberOfUid(key);
            }
        };
        EditJournal journal = new EditJournal();
        PagesJournal domain = new PagesJournal(pages);
        domain.setDisplayPlaceEdit(new DisplayPlaceEdit() {
            @Override public int addDisplayPlace(int number) { return stack.addDisplayPlace(number); }
            @Override public boolean removeDisplayPlace() { return stack.removeDisplayPlace(); }
        });
        domain.attach(journal);
        domain.addedDisplayPlace(stack.addDisplayPlace(2));
        // Removed from its menu (no step), then added again outside this history.
        stack.removeDisplayPlace();
        stack.addDisplayPlace(1);

        assertTrue(journal.undo());

        assertEquals(1, stack.displayPlaceNumber());
    }
}
