package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Status as items (spec "Status", 2026-12-08): the older one-piece Status and readings cluster read
 * as items, Home holds one top row, and the one place status stood in becomes each item's own.
 */
public class StatusItemsTest {

    private static final List<DockBlock> ALL = Arrays.asList(DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER,
        DockBlock.BATTERY, DockBlock.MEDIA);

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
    public void aOnePieceStatusReadsAsItsItemsInTheSameCells() {
        DockLayout old = home(DockTestKit.block(DockBlock.STATUS, 0, 10));
        List<DockItem> items = StatusItems.split(old, StatusItems.SHIPPED_READINGS).rows().get(0).itemsOf(0);
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY,
            DockBlock.WEATHER), blocks(items));
        // Nothing overlaps and nothing leaves the row; the readings end where the Status ended.
        int end = 0;
        for (DockItem item : items) {
            assertTrue(item.toString(), item.first() >= end);
            end = item.end();
        }
        assertEquals(10, end);
        for (DockItem item : items) assertFalse(item.block().isLegacyStatus());
    }

    @Test
    public void aReadingsClusterBecomesOneCellPerReadingShownAtItsEnd() {
        DockLayout old = home(DockTestKit.block(DockBlock.PLACE, 0, 2), DockTestKit.block(DockBlock.READINGS, 5, 5));
        // An older cluster carries the user's Battery, though Battery no longer ships.
        List<DockItem> items = StatusItems.split(old, Arrays.asList(DockBlock.CPU, DockBlock.BATTERY))
            .rows().get(0).itemsOf(0);
        assertEquals(Arrays.asList(DockTestKit.block(DockBlock.PLACE, 0, 2), DockTestKit.block(DockBlock.CPU, 8, 1),
            DockTestKit.block(DockBlock.BATTERY, 9, 1)), items);
    }

    @Test
    public void aClusterTooNarrowForItsReadingsDropsNowPlayingThenTheFirstOnes() {
        DockLayout old = home(DockTestKit.block(DockBlock.READINGS, 8, 2));
        List<DockItem> items = StatusItems.split(old, ALL).rows().get(0).itemsOf(0);
        assertEquals(Arrays.asList(DockBlock.WEATHER, DockBlock.BATTERY), blocks(items));
        assertEquals(10, items.get(items.size() - 1).end());
    }

    @Test
    public void aLayoutOfItemsIsLeftAsItIs() {
        DockLayout now = home(DockLayoutDefaults.statusRow(10).itemsOf(0).toArray(new DockItem[0]));
        assertSame(now, StatusItems.split(now, ALL));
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
    public void theTopRowNeverShowsInTheDock() {
        DockRow top = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        assertFalse(top.shows(false));
        assertFalse(top.shows(true));
    }

    @Test
    public void statusThatStoodOnTopMovesToTheTopRowInItsCells() {
        DockLayout stored = home(DockLayoutDefaults.statusRow(10).itemsOf(0).toArray(new DockItem[0]));
        DockLayout placed = StatusItems.placed(stored, true, false);
        // The Dock's status row went with its items; the apps row stays.
        assertEquals(2, placed.rows().size());
        assertEquals(DockBlock.PINNED_APPS, placed.rows().get(0).itemsOf(0).get(0).block());
        assertEquals(DockLayoutDefaults.statusRow(10).itemsOf(0), StatusItems.top(placed));
        assertFalse(DockLimits.check(placed).isProblem());
    }

    @Test
    public void hiddenStatusLetsItsItemsGoAndInTheDockNothingMoves() {
        DockLayout stored = home(DockLayoutDefaults.statusRow(10).itemsOf(0).toArray(new DockItem[0]));
        DockLayout hidden = StatusItems.placed(stored, false, true);
        assertEquals(1, hidden.rows().size());
        assertEquals(Collections.<DockItem>emptyList(), StatusItems.top(hidden));
        assertSame(stored, StatusItems.placed(stored, false, false));
    }

    @Test
    public void aRowSharedWithButtonsKeepsThemWhenItsStatusMoves() {
        DockLayout stored = DockTestKit.layout(DockTestKit.row(DockRow.Show.KEYBOARD_DOWN, true,
            DockTestKit.block(DockBlock.PLACE, 0, 2), DockTestKit.key("esc", 5)));
        DockLayout placed = StatusItems.placed(stored, true, false);
        assertEquals(2, placed.rows().size());
        assertEquals(Collections.singletonList(DockTestKit.key("esc", 5)), placed.rows().get(0).itemsOf(0));
        assertEquals(Collections.singletonList(DockBlock.PLACE), blocks(StatusItems.top(placed)));
    }

    @Test
    public void theTopRowIsAnyOneLineRowOnOnePageAndThereIsOne() {
        // A button stands on top as in any Dock row.
        DockRow button = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.key("esc", 0)));
        DockLayout keys = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), button);
        assertFalse(DockLimits.check(keys).isProblem());
        DockRow clock = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        DockLayout twice = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), clock,
            DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(twice).reason());
        DockLayout tall = DockTestKit.layout(DockTestKit.always(DockTestKit.key("tab", 0)), clock.withLines(2));
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(tall).reason());
        // A Workspace's layout holds its own top row, drawn over its windows.
        DockLayout terminal = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0)), clock);
        DockLayouts layouts = DockLayouts.linked(DockLayoutDefaults.home(true, false, false), terminal);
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
    public void aRowDraggedOnTopSwapsWithTheRowThere() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        int top = StatusItems.topIndex(layouts.of(kind));
        com.termux.app.controlbar.dock.edit.DockEdit.Result up =
            com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, 0, top);
        assertTrue(up.message(), up.isOk());
        DockLayout after = up.layouts().of(kind);
        assertEquals(Arrays.asList(DockTestKit.key("esc", 0), DockTestKit.key("tab", 1)), StatusItems.top(after));
        // The clock came down where the keys were, a row that shows in both keyboard states.
        assertEquals(DockRow.Show.ALWAYS, after.rows().get(0).show());
        assertEquals(Collections.singletonList(DockBlock.CLOCK), blocks(after.rows().get(0).itemsOf(0)));
        assertEquals("one top row, held last", after.rows().size() - 1, StatusItems.topIndex(after));
        assertFalse(DockLimits.check(up.layouts()).isProblem());
    }

    @Test
    public void theTopRowComesDownWholeAndLeavesTheTopEmpty() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        int top = StatusItems.topIndex(layouts.of(kind));
        com.termux.app.controlbar.dock.edit.DockEdit.Result down =
            com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, top, 1);
        assertTrue(down.message(), down.isOk());
        DockLayout after = down.layouts().of(kind);
        assertEquals(Collections.singletonList(DockBlock.CLOCK), blocks(after.rows().get(1).itemsOf(0)));
        assertEquals(DockRow.Show.ALWAYS, after.rows().get(1).show());
        assertTrue(StatusItems.top(after).isEmpty());
        assertEquals(after.rows().size() - 1, StatusItems.topIndex(after));
        // Showing the top row in the Dock brings it down to the Dock's end; showing a row on top takes it up.
        com.termux.app.controlbar.dock.edit.DockEdit.Result shown =
            com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, top, DockRow.Show.TYPING);
        assertTrue(shown.message(), shown.isOk());
        assertEquals(DockRow.Show.TYPING, shown.layouts().of(kind).rows().get(2).show());
        com.termux.app.controlbar.dock.edit.DockEdit.Result upAgain =
            com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, 0, DockRow.Show.TOP);
        assertTrue(upAgain.message(), upAgain.isOk());
        assertEquals(2, StatusItems.top(upAgain.layouts().of(kind)).size());
        // Removing the top row leaves the top empty, still held.
        com.termux.app.controlbar.dock.edit.DockEdit.Result removed =
            com.termux.app.controlbar.dock.edit.DockEdit.removeRow(layouts, kind, top);
        assertTrue(removed.isOk());
        assertTrue(StatusItems.top(removed.layouts().of(kind)).isEmpty());
        assertEquals(top, StatusItems.topIndex(removed.layouts().of(kind)));
    }

    /** The row maps the editor follows its selection by say where each row went, for every move on and off the top. */
    @Test
    public void theRowMapsMatchWhereRowsWentOnAndOffTheTop() {
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayouts full = withKeysRow();
        DockLayouts bare = com.termux.app.controlbar.dock.edit.DockEdit.removeRow(full, kind,
            StatusItems.topIndex(full.of(kind))).layouts();
        for (DockLayouts layouts : Arrays.asList(full, bare)) {
            DockLayout before = layouts.of(kind);
            int top = StatusItems.topIndex(before);
            for (int from = 0; from < before.rows().size(); from++) {
                for (int to = 0; to < before.rows().size(); to++) {
                    com.termux.app.controlbar.dock.edit.DockEdit.Result moved =
                        com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, from, to);
                    if (moved.isOk()) {
                        assertRowsWent(before, moved.layouts().of(kind),
                            com.termux.app.controlbar.dock.edit.DockEdit.rowsAfterMove(before, from, to));
                    }
                }
                for (DockRow.Show show : DockRow.Show.values()) {
                    com.termux.app.controlbar.dock.edit.DockEdit.Result shown =
                        com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, from, show);
                    if (shown.isOk()) {
                        assertRowsWent(before, shown.layouts().of(kind),
                            com.termux.app.controlbar.dock.edit.DockEdit.rowsAfterShow(before, from, show));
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
            assertEquals("row " + r + " -> " + to, was.pages(), after.rows().get(to).pages());
        }
    }

    @Test
    public void onlyARowOneLineOnOnePageGoesOnTop() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        DockLayout home = layouts.of(kind);
        java.util.List<DockRow> rows = new java.util.ArrayList<>(home.rows());
        rows.set(0, rows.get(0).withLines(2));
        layouts = layouts.with(kind, home.withRows(rows));
        int top = StatusItems.topIndex(layouts.of(kind));
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.TOO_BIG_FOR_TOP,
            com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, 0, top).message());
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.TOP_ONE_PAGE,
            com.termux.app.controlbar.dock.edit.DockEdit.setEveryPage(layouts, kind, top, true).message());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.addPage(layouts, kind, top).isOk());
    }

    /** The pinned apps' deck is taller than the top's line: refused there, by a move and in a layout. */
    @Test
    public void thePinnedAppsDoNotGoOnTop() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.PINS_NOT_ON_TOP,
            com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, 1, DockRow.Show.TOP).message());
        DockRow pins = DockRow.of(DockRow.Show.TOP, false,
            Collections.singletonList(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)));
        DockLayout onTop = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0)), pins);
        assertEquals(DockLimits.Reason.PINS_ON_TOP, DockLimits.check(onTop).reason());
    }

    @Test
    public void theTopRowTakesGroupsAndDividers() {
        DockLayouts layouts = withKeysRow();
        DockLayoutKind kind = DockLayoutKind.HOME;
        layouts = com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, 0,
            StatusItems.topIndex(layouts.of(kind))).layouts();
        int top = StatusItems.topIndex(layouts.of(kind));
        com.termux.app.controlbar.dock.edit.DockEdit.Result grouped = com.termux.app.controlbar.dock.edit.DockEdit.group(
            layouts, kind, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(top, 0, 0),
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(top, 0, 1));
        assertTrue(grouped.message(), grouped.isOk());
        com.termux.app.controlbar.dock.edit.DockEdit.Result divided = com.termux.app.controlbar.dock.edit.DockEdit.toggleDivider(
            layouts, kind, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(top, 0, 1));
        assertTrue(divided.message(), divided.isOk());
        assertFalse(DockLimits.check(divided.layouts()).isProblem());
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

    /** Status in two rows (one per keyboard state) goes up whole, each part once; hidden lets both go. */
    @Test
    public void statusInTwoRowsMovesFromBoth() {
        DockRow down = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 2), DockItem.block(DockBlock.CPU, 9, 1)));
        DockRow typing = DockRow.of(DockRow.Show.TYPING, false, Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 2), DockItem.block(DockBlock.BATTERY, 8, 1),
            DockItem.button(DockButton.of(DockAct.key("esc")), 5)));
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8)));
        DockLayout home = DockLayout.of(Arrays.asList(down, typing, apps));
        DockLayout top = StatusItems.placed(home, true, false);
        List<DockBlock> up = new ArrayList<>();
        for (DockItem item : StatusItems.top(top)) up.add(item.block());
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.BATTERY, DockBlock.CPU), up);
        assertFalse(DockLimits.all(DockLayouts.linked(top, DockLayoutDefaults.terminal())).toString(),
            DockLimits.check(DockLayouts.linked(top, DockLayoutDefaults.terminal())).isProblem());
        DockLayout hidden = StatusItems.placed(home, false, true);
        for (DockRow row : hidden.rows()) {
            for (DockItem item : row.itemsOf(0)) assertFalse(item.isBlock() && item.block().isStatus());
        }
        assertEquals("the typing row keeps its key", 2, hidden.rows().size());
    }
}
