package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

/**
 * The status row is one row that stands in the Dock or at the top, never both, and its items
 * (the place chip, the marks and the readings: {@link DockBlock#isStatus}) are offered only to the
 * bar that holds it. Pure: which bar holds it ({@link #holder}), which items each bar draws
 * ({@link #forDock}, {@link #topItems}) and which it may be offered ({@link #offered},
 * {@link #topAddable}); the views apply the answers.
 *
 * <p>The row's items live in Home's editable layout under every place, stock or saved (the shipped
 * Home always holds the row), so an edit saved while status is on top or hidden keeps them where the
 * user put them. Placement is applied only when drawing: the live Dock drops them ({@link #forDock}),
 * the editor's staged Dock shows their cells reserved, and the top bar draws them ({@link #topItems}).
 *
 * <p>The status row is Home's. A Workspace's place block is that Workspace's own chip and capsule,
 * not status, and stays in its Dock under every place. The row is the first row of Home's layout
 * that holds a status block; status blocks on any other row are dormant while the row is on top
 * (they stay in the stored layout and come back with the Dock) and the top bar never draws them.
 *
 * <p>Where status stands is {@link StatusPlacement} alone ({@code bar.status_place}). The older
 * status-bar edge model ({@code PlaceLayoutStore.statusBarEdge}, {@code StatusBarController}) lays
 * out the legacy terminal status strip, a different surface; nothing here reads it and it never
 * decides the status row.
 */
public final class StatusRow {

    private StatusRow() {}

    /** The bar that holds the status row. */
    public enum Bar {
        /** The Dock's own row. */
        DOCK,
        /** The bar under Android's status bar. */
        TOP,
        /** Neither: status is hidden. */
        NONE
    }

    /** The bar that holds the status row for a stored place (unknown reads as the Dock). */
    @NonNull
    public static Bar holder(@Nullable String place) {
        String of = StatusPlacement.of(place);
        if (StatusPlacement.TOP.equals(of)) return Bar.TOP;
        if (StatusPlacement.HIDDEN.equals(of)) return Bar.NONE;
        return Bar.DOCK;
    }

    /**
     * Whether {@code block} may be offered to the Dock's Add sheet while status stands in
     * {@code place}: the status blocks only when the Dock holds the row; every other block always.
     */
    public static boolean offered(@NonNull DockBlock block, @Nullable String place) {
        return !block.isStatus() || holder(place) == Bar.DOCK;
    }

    /**
     * As {@link #offered(DockBlock, String)} for the layout of {@code kind} being edited. The status
     * row is Home's, and its items are offered only to the bar that holds it (spec "one edit mode"):
     * a Workspace's Dock is offered its own place chip (the Workspace chip) under every place and
     * never the row's marks or readings. {@link #forDock} keeps the chip in its Dock the same way.
     */
    public static boolean offered(@NonNull DockLayoutKind kind, @NonNull DockBlock block,
                                  @Nullable String place) {
        if (kind != DockLayoutKind.HOME) return !block.isStatus() || block == DockBlock.PLACE;
        return offered(block, place);
    }

    /**
     * {@code layout}, the one {@code kind} takes, as the Dock draws it while status stands in
     * {@code place}: Home's status blocks are dropped unless the Dock holds the row, so an item
     * never shows in both bars. Other layouts, and a layout with none to drop, come back as they
     * are (the same instance).
     */
    @NonNull
    public static DockLayout forDock(@NonNull DockLayoutKind kind, @NonNull DockLayout layout,
                                     @Nullable String place) {
        if (kind != DockLayoutKind.HOME || holder(place) == Bar.DOCK) return layout;
        List<DockRow> rows = new ArrayList<>(layout.rows().size());
        boolean changed = false;
        for (DockRow row : layout.rows()) {
            DockRow next = row;
            for (int p = 0; p < row.pages().size(); p++) {
                List<DockItem> page = row.pages().get(p);
                List<DockItem> kept = new ArrayList<>(page.size());
                for (DockItem item : page) {
                    if (!(item.isBlock() && item.block().isStatus())) kept.add(item);
                }
                if (kept.size() != page.size()) next = next.withPage(p, kept);
            }
            if (next != row) changed = true;
            rows.add(next);
        }
        return changed ? layout.withRows(rows) : layout;
    }

