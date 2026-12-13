package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which placement the layout in front takes (ADR 0051): the layout's grid, or no Dock; and the one
 * thickness both the room and the placement read.
 */
public class DockPlacementCaseTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static DockRow keys(DockRow.Show show, String... names) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) items.add(DockItem.button(DockButton.of(DockAct.key(names[i])), i * C, C));
        return DockRow.of(show, true, items);
    }

    private static DockLayout with(DockLayout base, int at, DockRow row) {
        List<DockRow> rows = new ArrayList<>(base.rows());
        rows.add(at, row);
        return base.withRows(rows);
    }

    @Test
    public void everyLayoutThatShowsStandsOnItsGrid() {
        DockLayout home = DockTestHomes.home(true, false, true);
        DockLayout terminal = DockLayoutDefaults.terminal();
        for (boolean typing : new boolean[] {false, true}) {
            assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(home, typing));
            assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(terminal, typing));
            // Key rows above or under the others, or between them, change nothing.
            assertEquals(DockPlacement.Case.CHANGED,
                DockPlacement.caseOf(with(terminal, 0, keys(DockRow.Show.ALWAYS, "esc", "tab")), typing));
            assertEquals(DockPlacement.Case.CHANGED,
                DockPlacement.caseOf(with(home, 1, keys(DockRow.Show.ALWAYS, "esc")), typing));
            // No layout is no Dock.
            assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(null, typing));
        }
    }

    @Test
    public void theAzStripIsARowOfTheGridLikeAnyOther() {
        DockLayout bare = DockTestHomes.home(true, false, false);
        DockLayout strip = DockTestHomes.home(true, false, true);
        for (boolean typing : new boolean[] {false, true}) {
            assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(strip, typing));
            assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(bare, typing));
        }
        DockLayout between = with(strip, 1, keys(DockRow.Show.ALWAYS, "esc"));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(between, false));
    }

    @Test
    public void aMovedBlockOrRemovedMarksStillStandOnTheGrid() {
        DockLayout home = DockTestHomes.home(true, false, false);
        // The place chip moved to the right end of the status row.
        List<DockItem> status = new ArrayList<>();
        status.add(DockItem.block(DockBlock.MARKS, 0, 6 * C));
        status.add(DockItem.block(DockBlock.CPU, 6 * C, 2 * C));
        status.add(DockItem.block(DockBlock.PLACE, 8 * C, 2 * C));
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.set(0, DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, status));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(home.withRows(rows), false));

        DockLayout terminal = DockLayoutDefaults.terminal();
        DockLayout keysOnly = terminal.withRows(Collections.singletonList(keys(DockRow.Show.ALWAYS, "esc")));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(keysOnly, false));
    }

    @Test
    public void noRowShownIsAnEmptyDockInThatStateOnly() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockLayout none = terminal.withRows(Collections.<DockRow>emptyList());
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(none, false));
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(none, true));

        DockLayout typingOnly = terminal.withRows(Collections.singletonList(keys(DockRow.Show.TYPING, "f1")));
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(typingOnly, false));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(typingOnly, true));
    }

    @Test
    public void theGridThicknessIsTheOneTheRoomReads() {
        DockLayout home = DockTestHomes.home(true, false, true);
        DockLayout between = with(home, 1, keys(DockRow.Show.ALWAYS, "esc"));
        DockButtonRows rows = DockButtonRows.of(between);
        // Status 32 + keys 44 + apps 68 + A–Z 24, inside 4 dp of padding above and under.
        float expected = 2 * ControlBarPlacement.PAD_DP + DockBands.STATUS_DP
            + DockBands.STANDARD_DP + ControlBarPlacement.HOME_BOTTOM_ROW_DP
            + ControlBarPlacement.AZ_ROW_DP;
        assertEquals(expected, DockPlacement.gridDp(between, false, ControlBarPlacement.Place.HOME), 0f);
        assertEquals(expected, rows.layoutDp(false), 0f);
        // Both phases read it: the room and the layout's thickness.
        assertEquals(expected, ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME,
            true, true, rows.layoutDp(false)), 0f);
        assertEquals(expected, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, rows.layoutDp(false)), 0f);
        // The grid's rows add up to it, padding aside.
        float sum = 2 * ControlBarPlacement.PAD_DP;
        for (int i = 0; i < rows.gridRows(false).size(); i++) sum += rows.gridRowDp(false, i);
        assertEquals(expected, sum, 0f);

        // Staged for the Dock editor: the same rows with the page line under them, which both
        // phases read the same way, in either keyboard state asked.
        DockButtonRows staged = DockButtonRows.staged(between, false);
        float line = expected + DockButtonRows.STAGE_LINE_DP;
        assertEquals(line, staged.layoutDp(false), 0f);
        assertEquals(line, staged.layoutDp(true), 0f);
        assertEquals(line, ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME,
            true, true, staged.layoutDp(false)), 0f);
        assertEquals(line, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, staged.layoutDp(false)), 0f);
        assertEquals(DockPlacement.Case.CHANGED, staged.placement(true));
        // An empty Dock: no room.
        DockButtonRows empty = DockButtonRows.of(home.withRows(Collections.<DockRow>emptyList()));
        assertEquals(0f, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, empty.layoutDp(false)), 0f);
    }

    @Test
    public void aTypingRowBetweenOthersStandsOnlyWhileTyping() {
        DockLayout home = DockTestHomes.home(true, false, true);
        DockRow f1 = keys(DockRow.Show.TYPING, "f1");
        DockLayout between = with(home, 2, f1);
        DockButtonRows rows = DockButtonRows.of(between);
        assertEquals(DockPlacement.Case.CHANGED, rows.placement(false));
        assertEquals(DockPlacement.Case.CHANGED, rows.placement(true));
        assertTrue(!rows.gridRows(false).contains(f1));
        // Under the apps row, over the A–Z strip, wherever the rows before it stand while typing.
        assertEquals(2, rows.gridRowIndex(true, rows.gridRows(true).indexOf(f1)));
    }
}
