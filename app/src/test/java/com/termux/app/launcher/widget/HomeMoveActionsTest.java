package com.termux.app.launcher.widget;

import static org.junit.Assert.*;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class HomeMoveActionsTest {
    private static final WidgetGridDefinition GRID = new WidgetGridDefinition(2, 2);

    private static LauncherWidgetRecord app(int id, int page, int col, int row) {
        return LauncherWidgetRecord.app(-id, new AppRef("p" + id, "c"),
            new WidgetCellRect(col, row, col + 1, row + 1), page, null);
    }

    private static void assertCell(int left, int top, WidgetCellRect cell) {
        assertEquals(left, cell.left);
        assertEquals(top, cell.top);
        assertEquals(left + 1, cell.right);
        assertEquals(top + 1, cell.bottom);
    }

    @Test public void middlePageOffersBothTurnsDockAndRemove() {
        assertEquals(Arrays.asList(HomeMoveActions.Action.PREVIOUS_PAGE,
                HomeMoveActions.Action.NEXT_PAGE, HomeMoveActions.Action.ADD_TO_DOCK,
                HomeMoveActions.Action.REMOVE),
            HomeMoveActions.actionsFor(1, 3, false, true));
    }

    @Test public void firstPageHasNoPrevious() {
        assertFalse(HomeMoveActions.actionsFor(0, 2, false, false)
            .contains(HomeMoveActions.Action.PREVIOUS_PAGE));
    }

    @Test public void lastPageNextOnlyWhenNotAlone() {
        assertTrue(HomeMoveActions.actionsFor(1, 2, false, false)
            .contains(HomeMoveActions.Action.NEXT_PAGE));
        assertFalse(HomeMoveActions.actionsFor(1, 2, true, false)
            .contains(HomeMoveActions.Action.NEXT_PAGE));
    }

    @Test public void dockOnlyWhenDockable() {
        assertFalse(HomeMoveActions.actionsFor(0, 1, false, false)
            .contains(HomeMoveActions.Action.ADD_TO_DOCK));
    }

    @Test public void landsOnNearestFreeCellOfNextPage() {
        LauncherWidgetRecord moving = app(1, 0, 0, 0);
        List<LauncherWidgetRecord> next = new ArrayList<>();
        next.add(app(2, 1, 0, 0));
        HomeItemPlacementPolicy.Choice choice = HomeMoveActions.landing(GRID, 2, moving, 1,
            page -> next);
        assertNotNull(choice);
        assertEquals(1, choice.page);
        assertFalse(choice.appendsPage);
        // (0,0) is taken; (1,0) and (0,1) tie, the upper row wins.
        assertCell(1, 0, choice.cell);
    }

    @Test public void fullTargetPageRefuses() {
        LauncherWidgetRecord moving = app(1, 0, 0, 0);
        List<LauncherWidgetRecord> next = new ArrayList<>();
        for (int i = 0; i < 4; i++) next.add(app(10 + i, 1, i % 2, i / 2));
        assertNull(HomeMoveActions.landing(GRID, 2, moving, 1, page -> next));
    }

    @Test public void pastTheLastPageMakesANewOneAtTheSameCell() {
        LauncherWidgetRecord moving = app(1, 1, 1, 1);
        HomeItemPlacementPolicy.Choice choice = HomeMoveActions.landing(GRID, 2, moving, 1,
            page -> new ArrayList<>());
        assertNotNull(choice);
        assertTrue(choice.appendsPage);
        assertEquals(2, choice.page);
        assertCell(1, 1, choice.cell);
    }

    @Test public void beforeTheFirstPageIsNowhere() {
        assertNull(HomeMoveActions.landing(GRID, 2, app(1, 0, 0, 0), -1,
            page -> new ArrayList<>()));
    }

    /** An app goes to any dock; a folder only to one that holds folders (Trmx's App deck). */
    @Test public void aFolderIsDockableOnlyWhereTheDockHoldsFolders() {
        assertTrue(HomeMoveActions.dockable(true, false, true, false));
        assertTrue(HomeMoveActions.dockable(false, true, true, true));
        assertFalse("v1's row takes no folder", HomeMoveActions.dockable(false, true, true, false));
        assertFalse("no dock to take it", HomeMoveActions.dockable(false, true, false, true));
        assertFalse("no dock to take it", HomeMoveActions.dockable(true, false, false, true));
        assertFalse("a widget or shortcut", HomeMoveActions.dockable(false, false, true, true));
    }
}