    /** The cells the top bar's row is laid across: Home's layout's, else the default. */
    public static int topCells(@Nullable DockLayout home) {
        return home == null ? DockLayout.DEFAULT_CELLS : home.cells();
    }

    /**
     * The items the top bar draws, left to right: the status blocks of the status row of
     * {@code home} (the first row holding one) with the spans they have there, so each stands where
     * it does in the Dock. Home's layout always carries the row, stock or saved (the shipped Home
     * holds it under every place), so a layout with no status blocks is the user's own answer and the
     * bar draws none; only no layout at all (not read yet) draws the shipped row's items.
     */
    @NonNull
    public static List<DockItem> topItems(@Nullable DockLayout home) {
        // A Status item stands in the bar as its pieces, each in its share of the item's cells.
        return oneLine(com.termux.app.controlbar.dock.StatusPieces.expandAll(rowItems(home)));
    }

    /**
     * {@code items} as the top bar's one line holds them: each on line 0 in its own cells, in cell
     * order. The status row may be a band of lines where two blocks share cells on different lines;
     * on one line the upper one keeps the cells and the lower one is not drawn on top (it still
     * stands in the Dock's row).
     */
    @NonNull
    static List<DockItem> oneLine(@NonNull List<DockItem> items) {
        boolean flat = true;
        for (DockItem item : items) flat &= item.line() == 0;
        if (flat) return items;
        List<DockItem> out = new ArrayList<>(items.size());
        for (DockItem item : items) {
            DockItem flatItem = item.withLine(0);
            boolean taken = false;
            for (DockItem kept : out) taken |= kept.overlaps(flatItem);
            if (!taken) out.add(flatItem);
        }
        Collections.sort(out, (a, b) -> Integer.compare(a.first(), b.first()));
        return Collections.unmodifiableList(out);
    }

    /** The status blocks of Home's status row, on whichever line of it each stands. */
    @NonNull
    private static List<DockItem> rowItems(@Nullable DockLayout home) {
        if (home == null) return statusItems(DockLayoutDefaults.statusRow(DockLayout.DEFAULT_CELLS));
        for (DockRow row : home.rows()) {
            List<DockItem> items = statusItems(row);
            if (!items.isEmpty()) return items;
        }
        return Collections.emptyList();
    }

    /**
     * The status blocks the top bar's own Add list offers: those {@link #topItems} does not draw
     * yet, in the order of {@link DockBlock#values}. Wave 2's one Add sheet calls this for "the
     * status bar's items".
     */
    @NonNull
    public static List<DockBlock> topAddable(@Nullable DockLayout home) {
        // Every status block the row holds counts, a lower-line one the bar leaves out included.
        // Status is one item: offered while the row holds no status of its own (old separate pieces count).
        List<DockItem> held = rowItems(home);
        if (held.isEmpty()) return Collections.singletonList(DockBlock.STATUS);
        // Loose pieces an older row could not merge into a Status: the missing ones are offered one by
        // one; beside a Status nothing is.
        EnumSet<DockBlock> missing = EnumSet.of(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS);
        for (DockItem item : held) {
            if (item.block() == DockBlock.STATUS) return Collections.emptyList();
            missing.remove(item.block());
        }
        return new ArrayList<>(missing);
    }

    /** Whether the top bar stands: it holds the row, Home is in front and the Dock itself is shown. */
    public static boolean topShown(@Nullable String place, boolean home, boolean dockShown) {
        return holder(place) == Bar.TOP && home && dockShown;
    }

    /** The status blocks of {@code row}'s first page, in the row's order. */
    @NonNull
    private static List<DockItem> statusItems(@NonNull DockRow row) {
        List<DockItem> out = new ArrayList<>();
        for (DockItem item : row.itemsOf(0)) {
            if (item.isBlock() && item.block().isStatus()) out.add(item);
        }
        return out;
    }
}
