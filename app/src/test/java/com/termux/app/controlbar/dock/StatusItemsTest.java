package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Status as items: the older one-piece Status and readings cluster read
 * as items, Home holds one top row, and the one place status stood in becomes each item's own.
 */
public class StatusItemsTest {

    private static List<DockBlock> blocks(List<DockItem> items) {
        List<DockBlock> out = new ArrayList<>();
        for (DockItem item : items) out.add(item.block());
        return out;
    }

    private static DockLayout home(DockItem... status) {
        return DockTestKit.layout(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, true, status),
            DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)));
    }

    @Test
    public void homeHoldsOneTopRowAsItsLastRow() {
        DockLayout bare = home(DockTestKit.block(DockBlock.PLACE, 0, 2));
        DockLayout held = StatusItems.withTopRow(bare);
        assertEquals(bare.rows().size() + 1, held.rows().size());
        assertTrue(held.rows().get(held.rows().size() - 1).isTop());
        assertEquals(Collections.<DockItem>emptyList(), StatusItems.top(held));
        assertEquals(bare.rows(), held.rows().subList(0, bare.rows().size()));
        assertSame(held, StatusItems.withTopRow(held));
        // A top row that is not last moves to the end with what it holds.
        List<DockRow> rows = new ArrayList<>();
        rows.add(DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2))));
        rows.addAll(bare.rows());
        DockLayout moved = StatusItems.withTopRow(bare.withRows(rows));
        assertTrue(moved.rows().get(moved.rows().size() - 1).isTop());
        assertEquals(Collections.singletonList(DockBlock.CLOCK), blocks(StatusItems.top(moved)));
        assertFalse(DockLimits.check(moved).isProblem());
    }

    @Test
    public void theTopRowIsUpToThreeLinesOnOnePageAndThereIsOne() {
        // A button stands on top as in any Dock row.
        DockRow button = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.key("esc", 0)));
        DockLayout keys = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), button);
        assertFalse(DockLimits.check(keys).isProblem());
        DockRow clock = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        DockLayout twice = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), clock,
            DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(twice).reason());
        DockLayout tall = DockTestKit.layout(DockTestKit.always(DockTestKit.key("tab", 0)), clock.withLines(4));
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(tall).reason());
        assertFalse(DockLimits.check(DockTestKit.layout(DockTestKit.always(DockTestKit.key("tab", 0)), clock.withLines(3))).isProblem());
        // A Workspace's layout holds its own top row, drawn over its panes.
        DockLayout terminal = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0)), clock);
        DockLayouts layouts = DockLayouts.linked(DockTestHomes.home(true, false, false), terminal);
        assertFalse(DockLimits.check(layouts).isProblem());
    }

    /** Home's layout: a row of keys, the pinned apps, and the clock on top. */
    private static DockLayouts withKeysRow() {
        DockRow top = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        DockLayout home = DockTestKit.layout(
            DockTestKit.always(DockTestKit.key("esc", 0), DockTestKit.key("tab", 1)),
            DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)),
            top);
        return DockLayouts.linked(home, DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0))));
    }

    @Test
    public void aRowDraggedOnTopStandsUnderTheRowsThereWhileTheyHaveRoom() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockEdit.Result up = DockEdit.moveRow(layouts, kind, 0, StatusItems.topIndex(layouts.of(kind)));
        assertTrue(up.message(), up.isOk());
        DockLayout after = up.layouts().of(kind);
        DockRow top = after.rows().get(StatusItems.topIndex(after));
        assertEquals("the clock keeps its line, the keys stand under it", 2, top.lines());
        assertEquals(DockBlock.CLOCK, top.itemAt(0, 0, 0).block());
        assertEquals(DockTestKit.key("esc", 0).button(), top.itemAt(0, 1, 0).button());
        assertEquals("one top row, held last", after.rows().size() - 1, StatusItems.topIndex(after));
        assertFalse(DockLimits.check(up.layouts()).isProblem());
        // Three rows on top are all it takes.
        DockLayouts full = withTopLines(layouts, 3);
        assertEquals(DockRefusal.BAD_TOP_ROW,
            DockEdit.moveRow(full, kind, 0, StatusItems.topIndex(full.of(kind))).reason());
    }

    /** {@code layouts} with {@code lines} rows of one reading each on Home's top. */
    private static DockLayouts withTopLines(DockLayouts layouts, int lines) {
        DockBlock[] readings = {DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY};
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < lines; i++) items.add(DockTestKit.block(readings[i], 0, 2).withLine(i));
        return layouts.with(DockLayoutKind.HOME, StatusItems.withTop(layouts.of(DockLayoutKind.HOME), items));
    }

    /** The place under the top bar in Edit Dock: a tap or a drop there makes a row on top, up to three. */
    @Test
    public void aNewRowGoesUnderTheTopRowsAndALineLeftEmptyGoesAway() {
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayouts layouts = withKeysRow();
        DockEdit.Result made = DockEdit.addRowBefore(layouts, kind, DockEdit.UNDER_TOP, DockRow.Show.ALWAYS, 1, 0);
        assertTrue(made.message(), made.isOk());
        DockEdit.Result placed = DockEdit.addOnto(made.layouts(), kind, made.spot(), null, DockBlock.CPU);
        assertTrue(placed.message(), placed.isOk());
        DockLayout two = placed.layouts().of(kind);
        assertEquals(Arrays.asList(DockBlock.CLOCK, DockBlock.CPU), blocks(StatusItems.top(two)));
        assertEquals(1, StatusItems.top(two).get(1).line());
        // The upper row's only item leaves for a third row: its line goes with it, so two are left.
        DockEdit.Spot clock = DockEdit.Spot.of(StatusItems.topIndex(two), 0, 0, 0);
        DockEdit.Result moved = DockEdit.moveToNewRow(placed.layouts(), kind, clock, false, DockEdit.UNDER_TOP, 0);
        assertTrue(moved.message(), moved.isOk());
        DockLayout turned = moved.layouts().of(kind);
        assertEquals(Arrays.asList(DockBlock.CPU, DockBlock.CLOCK), blocks(StatusItems.top(turned)));
        assertEquals(2, turned.rows().get(StatusItems.topIndex(turned)).lines());
        assertEquals("the spot follows the item up", 1, moved.spot().line);
        // Three rows take no more, and an empty top bar is its own place.
        assertTrue(DockEdit.takesTopLine(placed.layouts(), kind));
        DockLayouts full = withTopLines(layouts, 3);
        assertFalse(DockEdit.takesTopLine(full, kind));
        assertFalse(DockEdit.addRowBefore(full, kind, DockEdit.UNDER_TOP, DockRow.Show.ALWAYS, 1, 0).isOk());
        assertFalse(DockEdit.takesTopLine(layouts.with(kind, StatusItems.withTop(layouts.of(kind),
            Collections.<DockItem>emptyList())), kind));
    }

    /** An item on top grows over a row more, and gives it back; the lines read back from the text as they stood. */
    @Test
    public void anItemOnTopGrowsAndTheLinesReadBack() {
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayouts layouts = withKeysRow();
        DockEdit.Spot clock = DockEdit.Spot.of(StatusItems.topIndex(layouts.of(kind)), 0, 0, 0);
        DockEdit.Result tall = DockEdit.pullHeight(layouts, kind, clock, 2);
        assertTrue(tall.message(), tall.isOk());
        assertEquals(2, tall.layouts().of(kind).rows().get(clock.row).lines());
        assertEquals(tall.layouts(), DockLayoutText.parse(DockLayoutText.format(tall.layouts())).layouts());
        DockEdit.Result back = DockEdit.pullHeight(tall.layouts(), kind, clock, 1);
        assertEquals(layouts, back.layouts());
        DockLayouts three = withTopLines(layouts, 3);
        assertEquals(three, DockLayoutText.parse(DockLayoutText.format(three)).layouts());
    }

    /** The phone on its side: two rows stand on one line, each on its half; what stands across two lines stays as it is. */
    @Test
    public void sidewaysTwoRowsOnTopShareALine() {
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayout three = withTopLines(withKeysRow(), 3).of(kind);
        assertEquals(3, StatusItems.topRows(three, false).size());
        List<DockRow> turned = StatusItems.topRows(three, true);
        assertEquals(2, turned.size());
        List<DockItem> shared = turned.get(0).itemsOf(0);
        assertEquals(Arrays.asList(DockBlock.CPU, DockBlock.MEMORY), blocks(shared));
        assertEquals(DockLayout.UNITS / 2, shared.get(1).first());
        assertEquals(StatusItems.top(three).get(0).width() / 2, shared.get(0).width());
        assertEquals(Collections.singletonList(DockBlock.BATTERY), blocks(turned.get(1).itemsOf(0)));
        DockLayout across = StatusItems.withTop(three, Arrays.asList(
            DockTestKit.block(DockBlock.CLOCK, 0, 2).withHeight(2), DockTestKit.block(DockBlock.CPU, 2, 2),
            DockTestKit.block(DockBlock.MEMORY, 2, 2).withLine(1)));
        assertEquals(StatusItems.topRows(across, false), StatusItems.topRows(across, true));
    }

    @Test
    public void theTopRowComesDownWholeAndLeavesTheTopEmpty() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        int top = StatusItems.topIndex(layouts.of(kind));
        DockEdit.Result down =
            DockEdit.moveRow(layouts, kind, top, 1);
        assertTrue(down.message(), down.isOk());
        DockLayout after = down.layouts().of(kind);
        assertEquals(Collections.singletonList(DockBlock.CLOCK), blocks(after.rows().get(1).itemsOf(0)));
        assertEquals(DockRow.Show.ALWAYS, after.rows().get(1).show());
        assertTrue(StatusItems.top(after).isEmpty());
        assertEquals(after.rows().size() - 1, StatusItems.topIndex(after));
        // Showing the top row in the Dock brings it down to the Dock's end; showing a row on top takes it up.
        DockEdit.Result shown =
            DockEdit.setShow(layouts, kind, top, DockRow.Show.TYPING);
        assertTrue(shown.message(), shown.isOk());
        assertEquals(DockRow.Show.TYPING, shown.layouts().of(kind).rows().get(2).show());
        DockEdit.Result upAgain =
            DockEdit.setShow(layouts, kind, 0, DockRow.Show.TOP);
        assertTrue(upAgain.message(), upAgain.isOk());
        assertEquals("the two keys under the clock", 3, StatusItems.top(upAgain.layouts().of(kind)).size());
        // Removing the top row leaves the top empty, still held.
        DockEdit.Result removed =
            DockEdit.removeRow(layouts, kind, top);
        assertTrue(removed.isOk());
        assertTrue(StatusItems.top(removed.layouts().of(kind)).isEmpty());
        assertEquals(top, StatusItems.topIndex(removed.layouts().of(kind)));
    }

    /** The row maps the editor follows its selection by say where each row went, for every move on and off the top. */
    @Test
    public void theRowMapsMatchWhereRowsWentOnAndOffTheTop() {
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayouts full = withKeysRow();
        DockLayouts bare = DockEdit.removeRow(full, kind,
            StatusItems.topIndex(full.of(kind))).layouts();
        for (DockLayouts layouts : Arrays.asList(full, bare, withTopLines(full, 2), withTopLines(full, 3))) {
            DockLayout before = layouts.of(kind);
            int top = StatusItems.topIndex(before);
            for (int from = 0; from < before.rows().size(); from++) {
                for (int to = 0; to < before.rows().size(); to++) {
                    DockEdit.Result moved =
                        DockEdit.moveRow(layouts, kind, from, to);
                    if (moved.isOk()) {
                        assertRowsWent(before, moved.layouts().of(kind),
                            DockEdit.rowsAfterMove(before, from, to));
                    }
                }
                for (DockRow.Show show : DockRow.Show.values()) {
                    DockEdit.Result shown =
                        DockEdit.setShow(layouts, kind, from, show);
                    if (shown.isOk()) {
                        assertRowsWent(before, shown.layouts().of(kind),
                            DockEdit.rowsAfterShow(before, from, show));
                    }
                }
            }
            assertTrue(top >= 0);
        }
    }

    private static void assertRowsWent(DockLayout before, DockLayout after, java.util.function.IntUnaryOperator map) {
        for (int r = 0; r < before.rows().size(); r++) {
            int to = map.applyAsInt(r);
            DockRow was = before.rows().get(r);
            if (to < 0) {
                assertTrue("only a bare row goes: " + r, was.isEmpty());
                continue;
            }
            // A row that joined the top row, or came down with it, is told by what it holds.
            assertTrue("row " + r + " -> " + to, buttonsAndBlocks(after.rows().get(to)).containsAll(buttonsAndBlocks(was))
                || buttonsAndBlocks(was).containsAll(buttonsAndBlocks(after.rows().get(to))));
        }
    }

    private static List<Object> buttonsAndBlocks(DockRow row) {
        List<Object> out = new ArrayList<>();
        for (DockItem item : row.itemsOf(0)) out.add(item.isBlock() ? item.block() : item.button());
        return out;
    }

    @Test
    public void onlyARowUpToThreeLinesOnOnePageGoesOnTop() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayout home = layouts.of(kind);
        java.util.List<DockRow> rows = new java.util.ArrayList<>(home.rows());
        rows.set(0, rows.get(0).withLines(4));
        layouts = layouts.with(kind, home.withRows(rows));
        int top = StatusItems.topIndex(layouts.of(kind));
        assertEquals(DockEdit.TOO_BIG_FOR_TOP,
            DockEdit.moveRow(layouts, kind, 0, top).message());
        assertEquals(DockEdit.TOP_ONE_PAGE,
            DockEdit.setEveryPage(layouts, kind, top, true).message());
        assertFalse(DockEdit.addPage(layouts, kind, top).isOk());
    }

    /** The pinned apps may stand on top: one line of icons, one page (the developer's answer, 12-10). */
    @Test
    public void thePinnedAppsMayGoOnTop() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockEdit.Result moved =
            DockEdit.setShow(layouts, kind, 1, DockRow.Show.TOP);
        assertTrue(String.valueOf(moved.message()), moved.isOk());
        DockRow pins = DockRow.of(DockRow.Show.TOP, false,
            Collections.singletonList(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)));
        DockLayout onTop = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0)), pins);
        assertEquals(DockLimits.Reason.NONE, DockLimits.check(onTop).reason());
        assertTrue(StatusItems.fitsTop(pins));
    }

    @Test
    public void aButtonStandsOnceAcrossTheTopAndTheDock() {
        DockRow top = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.key("esc", 0)));
        DockLayout twice = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 3)), top);
        assertEquals(DockLimits.Reason.BUTTON_TWICE, DockLimits.check(twice).reason());
        // The Dock's own rows may still repeat a key, one for each keyboard state.
        DockLayout dock = DockTestKit.layout(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, false, DockTestKit.key("esc", 0)),
            DockTestKit.row(DockRow.Show.TYPING, false, DockTestKit.key("esc", 0)),
            DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        assertFalse(DockLimits.check(dock).isProblem());
    }

    @Test
    public void anItemStandsOnceAcrossTheDockAndTheTopRow() {
        DockRow top = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CPU, 0, 1)));
        DockLayout twice = DockTestKit.layout(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, true,
            DockTestKit.block(DockBlock.CPU, 0, 1)), top);
        assertEquals(DockLimits.Reason.BLOCK_TWICE, DockLimits.check(twice).reason());
    }

    @Test
    public void theShippedHomeTextReadsBackWithItsTopRow() {
        DockLayouts shipped = DockLayoutDefaults.shipped(true, false, false);
        DockLayout home = StatusItems.withTop(shipped.of(DockLayoutKind.HOME),
            Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        DockLayouts with = shipped.with(DockLayoutKind.HOME, home);
        DockLayoutText.Result read = DockLayoutText.parse(DockLayoutText.format(with), shipped, null);
        assertTrue(String.valueOf(read.problems()), read.ok());
        assertEquals(home, read.layouts().of(DockLayoutKind.HOME));
    }

}
