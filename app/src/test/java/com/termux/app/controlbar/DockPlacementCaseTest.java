package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Which placement the layout in front takes (ADR 0051): the fixed rows unchanged, the layout's
 * grid, or no Dock; and the one thickness both the room and the placement read.
 */
public class DockPlacementCaseTest {

    private static DockRow keys(DockRow.Show show, String... names) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) items.add(DockItem.button(DockButton.of(DockAct.key(names[i])), i));
        return DockRow.of(show, true, items);
    }

    private static DockLayout with(DockLayout base, int at, DockRow row) {
        List<DockRow> rows = new ArrayList<>(base.rows());
        rows.add(at, row);
        return base.withRows(rows);
    }

    @Test
    public void theDerivedLayoutAndRowsBesideItKeepTheFixedRows() {
        DockLayout home = DockLayoutDefaults.home(true, false, true);
        DockLayout terminal = DockLayoutDefaults.terminal();
        for (boolean typing : new boolean[] {false, true}) {
            assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(home, home, typing));
            assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(terminal, terminal, typing));
            assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(null, home, typing));
            // Key rows above or under the fixed band.
            DockLayout above = with(terminal, 0, keys(DockRow.Show.ALWAYS, "esc", "tab"));
            DockLayout under = with(home, home.rows().size(), keys(DockRow.Show.ALWAYS, "esc"));
            assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(above, terminal, typing));
            assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(under, home, typing));
        }
    }

    /** The A–Z strip is the letters' own band: adding or removing it never takes the Dock off its fixed rows. */
    @Test
    public void theAzStripNeverChangesThePlacement() {
        DockLayout bare = DockLayoutDefaults.home(true, false, false);
        DockLayout strip = DockLayoutDefaults.home(true, false, true);
        for (boolean typing : new boolean[] {false, true}) {
            assertEquals("a strip the setting does not ask for", DockPlacement.Case.UNCHANGED,
                DockPlacement.caseOf(strip, bare, typing));
            assertEquals("no strip where the setting asks for one", DockPlacement.Case.UNCHANGED,
                DockPlacement.caseOf(bare, strip, typing));
        }
        // A strip moved above the status row: a button row between them still stands above the fixed rows.
        DockRow strip0 = strip.rows().get(strip.rows().size() - 1);
        List<DockRow> moved = new ArrayList<>(bare.rows());
        DockRow esc = keys(DockRow.Show.ALWAYS, "esc");
        moved.add(0, strip0);
        moved.add(1, esc);
        DockButtonRows over = DockButtonRows.of(bare.withRows(moved), bare);
        assertEquals(DockPlacement.Case.UNCHANGED, over.placement(false));
        assertEquals(Collections.singletonList(esc), over.above(false));
        assertTrue(over.below(false).isEmpty());
        // Another change still takes the grid, strip or not.
        DockLayout between = with(strip, 1, keys(DockRow.Show.ALWAYS, "esc"));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(between, bare, false));
    }

    @Test
    public void aRowBetweenShippedRowsOrAMovedBlockIsChanged() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        DockLayout between = with(home, 1, keys(DockRow.Show.ALWAYS, "esc"));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(between, home, false));

        // The place chip moved to the right end of the status row.
        List<DockItem> status = new ArrayList<>();
        status.add(DockItem.block(DockBlock.MARKS, 0, 6));
        status.add(DockItem.block(DockBlock.READINGS, 6, 2));
        status.add(DockItem.block(DockBlock.PLACE, 8, 2));
        List<DockRow> rows = new ArrayList<>(home.rows());
        rows.set(0, DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, status));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(home.withRows(rows), home, false));

        // Marks removed: the status row no longer equals the derived one.
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockLayout keysOnly = terminal.withRows(Collections.singletonList(keys(DockRow.Show.ALWAYS, "esc")));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(keysOnly, terminal, false));
    }

    @Test
    public void noRowShownIsAnEmptyDockInThatStateOnly() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockLayout none = terminal.withRows(Collections.<DockRow>emptyList());
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(none, terminal, false));
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(none, terminal, true));

        DockLayout typingOnly = terminal.withRows(Collections.singletonList(keys(DockRow.Show.TYPING, "f1")));
        assertEquals(DockPlacement.Case.EMPTY, DockPlacement.caseOf(typingOnly, terminal, false));
        assertEquals(DockPlacement.Case.CHANGED, DockPlacement.caseOf(typingOnly, terminal, true));
    }

    @Test
    public void theGridThicknessIsTheOneTheRoomReads() {
        DockLayout home = DockLayoutDefaults.home(true, false, true);
        DockLayout between = with(home, 1, keys(DockRow.Show.ALWAYS, "esc"));
        DockButtonRows rows = DockButtonRows.of(between, home);
        // Status 36 + keys 44 + apps 68 + A–Z 24, inside 4 dp of padding above and under.
        float expected = 2 * ControlBarPlacement.PAD_DP + ControlBarPlacement.HOME_TOP_ROW_DP
            + DockLayout.DEFAULT_ROW_HEIGHT_DP + ControlBarPlacement.HOME_BOTTOM_ROW_DP
            + ControlBarPlacement.AZ_ROW_DP;
        assertEquals(expected, DockPlacement.gridDp(between, false, ControlBarPlacement.Place.HOME), 0f);
        assertEquals(expected, rows.layoutDp(false), 0f);
        // Both phases read it: the room and the layout's thickness.
        assertEquals(expected, ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME,
            true, true, rows.heightDp(false), rows.layoutDp(false)), 0f);
        assertEquals(expected, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, rows.heightDp(false), rows.layoutDp(false)), 0f);
        // The grid's rows add up to it, padding aside.
        float sum = 2 * ControlBarPlacement.PAD_DP;
        for (int i = 0; i < rows.gridRows(false).size(); i++) sum += rows.gridRowDp(false, i);
        assertEquals(expected, sum, 0f);
        // No button bands beside fixed rows on a grid.
        assertEquals(0f, rows.heightDp(false), 0f);

        // The fixed rows: NaN, and the room is today's.
        DockButtonRows fixed = DockButtonRows.of(home, home);
        assertTrue(Float.isNaN(fixed.layoutDp(false)));
        assertEquals(ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS, ControlBarPlacement.Place.HOME,
            true, true, 0f), ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, 0f, fixed.layoutDp(false)), 0f);
        // Staged for the Dock editor: the same rows with the page line under them, which both
        // phases read the same way, in either keyboard state asked.
        DockButtonRows staged = DockButtonRows.staged(between, false);
        float line = expected + DockButtonRows.STAGE_LINE_DP;
        assertEquals(line, staged.layoutDp(false), 0f);
        assertEquals(line, staged.layoutDp(true), 0f);
        assertEquals(line, ControlBarMorph.roomDp(ControlBarMorph.State.HOME, ControlBarPlacement.Place.HOME,
            true, true, staged.heightDp(false), staged.layoutDp(false)), 0f);
        assertEquals(line, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, staged.heightDp(false), staged.layoutDp(false)), 0f);
        assertEquals(DockPlacement.Case.CHANGED, staged.placement(true));
        // An empty Dock: no room, except on a rail, which keeps today's.
        DockButtonRows empty = DockButtonRows.of(home.withRows(Collections.<DockRow>emptyList()), home);
        assertEquals(0f, ControlBarPlacement.thicknessDp(ControlBarForm.TWO_ROWS,
            ControlBarPlacement.Place.HOME, true, true, 0f, empty.layoutDp(false)), 0f);
    }

    @Test
    public void hiddenInterleavedRowKeepsTheFixedPlacement() {
        DockLayout home = DockLayoutDefaults.home(true, false, true);
        // A typing row between the apps row and the A–Z strip: the strip is the letters' own band,
        // so the row is under the fixed rows while typing, and hidden with the keyboard down.
        DockRow f1 = keys(DockRow.Show.TYPING, "f1");
        DockLayout between = with(home, 2, f1);
        assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(between, home, false));
        assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(between, home, true));
        DockButtonRows rows = DockButtonRows.of(between, home);
        assertTrue(rows.above(false).isEmpty());
        assertTrue(rows.below(false).isEmpty());
        assertEquals(Collections.singletonList(f1), rows.below(true));
        assertTrue(Float.isNaN(rows.layoutDp(false)));

        // A typing row between the status row (keyboard down only) and the apps: above the apps
        // while typing, hidden with the keyboard down.
        DockRow typingKeys = keys(DockRow.Show.TYPING, "esc");
        DockLayout overApps = with(home, 1, typingKeys);
        assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(overApps, home, false));
        assertEquals(DockPlacement.Case.UNCHANGED, DockPlacement.caseOf(overApps, home, true));
        DockButtonRows over = DockButtonRows.of(overApps, home);
        assertEquals(Collections.singletonList(typingKeys), over.above(true));
        assertTrue(over.below(true).isEmpty());
    }
}
