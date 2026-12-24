package com.termux.app.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.journal.EditJournal;
import com.termux.app.tiling.DisplayPlaceEdit;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingStack;
import com.termux.app.tiling.PaneSpec;

import org.junit.Test;

import java.util.List;

/** The Display place's card in both Overviews and its add as a step (ADR 0055, slice 1). */
public class DisplayPlaceOverviewTest {

    /** Home, Workspace 1, the Display place, Workspace 2, the waiting one. */
    private static TilingStack stack() {
        TilingStack stack = TilingStack.firstStart(1, "/home");
        stack.openInNewWorkspace(PaneSpec.shell("/tmp"));
        stack.addDisplayPlace(2);
        return stack;
    }

    @Test
    public void theOverviewRowIsTheDisplayUnnumberedAndTakesNoPane() {
        StackOverviewModel model = StackOverviewModel.of(stack());
        List<StackOverviewModel.Row> rows = model.rows();

        StackOverviewModel.Row display = rows.get(2);
        assertTrue(display.display);
        assertEquals(Place.workspace(2), display.place);
        assertEquals(0, display.shownNumber);
        assertFalse(display.takesPanes);
        assertNull("no layout picture", display.layoutFacts);
        assertEquals(1, rows.get(1).shownNumber);
        assertEquals("the Workspace after it keeps its number", 2, rows.get(3).shownNumber);
        assertFalse(rows.get(3).display);
    }

    @Test
    public void aPaneDroppedOnTheDisplayRowDoesNothing() {
        TilingStack stack = stack();
        StackOverviewModel model = StackOverviewModel.of(stack);
        long shell = stack.workspace(1).panes().get(0).id();

        assertEquals(OverviewDropPolicy.StackDrop.NOTHING, OverviewDropPolicy.stackDrop(model, shell, 2, TilingStack.NO_PANE));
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

}
