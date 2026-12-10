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
    public void theTopRowHoldsStatusItemsOnlyOnceInAnyLayout() {
        DockRow button = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.key("esc", 0)));
        DockLayout bad = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), button);
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(bad).reason());
        DockRow clock = DockRow.of(DockRow.Show.TOP, false, Collections.singletonList(DockTestKit.block(DockBlock.CLOCK, 0, 2)));
        DockLayout twice = DockTestKit.layout(DockTestKit.always(DockTestKit.block(DockBlock.PINNED_APPS, 0, 8)), clock,
            DockRow.of(DockRow.Show.TOP, false, Collections.<DockItem>emptyList()));
        assertEquals(DockLimits.Reason.BAD_TOP_ROW, DockLimits.check(twice).reason());
        // A Workspace's layout holds its own top row, drawn over its windows.
        DockLayout terminal = DockTestKit.layout(DockTestKit.always(DockTestKit.key("esc", 0)), clock);
        DockLayouts layouts = DockLayouts.linked(DockLayoutDefaults.home(true, false, false), terminal);
        assertFalse(DockLimits.check(layouts).isProblem());
    }

    @Test
    public void theTopRowIsNotRemovedMovedOrShownElsewhere() {
        DockLayouts layouts = DockLayoutDefaults.shipped(true, false, false);
        DockLayout home = StatusItems.withTopRow(layouts.of(DockLayoutKind.HOME));
        layouts = layouts.with(DockLayoutKind.HOME, home);
        int top = StatusItems.topIndex(home);
        DockLayoutKind kind = DockLayoutKind.HOME;
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.TOP_ROW_STAYS,
            com.termux.app.controlbar.dock.edit.DockEdit.removeRow(layouts, kind, top).message());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, top, 0).isOk());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, 0, top).isOk());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, top, DockRow.Show.ALWAYS).isOk());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.setShow(layouts, kind, 0, DockRow.Show.TOP).isOk());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.setEveryPage(layouts, kind, top, true).isOk());
        assertFalse(com.termux.app.controlbar.dock.edit.DockEdit.addPage(layouts, kind, top).isOk());
        // The Dock's own rows still move among themselves.
        assertTrue(com.termux.app.controlbar.dock.edit.DockEdit.moveRow(layouts, kind, 0, 1).isOk());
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
