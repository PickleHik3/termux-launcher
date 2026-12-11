package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Status as separate items (spec "Status", 2026-12-08): the place chip, the window marks, each
 * reading, the notifications mark, the text size and the clock are each a block that stands once,
 * in the Dock or in the top row. Pure: the items the table offers ({@link #ITEMS}), the top row of
 * a layout ({@link #top}, {@link #withTop}, {@link #withTopRow}).
 */
public final class StatusItems {

    private StatusItems() {}

    /** Every status item, in the order the table lists them. */
    public static final List<DockBlock> ITEMS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.PLACE, DockBlock.MARKS, DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY,
        DockBlock.WEATHER, DockBlock.NOTIFICATIONS, DockBlock.TEXT_SIZE, DockBlock.CLOCK, DockBlock.MEDIA));

    /** The readings the shipped layouts may show, in their order: the older switches can turn each off ({@link DockShippedLayouts.Source#readingsShown}). */
    public static final List<DockBlock> CLUSTER = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY, DockBlock.WEATHER, DockBlock.MEDIA));

    /** The readings a shipped row holds after the chip and the marks. */
    static final List<DockBlock> SHIPPED_READINGS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER));

    /** The item that shows {@code kind}, as the bar's reading slot names its readings. */
    @NonNull
    public static DockBlock blockOf(@NonNull com.termux.app.controlbar.ReadingKind kind) {
        switch (kind) {
            case CPU: return DockBlock.CPU;
            case RAM: return DockBlock.MEMORY;
            case BATTERY: return DockBlock.BATTERY;
            case WEATHER: return DockBlock.WEATHER;
            default: return DockBlock.MEDIA;
        }
    }

    /**
     * Whether {@code row} may be the top row: one line on one page, as any Dock row of that size,
     * without the A-Z letters (the fan opens away from the screen's edge, and one line is too thin to hold it). The pinned apps stand there as one line of icons, one page, no dots.
     */
    public static boolean fitsTop(@NonNull DockRow row) {
        // The A-Z letters stand in the Dock or on a side of Home, never on top: their fan needs room that a one-line capsule at the screen's edge does not leave.
        if (row.lines() != 1 || row.pages().size() != 1 || row.holdsOnlyAz() || row.holds(DockBlock.AZ)) return false;
        for (DockItem item : row.itemsOf(0)) {
            DockBlock block = item.block();
            if (block == DockBlock.AZ) return false;
        }
        return true;
    }

    /** The index of {@code layout}'s top row, or -1. */
    public static int topIndex(@Nullable DockLayout layout) {
        if (layout == null) return -1;
        List<DockRow> rows = layout.rows();
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).isTop()) return i;
        return -1;
    }

    /** The items of {@code layout}'s top row; none when it has no top row. */
    @NonNull
    public static List<DockItem> top(@Nullable DockLayout layout) {
        int index = topIndex(layout);
        return index < 0 ? Collections.<DockItem>emptyList() : layout.rows().get(index).itemsOf(0);
    }

    /**
     * {@code layout}'s top row as a layout of its own, the row an ordinary one ({@code ALWAYS}), so
     * the top spot draws it as the Dock draws any row; null when the top row is missing or empty.
     */
    @Nullable
    public static DockLayout topAsDock(@Nullable DockLayout layout) {
        int index = topIndex(layout);
        if (index < 0) return null;
        DockRow top = layout.rows().get(index);
        if (top.itemsOf(0).isEmpty()) return null;
        return layout.withRows(Collections.singletonList(top.withShow(DockRow.Show.ALWAYS)));
    }

    /**
     * {@code layout} with {@code items} as its top row, which is its last row: an edit never
     * moves the Dock's own rows, and the board shows the top row above them.
     */
    @NonNull
    public static DockLayout withTop(@NonNull DockLayout layout, @NonNull List<DockItem> items) {
        List<DockRow> rows = new ArrayList<>(layout.rows().size() + 1);
        for (DockRow row : layout.rows()) if (!row.isTop()) rows.add(row);
        rows.add(DockRow.of(DockRow.Show.TOP, false, items));
        return layout.withRows(rows);
    }

    /**
     * A layout as it is always held: with one top row, empty when nothing stands on top, as its last
     * row. Every layout has one: Home's stands over Home, a Workspace's over its windows. The same layout when it is already so. An empty top row shows nowhere outside
     * the editor, where it is the board's place to drop a status item.
     */
    @NonNull
    public static DockLayout withTopRow(@NonNull DockLayout home) {
        List<DockRow> rows = home.rows();
        int tops = 0;
        for (DockRow row : rows) if (row.isTop()) tops++;
        if (tops == 1 && rows.get(rows.size() - 1).isTop()) return home;
        return withTop(home, top(home));
    }

    /**
     * Every layout as it is always held: each with one top row, last ({@link #withTopRow}); a linked
     * Linux apps follows Terminal's. The same layouts when they already are so.
     */
    @NonNull
    public static DockLayouts withTopRows(@NonNull DockLayouts layouts) {
        DockLayouts out = layouts;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (kind == DockLayoutKind.LINUX_APPS && out.isLinked()) continue;
            DockLayout layout = out.of(kind);
            DockLayout topped = withTopRow(layout);
            if (topped != layout) out = out.with(kind, topped);
        }
        return out;
    }
}
