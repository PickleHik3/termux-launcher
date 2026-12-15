package com.termux.app.launcher.widget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A multi-pick on Home (ADR 0015 §5, project-docs/active/home-multi-pick-2026-12-02.md): the held
 * stack of items one carry takes together, and where they land. Pure, so every rule is testable
 * without a view or a store.
 *
 * <ul>
 *   <li>The stack starts with the item the finger lifted; every tap of another finger on a Home
 *   item adds that item at the end ({@link #add}), and a tap on the place a picked item left takes
 *   it out again ({@link #remove}). The lifted item never leaves the stack.</li>
 *   <li>Nothing moves in the store while the stack is held: every item stays at its origin, shown
 *   empty, so a drop that lands nowhere puts nothing back but the pictures.</li>
 *   <li>A drop on a Home cell lays the items out from the drop cell in pick order
 *   ({@link #layout}): the first at the drop cell, or the nearest free cell when it is taken; each
 *   next in the next free place in reading order after it. Whatever does not fit spills onto the
 *   next pages, then onto new pages after the last.</li>
 *   <li>A drop on an app or folder makes or joins that folder when every item is an app that can
 *   join it ({@link #canMergeInto}); otherwise it lays out from that cell.</li>
 *   <li>A drop on the dock pins the apps in pick order ({@link #dockInsertOrder}); folders and
 *   widgets fly back.</li>
 *   <li>A dock pin tapped by another finger joins too ({@link #addFromDock}): it lays out as a
 *   one-cell app; on the dock it stays where it is; a stack holding one never merges.</li>
 * </ul>
 */
public final class HomeMultiPick {

    /** One picked item, as it stood where it was picked. */
    public static final class Item {
        @NonNull public final LauncherWidgetRecord origin;
        /**
         * The dock pin this item was picked from ({@link #addFromDock}), or null for a Home item.
         * Such an item's origin is an app icon standing on no page ({@link #OFF_HOME}).
         */
        @Nullable public final String dockKey;

        Item(@NonNull LauncherWidgetRecord origin, @Nullable String dockKey) {
            this.origin = origin;
            this.dockKey = dockKey;
        }

        public int id() { return origin.appWidgetId; }

        /** Whether it was picked off the dock rather than a Home page. */
        public boolean fromDock() { return dockKey != null; }
    }

    /** The page a dock pick's icon stands on: none of Home's. */
    public static final int OFF_HOME = Integer.MAX_VALUE;
    /** Ids for dock picks, counting down from here, clear of Home's record keys. */
    private static final int FIRST_DOCK_ID = Integer.MIN_VALUE / 2;

    /** Where one item lands. */
    public static final class Placement {
        public final int id;
        public final int page;
        @NonNull public final WidgetCellRect cell;

        Placement(int id, int page, @NonNull WidgetCellRect cell) {
            this.id = id;
            this.page = page;
            this.cell = cell;
        }

        @Override public String toString() { return id + "@" + page + ":" + cell; }
    }

    /** A drop's layout: where each item lands, in pick order, and the pages Home then has. */
    public static final class Layout {
        @NonNull public final List<Placement> placements;
        /** Items with no place even on an empty page: they fly back. */
        @NonNull public final List<Integer> unplaced;
        /** The page count after the drop: more than before when the stack spilled onto new pages. */
        public final int pageCount;

        Layout(@NonNull List<Placement> placements, @NonNull List<Integer> unplaced,
               int pageCount) {
            this.placements = Collections.unmodifiableList(placements);
            this.unplaced = Collections.unmodifiableList(unplaced);
            this.pageCount = pageCount;
        }
    }

    private final ArrayList<Item> items = new ArrayList<>();

    /** A stack holding only the item the finger lifted. */
    public HomeMultiPick(@NonNull LauncherWidgetRecord lifted) {
        items.add(new Item(lifted, null));
    }

    /** How many items the stack holds, the lifted one included. */
    public int size() { return items.size(); }

    /** The item the finger lifted: always the first. */
    @NonNull public Item first() { return items.get(0); }

    /** The items in pick order. */
    @NonNull public List<Item> items() { return Collections.unmodifiableList(items); }

    public boolean contains(int id) { return indexOf(id) >= 0; }

    /** Adds {@code record} at the end; false when it is already in the stack. */
    public boolean add(@NonNull LauncherWidgetRecord record) {
        if (contains(record.appWidgetId)) return false;
        items.add(new Item(record, null));
        return true;
    }

    /**
     * Adds the dock pin keyed {@code dockKey}, app {@code app}, at the end: it lays out as a one-cell
     * app icon. False when that pin is already in the stack.
     */
    public boolean addFromDock(@NonNull String dockKey, @NonNull AppRef app) {
        int next = FIRST_DOCK_ID;
        for (Item item : items) {
            if (dockKey.equals(item.dockKey)) return false;
            if (item.fromDock()) next = Math.min(next, item.id() - 1);
        }
        items.add(new Item(LauncherWidgetRecord.app(next, app, new WidgetCellRect(0, 0, 1, 1),
            OFF_HOME, null), dockKey));
        return true;
    }

    /** The item picked off the dock pin {@code dockKey}, or null. */
    @Nullable public Item dockItem(@NonNull String dockKey) {
        for (Item item : items) if (dockKey.equals(item.dockKey)) return item;
        return null;
    }

    /** Whether any item was picked off the dock. */
    public boolean hasDockItems() {
        for (Item item : items) if (item.fromDock()) return true;
        return false;
    }

    /** Takes the item {@code id} out; null when it is not there or is the lifted one. */
    @Nullable public Item remove(int id) {
        int index = indexOf(id);
        if (index <= 0) return null;
        return items.remove(index);
    }

    /**
     * Whether a release over {@code target} joins every item to it as a folder: every item is an
     * app icon, none twice, none already in the folder or the same app as the icon, the target is
     * not in the stack itself, and the folder has room for all of them under {@code capacity}.
     */
    public boolean canMergeInto(@Nullable LauncherWidgetRecord target, int capacity) {
        if (target == null || contains(target.appWidgetId)) return false;
        if (!target.isApp() && !target.isFolder()) return false;
        // A dock pin joins a Home folder only through its own carry: the stack lays out instead.
        if (hasDockItems()) return false;
        Set<String> seen = new HashSet<>();
        if (target.isApp()) {
            if (target.appRef() == null) return false;
            seen.add(target.appRef().stableId());
        } else {
            for (LauncherWidgetRecord.FolderApp app : target.folderApps()) seen.add(app.stableId());
        }
        for (Item item : items) {
            AppRef app = item.origin.isApp() ? item.origin.appRef() : null;
            if (app == null || !seen.add(app.stableId())) return false;
        }
        return seen.size() <= HomeFolderPolicy.clampCapacity(capacity);
    }

    /**
     * The folder a release over {@code target} makes when {@link #canMergeInto} allows it, under
     * the target's key in its cell: onto an app icon, the picked apps in pick order then the
     * target, named after the first picked as a single drop names it; onto a folder, the picked
     * apps join at the end. Null when it does not merge.
     */
    @Nullable
    public LauncherWidgetRecord mergedFolder(@Nullable LauncherWidgetRecord target, int capacity,
                                             @NonNull String fallbackName) {
        if (!canMergeInto(target, capacity)) return null;
        List<LauncherWidgetRecord.FolderApp> picked = new ArrayList<>();
        for (Item item : items) {
            LauncherWidgetRecord.FolderApp app = HomeFolderPolicy.entryOf(item.origin);
            if (app == null) return null;
            picked.add(app);
        }
        if (target.isFolder()) {
            List<LauncherWidgetRecord.FolderApp> apps = new ArrayList<>(target.folderApps());
            apps.addAll(picked);
            return target.withFolder(target.folderName(), apps);
        }
        LauncherWidgetRecord.FolderApp own = HomeFolderPolicy.entryOf(target);
        if (own == null) return null;
        picked.add(own);
        return LauncherWidgetRecord.folder(target.appWidgetId,
            HomeFolderPolicy.name(picked.get(0).label, fallbackName), picked, target.cell,
            target.page);
    }

    /**
     * The apps to pin on the dock, in the order to hand them to it: each is put down at the same
     * slot, which pushes the one before it along, so the last picked goes first and the row reads
     * in pick order. Folders and widgets are left out; they fly back.
     */
    @NonNull public List<Item> dockInsertOrder() {
        ArrayList<Item> apps = new ArrayList<>();
        for (int i = items.size() - 1; i >= 0; i--) {
            LauncherWidgetRecord origin = items.get(i).origin;
            if (origin.isApp() && origin.appRef() != null) apps.add(items.get(i));
        }
        return apps;
    }

    /**
     * Lays the stack out from the cell ({@code column}, {@code row}) on {@code dropPage} of a Home
     * of {@code pageCount} pages, in pick order. The items' own places count as free: they leave
     * them. A widget takes the first place where its whole span is free.
     */
    @NonNull
    public Layout layout(@NonNull WidgetGridDefinition grid, int pageCount, int dropPage,
                         int column, int row, @NonNull HomeItemPlacementPolicy.Pages pages) {
        Set<Integer> leaving = new HashSet<>();
        for (Item item : items) leaving.add(item.id());
        Map<Integer, boolean[]> taken = new HashMap<>();
        List<Placement> placements = new ArrayList<>();
        List<Integer> unplaced = new ArrayList<>();
        int count = Math.max(1, pageCount);
        int page = Math.max(0, Math.min(count - 1, dropPage));
        int cursor = -1;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            int w = item.origin.cell.columnSpan();
            int h = item.origin.cell.rowSpan();
            if (w < 1 || h < 1 || w > grid.columns || h > grid.rows) {
                unplaced.add(item.id());
                continue;
            }
            int at = -1;
            if (i == 0) {
                boolean[] occupied = occupied(taken, grid, page, count, pages, leaving);
                int c = clamp(column, 0, grid.columns - w);
                int r = clamp(row, 0, grid.rows - h);
                at = fits(occupied, grid, c, r, w, h) ? r * grid.columns + c
                    : nearest(occupied, grid, w, h, column, row);
            } else {
                at = firstAfter(occupied(taken, grid, page, count, pages, leaving), grid, cursor,
                    w, h);
            }
            while (at < 0) {
                // Spill: the next page from its first cell, and past the last a new page.
                page++;
                if (page >= count) count = page + 1;
                cursor = -1;
                boolean[] occupied = occupied(taken, grid, page, count, pages, leaving);
                at = firstAfter(occupied, grid, cursor, w, h);
            }
            int c = at % grid.columns;
            int r = at / grid.columns;
            WidgetCellRect cell = new WidgetCellRect(c, r, c + w, r + h);
            mark(occupied(taken, grid, page, count, pages, leaving), grid, cell);
            placements.add(new Placement(item.id(), page, cell));
            cursor = at;
        }
        return new Layout(placements, unplaced, Math.max(count, pageCount));
    }

    private int indexOf(int id) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).id() == id) return i;
        return -1;
    }

    /** Page {@code page}'s taken cells, row by row; a page past the last is empty. */
    @NonNull
    private static boolean[] occupied(@NonNull Map<Integer, boolean[]> taken,
                                      @NonNull WidgetGridDefinition grid, int page, int pageCount,
                                      @NonNull HomeItemPlacementPolicy.Pages pages,
                                      @NonNull Set<Integer> leaving) {
        boolean[] cells = taken.get(page);
        if (cells != null) return cells;
        cells = new boolean[grid.columns * grid.rows];
        if (page < pageCount) {
            for (LauncherWidgetRecord record : pages.onPage(page)) {
                if (leaving.contains(record.appWidgetId)) continue;
                mark(cells, grid, record.cell);
            }
        }
        taken.put(page, cells);
        return cells;
    }

    private static void mark(@NonNull boolean[] cells, @NonNull WidgetGridDefinition grid,
                             @NonNull WidgetCellRect rect) {
        for (int r = Math.max(0, rect.top); r < Math.min(grid.rows, rect.bottom); r++) {
            for (int c = Math.max(0, rect.left); c < Math.min(grid.columns, rect.right); c++) {
                cells[r * grid.columns + c] = true;
            }
        }
    }

    private static boolean fits(@NonNull boolean[] cells, @NonNull WidgetGridDefinition grid,
                                int column, int row, int w, int h) {
        if (column < 0 || row < 0 || column + w > grid.columns || row + h > grid.rows) return false;
        for (int r = row; r < row + h; r++) {
            for (int c = column; c < column + w; c++) {
                if (cells[r * grid.columns + c]) return false;
            }
        }
        return true;
    }

    /** The first free place in reading order strictly after index {@code after}, or -1. */
    private static int firstAfter(@NonNull boolean[] cells, @NonNull WidgetGridDefinition grid,
                                  int after, int w, int h) {
        for (int index = Math.max(0, after + 1); index < grid.columns * grid.rows; index++) {
            if (fits(cells, grid, index % grid.columns, index / grid.columns, w, h)) return index;
        }
        return -1;
    }

    /** The free place whose corner is nearest ({@code column}, {@code row}); reading order breaks ties. */
    private static int nearest(@NonNull boolean[] cells, @NonNull WidgetGridDefinition grid,
                               int w, int h, int column, int row) {
        int best = -1;
        long bestDistance = Long.MAX_VALUE;
        for (int index = 0; index < grid.columns * grid.rows; index++) {
            int c = index % grid.columns;
            int r = index / grid.columns;
            if (!fits(cells, grid, c, r, w, h)) continue;
            long dc = c - column, dr = r - row;
            long distance = dc * dc + dr * dr;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = index;
            }
        }
        return best;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
