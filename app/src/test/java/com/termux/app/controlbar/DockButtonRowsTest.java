package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
import com.termux.app.tiling.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Which rows of a Dock layout the Dock places on its grid, how tall they stand, and where their cells land. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DockButtonRowsTest {

    /** One cell of the shipped ten-cell grid, in units. */
    static final int C = DockLayout.UNITS / 10;

    /** A key one cell wide from cell {@code first}. */
    static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    /** esc tab ctrl alt . left down up right enter. */
    static DockRow keyRow(DockRow.Show show) {
        return DockRow.of(show, true, Arrays.asList(key("esc", 0), key("tab", 1),
            DockItem.button(DockButton.of(DockAct.modifier("ctrl")), 2 * C, C),
            DockItem.button(DockButton.of(DockAct.modifier("alt")), 3 * C, C), key("left", 5), key("down", 6),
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
    public void aUserRowOfKeysAndToolsStandsOnTheGrid() {
        // esc tab (new mouse): two keys and a pill of two tools, under Terminal's shipped row.
        DockLayout terminal = DockLayoutDefaults.terminal();
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(key("esc", 0), key("tab", 1),
            DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.NEW_TERMINAL))), 2 * C, C),
            DockItem.button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.MOUSE_MODE))), 3 * C, C)));
        List<DockRow> list = new ArrayList<>(terminal.rows());
        list.add(row);
        DockButtonRows rows = DockButtonRows.of(DockLayout.of(list));
        assertEquals(2, rows.gridRows(false).size());
        assertEquals(row, rows.gridRows(false).get(1));
        assertEquals(1, rows.gridRowIndex(false, 1));
        assertEquals(DockButtonLook.Face.TOOL_GLYPH,
            DockButtonLook.face(rows.gridRows(false).get(1).itemsOf(0).get(2).button()));
    }

    /** A carry takes the Pinned apps, the tallest thing in its row, off it: the Dock stands as tall till the drop. */
    @Test
    public void aCarrysRowsKeepTheRoomTheDockHas() {
        DockLayout stood = DockLayoutDefaults.terminal();
        DockLayout lifted = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(key("esc", 0)))));
        DockButtonRows room = DockButtonRows.of(stood, ControlBarPlacement.Place.WORKSPACE);
        DockButtonRows rows = DockButtonRows.within(room, lifted, ControlBarPlacement.Place.WORKSPACE);
        org.junit.Assert.assertNotEquals(room.layoutDp(false),
            DockButtonRows.of(lifted, ControlBarPlacement.Place.WORKSPACE).layoutDp(false), 0f);
        assertEquals(room.layoutDp(false), rows.layoutDp(false), 0f);
        org.junit.Assert.assertNull("a row left empty is not shown", DockButtonRows.within(room,
            DockLayout.of(Collections.<DockRow>emptyList()), ControlBarPlacement.Place.WORKSPACE));
    }

    @Test
    public void eachKeyboardStateStandsItsOwnRows() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        // Terminal's row, then the key row with the keyboard down or the F-key row while typing.
        assertEquals(2, rows.gridRows(false).size());
        assertEquals(2, rows.gridRows(true).size());
        assertEquals(DockRow.Show.KEYBOARD_DOWN, rows.gridRows(false).get(1).show());
        assertEquals(DockRow.Show.TYPING, rows.gridRows(true).get(1).show());
        assertEquals(44f, rows.gridRowDp(false, 1), 0f);
        assertEquals(44f, rows.gridRowDp(true, 1), 0f);
        // The thickness is the card's padding and the rows, edge to edge.
        assertEquals(2 * ControlBarPlacement.PAD_DP + rows.gridRowDp(false, 0) + 44f, rows.layoutDp(false), 0f);
        assertEquals(0f, DockButtonRows.ROW_GAP_DP, 0f);

        // An always row shows in both states, as tall as its keys ask.
        List<DockRow> list = new ArrayList<>();
        list.add(keyRow(DockRow.Show.ALWAYS));
        list.addAll(terminalWithKeys().rows());
        DockButtonRows more = DockButtonRows.of(DockLayout.of(list));
        assertEquals(3, more.gridRows(false).size());
        assertEquals(3, more.gridRows(true).size());
        assertEquals(44f, more.gridRowDp(false, 0), 0f);
        assertEquals(44f, more.gridRowDp(true, 0), 0f);
    }

    @Test
    public void cellsFillTheirSpanAndTheRowsHeight() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        List<DockItem> items = new ArrayList<>();
        List<RectF> cells = new ArrayList<>();
        List<RectF> pills = new ArrayList<>();
        rows.place(rows.gridRows(false).get(1), 0, 0f, 400f, 50f, 94f, 0f, items, cells, pills);
        assertEquals(9, items.size());
        assertEquals(new RectF(0f, 50f, 40f, 94f), cells.get(0));
        // The empty cell stays empty: Left stands in the sixth.
        assertEquals("left", items.get(4).button().tap().value());
        assertEquals(new RectF(200f, 50f, 240f, 94f), cells.get(4));
        assertEquals(new RectF(360f, 50f, 400f, 94f), cells.get(8));
        assertTrue(pills.isEmpty());

        // A wide button spans its cells; a pill is one run from its first member to its last.
        DockRow wide = com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("esc")), 0, 2 * C),
            DockItem.button(DockButton.of(DockAct.key("tab")), 2 * C, C))), 0, com.termux.app.controlbar.dock.TestGroups.group(0, 0, 3 * C));
        items.clear();
        cells.clear();
        rows.place(wide, 0, 0f, 400f, 0f, 44f, 0f, items, cells, pills);
        assertEquals(new RectF(0f, 0f, 80f, 44f), cells.get(0));
        assertEquals(1, pills.size());
        assertEquals(0f, pills.get(0).left, 0.01f);
        assertEquals(120f, pills.get(0).right, 0.01f);
        assertEquals(44f, pills.get(0).height(), 0.01f);
    }

    /**
     * Office emulator, 12-17: down a landscape rail, the search and weather group's plate was a disc
     * a plate high in the middle of the group, over the search glyph with the keyboard up. Down a
     * rail a plate runs the group's length, from its first cell to its last, a plate wide.
     */
    @Test
    public void downARailAGroupsPlateRunsFromItsFirstCellToItsLast() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        DockRow pair = com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true,
            Arrays.asList(key("esc", 0), key("tab", 1))), 0, com.termux.app.controlbar.dock.TestGroups.group(0, 0, 2 * C));
        List<DockItem> items = new ArrayList<>();
        List<RectF> cells = new ArrayList<>();
        List<RectF> pills = new ArrayList<>();
        rows.placeDown(pair, 0, 0f, 60f, new com.termux.app.controlbar.dock.DockGrid(0f, 400f, 0f, DockLayout.UNITS),
            0f, 0f, items, cells, pills);
        assertEquals(1, pills.size());
        RectF plate = new RectF();
        float corner = DockButtonDrawer.pillShape(pills.get(0), 40f, plate);
        assertEquals("from the first cell's top", cells.get(0).top, plate.top, 0.01f);
        assertEquals("to the last cell's bottom", cells.get(1).bottom, plate.bottom, 0.01f);
        assertEquals("a plate wide", 40f, plate.width(), 0.01f);
        assertEquals("centred across the rail", 30f, plate.centerX(), 0.01f);
        assertEquals(20f, corner, 0.01f);
    }

    /**
     * Office emulator, 12-17: the lit search down a rail was a disc its cell's width, past the
     * plate's sides and round its end. It is lit inside the plate only; and the Arrange ring, a
     * button's part of the plate, keeps to the plate's width along its own cell.
     */
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    public void downARailALitToolStaysInItsPlate() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        DockRow pair = com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true,
            Arrays.asList(key("esc", 0), key("tab", 1))), 0, com.termux.app.controlbar.dock.TestGroups.group(0, 0, 2 * C));
        List<DockItem> items = new ArrayList<>();
        List<RectF> cells = new ArrayList<>();
        List<RectF> pills = new ArrayList<>();
        float plateWide = DockButtonLook.PLATE_DP;
        int railWide = Math.round(plateWide) + 30;
        rows.placeDown(pair, 0, 0f, railWide, new com.termux.app.controlbar.dock.DockGrid(0f, 160f, 0f, DockLayout.UNITS),
            0f, 0f, items, cells, pills);
        List<RectF> toolCells = new ArrayList<>(Collections.singletonList(cells.get(0)));
        List<ControlBarTool> order = new ArrayList<>(Collections.singletonList(ControlBarTool.KEYBOARD));
        BarDrawKit kit = new BarDrawKit(1f);
        kit.accent = 0xFFFF0000;
        ToolDrawer tools = new ToolDrawer(kit, new java.util.EnumMap<>(ControlBarTool.class), toolCells, order,
            new ArrayList<>());
        tools.setPlates(pills);
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(railWide, 160,
            android.graphics.Bitmap.Config.ARGB_8888);
        tools.draw(new android.graphics.Canvas(bitmap), java.util.EnumSet.of(ControlBarTool.KEYBOARD), -1,
            Collections.emptyList(), 0,
            Collections.emptySet(), false);
        RectF plate = new RectF();
        DockButtonDrawer.pillShape(pills.get(0), plateWide, plate);
        RectF cell = cells.get(0);
        assertTrue("lit at its centre", android.graphics.Color.alpha(
            bitmap.getPixel(Math.round(cell.centerX()), Math.round(cell.centerY()))) > 0);
        assertEquals("nothing lit beside the plate", 0, android.graphics.Color.alpha(
            bitmap.getPixel(Math.round(plate.left) - 3, Math.round(cell.centerY()))));
        assertEquals("nor round its end's corner", 0, android.graphics.Color.alpha(
            bitmap.getPixel(Math.round(plate.left) + 2, Math.round(plate.top) + 2)));
        RectF ring = new RectF();
        DockButtonDrawer.pillPart(cells.get(1), pills, plateWide, ring);
        assertEquals("the ring a plate wide", plateWide, ring.width(), 0.01f);
        assertEquals(cells.get(1).top, ring.top, 0.01f);
    }

    /**
     * Review P3, 12-17: in a group down a rail row wider than a plate (the media row, the pinned
     * apps' row), a key's cap, and the pressed or locked plate drawn on it, stood as wide as its
     * cell, past the group's plate. It lies along the plate, a plate across.
     */
    @Test
    public void downAWideRailAGroupsCapsStayInItsPlate() {
        DockButtonRows rows = DockButtonRows.of(terminalWithKeys());
        DockRow pair = com.termux.app.controlbar.dock.TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, true,
            Arrays.asList(key("esc", 0), key("tab", 1))), 0, com.termux.app.controlbar.dock.TestGroups.group(0, 0, 2 * C));
        List<DockItem> items = new ArrayList<>();
        List<RectF> cells = new ArrayList<>();
        List<RectF> pills = new ArrayList<>();
        float plateWide = DockButtonLook.PLATE_DP;
        rows.placeDown(pair, 0, 0f, 68f, new com.termux.app.controlbar.dock.DockGrid(0f, 200f, 0f, DockLayout.UNITS),
            0f, 0f, items, cells, pills);
        RectF plate = new RectF();
        DockButtonDrawer.pillShape(pills.get(0), plateWide, plate);
        for (RectF cell : cells) {
            RectF cap = new RectF();
            DockButtonDrawer.capShapeIn(cell, pills, plateWide, 3f, 8f, cap);
            assertTrue("inside the plate's sides: " + cap + " in " + plate,
                cap.left >= plate.left - 0.01f && cap.right <= plate.right + 0.01f);
            assertEquals("along its own cell", cell.height() - 6f, cap.height(), 0.01f);
        }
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
        assertEquals(2, rows.gridRows(false).size());
        assertEquals(44f, rows.gridRowDp(false, 1), 0f);
        assertTrue("the key row stands only while the keyboard is down", rows.gridRows(true).size() < rows.gridRows(false).size());
        assertEquals(DockAct.Kind.MODIFIER, rows.gridRows(false).get(1).itemsOf(0).get(2).button().tap().kind());
    }

    @Test
    public void thePaneInFrontPicksTheLayout() {
        assertEquals(DockLayoutKind.HOME, DockButtonRows.kindOf(ControlBarFront.home(2, 0)));
        List<ControlBarFront.Pane> panes = Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.LINUX_APP));
        assertEquals(DockLayoutKind.TERMINAL,
            DockButtonRows.kindOf(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 1)));
        assertEquals(DockLayoutKind.LINUX_APPS,
            DockButtonRows.kindOf(ControlBarFront.workspace(1, PaneKind.SHELL, panes, 2)));
    }

    /**
     * Review P2: keys dim exactly when no pane would take a key, apart from which layout shows.
     * Home with a focused floating terminal takes keys (its layout is still Home's); Home without
     * one, an empty Workspace and one whose panes are all minimised do not.
     */
    @Test
    public void keysFollowAvailableInputTarget() {
        ControlBarFront home = ControlBarFront.home(2, 0);
        assertFalse(DockButtonRows.keysHaveTarget(home, false));
        assertTrue(DockButtonRows.keysHaveTarget(home, true));
        assertEquals(DockLayoutKind.HOME, DockButtonRows.kindOf(home));

        List<ControlBarFront.Pane> shown = Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL), new ControlBarFront.Pane(2, PaneKind.LINUX_APP));
        assertTrue(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, PaneKind.SHELL, shown, 1), false));
        assertTrue(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, PaneKind.SHELL, shown, 2), false));

        ControlBarFront empty = ControlBarFront.workspace(2, null, Collections.<ControlBarFront.Pane>emptyList(), -1);
        assertFalse(DockButtonRows.keysHaveTarget(empty, false));
        // A Home float's focus does not reach a Workspace.
        assertFalse(DockButtonRows.keysHaveTarget(empty, true));

        List<ControlBarFront.Pane> minimised = Arrays.asList(
            new ControlBarFront.Pane(1, PaneKind.SHELL, null, true),
            new ControlBarFront.Pane(2, PaneKind.SHELL, null, true));
        assertFalse(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, PaneKind.SHELL, minimised, 1), false));
        assertFalse(DockButtonRows.keysHaveTarget(ControlBarFront.workspace(1, PaneKind.SHELL, minimised, -1), false));
    }

    /** Developer 12-10: on a short rail the place chip stays whole and the window marks give way. */
    @Test
    public void aShortRailKeepsTheChipWholeAndEachButtonsGlyphWhileTheMarksGive() {
        com.termux.app.controlbar.dock.DockLayout terminal = com.termux.app.controlbar.dock.DockLayoutDefaults
            .sets(true, StatusPlacement.TOP, false, false).of(com.termux.app.controlbar.dock.DockLayoutKind.TERMINAL);
        DockButtonRows rows = DockButtonRows.of(terminal, ControlBarPlacement.Place.WORKSPACE);
        com.termux.app.controlbar.dock.DockRow row = null;
        for (com.termux.app.controlbar.dock.DockRow each : terminal.rows()) if (!each.isTop()) row = each;
        org.junit.Assert.assertNotNull(row);
        // A 200 px column, no gaps, a glyph's room 28 px: the chip's two shipped keys keep 56, the
        // four buttons 28 each, the marks share the 32 left.
        com.termux.app.controlbar.dock.DockGrid grid = rows.railGrid(row, 0, 0f, 200f, 0f, rail(200f));
        for (com.termux.app.controlbar.dock.DockItem item : row.itemsOf(0)) {
            float length = grid.span(item).length();
            if (item.isBlock() && item.block() == com.termux.app.controlbar.dock.DockBlock.PLACE) {
                assertEquals(56f, length, 0.01f);
            } else if (item.isBlock() && item.block() == com.termux.app.controlbar.dock.DockBlock.MARKS) {
                assertEquals(32f, length, 0.01f);
            } else if (!item.isBlock()) {
                assertEquals(28f, length, 0.01f);
            }
        }
    }

    /** A rail showing {@code room} px at mdpi: a cell 28 at its size, closed up 20, an App button's icon 28. */
    private static DockButtonRows.RailFit rail(float room) {
        return new DockButtonRows.RailFit(room, 28f, 20f, 28f);
    }

    /** Eight buttons with room between them: one row of an own layout. */
    static DockLayout eightButtons() {
        List<DockItem> keys = new ArrayList<>();
        int width = DockLayout.UNITS / 12;
        String[] names = {"esc", "tab", "left", "right", "up", "down", "home", "end"};
        for (int i = 0; i < names.length; i++) {
            keys.add(DockItem.button(DockButton.of(DockAct.key(names[i])), (i + i / 2) * width, width));
        }
        return DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, true, keys)));
    }

    /**
     * Office emulator, 12-25: with the phone sideways and Android's keyboard up, eight buttons lay on
     * top of each other in 82 px of Dock. They close up while each icon has its room; on a shorter Dock
     * they are at their size again and it scrolls.
     */
    @Test
    public void aRailTooShortForItsIconsKeepsThemAtTheirSizeAndRunsOn() {
        DockButtonRows rows = DockButtonRows.of(eightButtons());
        DockRow row = rows.gridRows(true).get(0);
        for (float room = 400f; room >= 20f; room -= 4f) {
            float length = rows.railLength(true, 0, -1, rail(room));
            boolean scrolls = room < 8 * 20f;
            float cell = scrolls ? length / 8f : 20f;
            if (scrolls) assertTrue("room " + room + ": at their size, " + cell, cell >= 28f - 0.01f);
            else assertEquals("room " + room, room, length, 0.01f);
            if (scrolls && room >= 1.5f * 28f) {
                float shown = room / cell;
                assertEquals("room " + room + ": the last in view is cut in half", 0.5f, shown - (float) Math.floor(shown), 0.01f);
            }
            com.termux.app.controlbar.dock.DockGrid grid = rows.railGrid(row, 0, 0f, length, 0f, rail(room));
            float last = 0f;
            for (DockItem item : row.itemsOf(0)) {
                com.termux.app.controlbar.dock.DockGrid.Span span = grid.span(item);
                assertTrue("room " + room + ": " + span, span.length() >= cell - 0.01f);
                assertTrue("none over another", span.from >= last - 0.01f);
                last = span.to;
            }
            assertTrue("inside", last <= length + 0.01f);
        }
        assertEquals("a column left out asks nothing", 82f, rows.railLength(true, 0, 0, rail(82f)), 0f);
    }

    /** The apps give way while the buttons fit; where the rail scrolls there is room for them again. */
    @Test
    public void whatGaveWayOnAShortRailComesBackWhereItScrolls() {
        int width = DockLayout.UNITS / 12;
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < 6; i++) items.add(DockItem.button(DockButton.of(DockAct.key("esc")), i * width, width));
        items.add(DockItem.block(com.termux.app.controlbar.dock.DockBlock.PINNED_APPS, 6 * width, 6 * width));
        DockButtonRows rows = DockButtonRows.of(DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, items))));
        DockRow row = rows.gridRows(true).get(0);
        assertEquals("the buttons fit", 130f, rows.railLength(true, 0, -1, rail(130f)), 0f);
        assertEquals(0f, rows.railGrid(row, 0, 0f, 130f, 0f, rail(130f)).span(6 * width, 6 * width).length(), 0.01f);
        // Half the row is five of a line's ten shipped keys (DockCellLayouts#cellsOf).
        float cell = rail(82f).scrolled;
        float length = (6 + 5) * cell;
        assertEquals(length, rows.railLength(true, 0, -1, rail(82f)), 0.01f);
        assertEquals(5 * cell, rows.railGrid(row, 0, 0f, length, 0f, rail(82f)).span(6 * width, 6 * width).length(), 0.01f);
    }

    /** The letters keep every touch: filling a Dock that scrolls, they left nothing to scroll it back by. */
    @Test
    public void theLettersLeaveAButtonInViewWhereARailScrolls() {
        int width = DockLayout.UNITS / 12;
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < 5; i++) items.add(DockItem.button(DockButton.of(DockAct.key("esc")), i * width, width));
        items.add(DockItem.block(com.termux.app.controlbar.dock.DockBlock.AZ, 5 * width, 7 * width));
        DockButtonRows rows = DockButtonRows.of(DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, items))));
        DockRow row = rows.gridRows(true).get(0);
        for (float room : new float[] {82f, 110f}) {
            DockButtonRows.RailFit fit = rail(room);
            float length = rows.railLength(true, 0, -1, fit);
            assertTrue("it scrolls in " + room, length > room);
            float letters = rows.railGrid(row, 0, 0f, length, 0f, fit).span(5 * width, 7 * width).length();
            assertEquals("all but a button of " + room, room - fit.scrolled, letters, 0.1f);
        }
    }
}
