package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.tiling.WindowKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Which rows of a Dock layout are button rows, how tall they stand, and where their cells land. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockButtonRowsTest {

    static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    /** esc tab ctrl alt . left down up right enter. */
    static DockRow keyRow(DockRow.Show show) {
        return DockRow.of(show, true, Arrays.asList(key("esc", 0), key("tab", 1),
            DockItem.button(DockButton.of(DockAct.modifier("ctrl")), 2),
            DockItem.button(DockButton.of(DockAct.modifier("alt")), 3), key("left", 5), key("down", 6),
            key("up", 7), key("right", 8), key("enter", 9)));
    }

    /** Terminal's shipped row, a key row with the keyboard down, and an F-key row while typing. */
    static DockLayout terminalWithKeys() {
        List<DockRow> rows = new ArrayList<>(DockLayoutDefaults.terminal().rows());
        rows.add(keyRow(DockRow.Show.KEYBOARD_DOWN));
        rows.add(DockRow.of(DockRow.Show.TYPING, true, Arrays.asList(key("f1", 0), key("f2", 1), key("f3", 2))));
        return DockLayout.of(rows);
    }

    @Test
    public void shippedRowsAreNotButtonRows() {
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockLayout home = DockLayoutDefaults.home(true, true, true);
        for (DockRow row : terminal.rows()) assertFalse(DockButtonRows.isButtonRow(row, terminal));
        for (DockRow row : home.rows()) assertFalse(DockButtonRows.isButtonRow(row, home));
        DockRow block = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.block(DockBlock.MARKS, 0, 4), key("esc", 5)));
        assertFalse(DockButtonRows.isButtonRow(block, null));
        assertTrue(DockButtonRows.isButtonRow(keyRow(DockRow.Show.ALWAYS), terminal));
        // A row of tool actions alone that the derived layout does not hold is the user's: drawn.
        DockRow tools = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(DockItem.button(
            DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SEARCH))), 0)));
        assertTrue(DockButtonRows.isButtonRow(tools, home));
        // The same row with another show is not the derived one either.
        assertTrue(DockButtonRows.isButtonRow(keyRow(DockRow.Show.ALWAYS),
            DockLayout.of(Collections.singletonList(keyRow(DockRow.Show.TYPING)))));
    }

    @Test
    public void homeWithoutPinnedAppsKeepsOneCopyOfItsTools() {
        com.termux.app.controlbar.dock.DockLayouts derived = com.termux.app.controlbar.dock.DockShippedLayouts
            .derive(true, false, "drawer,navigation,search", null, null);
        DockLayout home = derived.of(DockLayoutKind.HOME);
        boolean blockless = false;
        for (DockRow row : home.rows()) if (!row.holdsBlock() && !row.itemsOf(0).isEmpty()) blockless = true;
        assertTrue("the derived Home holds a row of tools alone", blockless);
        DockButtonRows rows = DockButtonRows.of(home, home);
        assertSame(DockButtonRows.NONE, rows);
        assertEquals(0f, rows.heightDp(false), 0f);
        assertEquals(0f, rows.heightDp(true), 0f);
        // The user's Home that keeps it and adds a key row draws the key row alone.
        List<DockRow> list = new ArrayList<>(home.rows());
        list.add(keyRow(DockRow.Show.TYPING));
        DockButtonRows mine = DockButtonRows.of(DockLayout.of(list), home);
        assertEquals(0, mine.count(false));
        assertEquals(1, mine.count(true));
        assertEquals(44f, mine.heightDp(true), 0f);
    }

    @Test
    public void anEmptyDerivedRowAddsNothing() {
        com.termux.app.controlbar.dock.DockLayouts derived =
            com.termux.app.controlbar.dock.DockShippedLayouts.derive(false, false, "-", "-", "-");
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            DockButtonRows rows = DockButtonRows.of(derived.of(kind), derived.of(kind));
            assertEquals(0f, rows.heightDp(false), 0f);
            assertEquals(0f, rows.heightDp(true), 0f);
        }
        DockRow empty = DockRow.of(DockRow.Show.ALWAYS, false, Collections.<DockItem>emptyList());
        assertFalse(DockButtonRows.isButtonRow(empty, null));
    }

    @Test
    public void aUserRowOfKeysAndToolsIsDrawn() {
        // esc tab (new mouse): two keys and a pill of two tools, under Terminal's shipped row.
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(key("esc", 0), key("tab", 1),
            DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL))), 2),
            DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE))), 3)));
        List<DockRow> list = new ArrayList<>(terminal.rows());
        list.add(row);
        DockButtonRows rows = DockButtonRows.of(DockLayout.of(list), terminal);
        assertEquals(1, rows.count(false));
        assertEquals(row, rows.below(false).get(0));
        assertEquals(DockButtonLook.Face.TOOL_GLYPH,
            DockButtonLook.face(rows.below(false).get(0).itemsOf(0).get(2).button()));
    }

    @Test
    public void theShippedLayoutsHaveNoButtonRows() {
        assertSame(DockButtonRows.NONE, DockButtonRows.of(DockLayoutDefaults.terminal()));
        assertSame(DockButtonRows.NONE, DockButtonRows.of(DockLayoutDefaults.home(true, true, false)));
        assertSame(DockButtonRows.NONE, DockButtonRows.of(null));
        // A strip draws no button row and keeps the fixed rows; it only says the letters show.
        DockButtonRows strip = DockButtonRows.of(DockLayoutDefaults.home(true, true, true));
        assertEquals(DockPlacement.Case.UNCHANGED, strip.placement(false));
        assertEquals(0, strip.count(false));
        assertTrue(strip.azOwned());
        assertTrue(strip.azStripShown(false));
        assertEquals(0f, DockButtonRows.NONE.heightDp(false), 0f);
        assertEquals(0f, DockButtonRows.NONE.heightDp(true), 0f);
    }

    @Test
    public void eachKeyboardStateCountsItsOwnRows() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        assertEquals(1, rows.count(false));
        assertEquals(1, rows.count(true));
        assertEquals(44f, rows.heightDp(false), 0f);
        assertEquals(44f, rows.heightDp(true), 0f);
        // Both stand after the shipped row: under it.
        assertEquals(0f, rows.aboveDp(false), 0f);
        assertEquals(DockRow.Show.KEYBOARD_DOWN, rows.below(false).get(0).show());
        assertEquals(DockRow.Show.TYPING, rows.below(true).get(0).show());

        // An always row shows in both; one before the shipped row stands above it.
        List<DockRow> list = new ArrayList<>();
        list.add(keyRow(DockRow.Show.ALWAYS));
        list.addAll(terminalWithKeys().rows());
        DockButtonRows more = DockButtonRows.of(DockLayout.of(list).withRowHeightDp(40));
        assertEquals(40f, more.aboveDp(false), 0f);
        assertEquals(40f, more.aboveDp(true), 0f);
        assertEquals(80f, more.heightDp(false), 0f);
        assertEquals(80f, more.heightDp(true), 0f);
        assertEquals(0f, DockButtonRows.ROW_GAP_DP, 0f);
    }

    @Test
    public void cellsFillTheirSpanAndTheRowsHeight() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        List<DockItem> items = new ArrayList<>();
        List<RectF> cells = new ArrayList<>();
        List<RectF> pills = new ArrayList<>();
        rows.place(rows.below(false).get(0), 0, 0f, 400f, 50f, 94f, 0f, items, cells, pills);
        assertEquals(9, items.size());
        assertEquals(new RectF(0f, 50f, 40f, 94f), cells.get(0));
        // The empty cell stays empty: Left stands in the sixth.
        assertEquals("left", items.get(4).button().tap().value());
        assertEquals(new RectF(200f, 50f, 240f, 94f), cells.get(4));
        assertEquals(new RectF(360f, 50f, 400f, 94f), cells.get(8));
        assertTrue(pills.isEmpty());

        // A wide button spans its cells; a pill is one run from its first member to its last.
        DockRow wide = DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("esc")), 0, 2, 1),
            DockItem.button(DockButton.of(DockAct.key("tab")), 2, 1, 1)));
        items.clear();
        cells.clear();
        rows.place(wide, 0, 0f, 400f, 0f, 44f, 0f, items, cells, pills);
        assertEquals(new RectF(0f, 0f, 80f, 44f), cells.get(0));
        assertEquals(1, pills.size());
        assertEquals(new RectF(0f, 0f, 120f, 44f), new RectF(pills.get(0)));
    }

    @Test
    public void theDeviceCheckLinesMakeAKeyRowUnderTheWorkspaceRow() {
        com.termux.app.controlbar.dock.DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        java.util.Map<String, String> lines = new java.util.LinkedHashMap<>(
            com.termux.app.controlbar.dock.DockLayoutText.format(shipped));
        lines.put("bar.terminal.row.2", "esc tab ctrl alt . left down up right enter");
        lines.put("bar.terminal.row.2.show", "keyboard down");
        com.termux.app.controlbar.dock.DockLayoutText.Result read =
            com.termux.app.controlbar.dock.DockLayoutText.parse(lines, shipped, null);
        assertTrue(read.problems().toString(), read.problems().isEmpty());
        DockButtonRows rows = DockButtonRows.of(read.layouts().of(DockLayoutKind.TERMINAL));
        assertEquals(44f, rows.heightDp(false), 0f);
        assertEquals(0f, rows.heightDp(true), 0f);
        assertEquals(DockAct.Kind.MODIFIER, rows.below(false).get(0).itemsOf(0).get(2).button().tap().kind());
    }

    @Test
    public void theWindowInFrontPicksTheLayout() {
        assertEquals(DockLayoutKind.HOME, DockButtonRows.kindOf(ControlBarFront.home(2, 0)));
        List<ControlBarFront.Window> windows = Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.LINUX_APP));
        assertEquals(DockLayoutKind.TERMINAL,
            DockButtonRows.kindOf(ControlBarFront.workspace(1, WindowKind.SHELL, windows, 1)));
        assertEquals(DockLayoutKind.LINUX_APPS,
            DockButtonRows.kindOf(ControlBarFront.workspace(1, WindowKind.SHELL, windows, 2)));
    }

    /**
     * Review P2: keys dim exactly when no window would take a key, apart from which layout shows.
     * Home with a focused floating terminal takes keys (its layout is still Home's); Home without
     * one, an empty Workspace and one whose windows are all minimised do not.
     */
    @Test
    public void keysFollowAvailableInputTarget() {
        ControlBarFront home = ControlBarFront.home(2, 0);
        assertFalse(DockButtonRows.keysHaveTarget(home, false));
        assertTrue(DockButtonRows.keysHaveTarget(home, true));
        assertEquals(DockLayoutKind.HOME, DockButtonRows.kindOf(home));

        List<ControlBarFront.Window> shown = Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL), new ControlBarFront.Window(2, WindowKind.LINUX_APP));
        assertTrue(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, WindowKind.SHELL, shown, 1), false));
        assertTrue(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, WindowKind.SHELL, shown, 2), false));

        ControlBarFront empty = ControlBarFront.workspace(2, null, Collections.<ControlBarFront.Window>emptyList(), -1);
        assertFalse(DockButtonRows.keysHaveTarget(empty, false));
        // A Home float's focus does not reach a Workspace.
        assertFalse(DockButtonRows.keysHaveTarget(empty, true));

        List<ControlBarFront.Window> minimised = Arrays.asList(
            new ControlBarFront.Window(1, WindowKind.SHELL, null, true),
            new ControlBarFront.Window(2, WindowKind.SHELL, null, true));
        assertFalse(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, WindowKind.SHELL, minimised, 1), false));
        assertFalse(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, WindowKind.SHELL, minimised, -1), false));
    }
}
