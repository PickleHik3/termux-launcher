package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.ReadingKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Status as separate items: the place chip, the window marks, each
 * reading, the notifications mark, the text size and the clock are each a block that stands once,
 * in the Dock or in the top row. Pure: the top row of a layout ({@link #top}, {@link #withTop}, {@link #withTopRow}).
 */
public final class StatusItems {

    private StatusItems() {}

    /** The readings the shipped layouts may show, in their order: the older switches can turn each off ({@link DockShippedLayouts.Source#readingsShown}). */
    public static final List<DockBlock> CLUSTER = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.BATTERY, DockBlock.WEATHER, DockBlock.MEDIA));

    /** The readings a shipped row holds after the chip and the marks. */
    static final List<DockBlock> SHIPPED_READINGS = Collections.unmodifiableList(java.util.Arrays.asList(
        DockBlock.CPU, DockBlock.MEMORY, DockBlock.WEATHER));

    /** The item that shows {@code kind}, as the bar's reading slot names its readings. */
    @NonNull
    public static DockBlock blockOf(@NonNull ReadingKind kind) {
        switch (kind) {
            case CPU: return DockBlock.CPU;
            case RAM: return DockBlock.MEMORY;
            case BATTERY: return DockBlock.BATTERY;
            case WEATHER: return DockBlock.WEATHER;
            default: return DockBlock.MEDIA;
        }
    }

    /** The most lines the top row holds: each is a row of the top bar the user sees. */
    public static final int MAX_TOP_LINES = 3;

    /**
     * Whether {@code row} may be the top row: up to {@link #MAX_TOP_LINES} lines on one page, as any Dock row of that size,
     * without the A-Z letters (the fan opens away from the screen's edge, and a line on top is too thin to hold it). The pinned apps stand there as one line of icons, one page, no dots.
     */
    public static boolean fitsTop(@NonNull DockRow row) {
        // The A-Z letters stand in the Dock or on a side of Home, never on top: their fan needs room that a one-line capsule at the screen's edge does not leave.
        if (row.lines() < 1 || row.lines() > MAX_TOP_LINES || row.pages().size() != 1 || row.holdsOnlyAz() || row.holds(DockBlock.AZ)) return false;
        for (DockItem item : row.itemsOf(0)) {
            DockBlock block = item.block();
            if (block == DockBlock.AZ) return false;
        }
        return true;
    }

    /** Whether the top row takes a line more: it holds something on each of its lines, and has fewer than its most. An empty one is a place itself. */
    public static boolean takesLine(@NonNull DockLayout layout) {
        int index = topIndex(layout);
        if (index < 0) return false;
        DockRow top = layout.rows().get(index);
        if (top.lines() >= MAX_TOP_LINES) return false;
        for (int line = 0; line < top.lines(); line++) if (top.lineIsEmpty(line)) return false;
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
     * {@code layout}'s top row as a layout of its own, its rows ordinary ones ({@code ALWAYS}), so
     * the top spot draws them as the Dock draws any row ({@link #topRows}); null when the top row is missing or empty.
     */
    @Nullable
    public static DockLayout topAsDock(@Nullable DockLayout layout, boolean sideways) {
        List<DockRow> rows = topRows(layout, sideways);
        return rows.isEmpty() ? null : layout.withRows(rows);
    }

    /**
     * The rows the top bar draws for {@code layout}'s top row, top to bottom: one for each of its
     * lines, two or more lines an item or a group stands across staying one; a line with nothing on
     * it is not drawn. {@code sideways} (the phone turned) each two one-line rows share a line, the
     * upper one on its left half. None when nothing stands on top.
     */
    @NonNull
    public static List<DockRow> topRows(@Nullable DockLayout layout, boolean sideways) {
        int index = topIndex(layout);
        if (index < 0) return Collections.emptyList();
        List<DockRow> rows = new ArrayList<>();
        // The one-line row last added, while it still has its line to itself.
        DockRow alone = null;
        for (DockRow row : layout.rows().get(index).withShow(DockRow.Show.ALWAYS).splitAtOpenLines()) {
            if (row.isEmpty()) continue;
            if (sideways && alone != null && row.lines() == 1) {
                rows.set(rows.size() - 1, beside(alone, row));
                alone = null;
            } else {
                rows.add(row);
                alone = row.lines() == 1 ? row : null;
            }
        }
        return rows;
    }

    /** One-line rows {@code left} and {@code right} on one line, each on its half. */
    @NonNull
    private static DockRow beside(@NonNull DockRow left, @NonNull DockRow right) {
        List<DockItem> items = new ArrayList<>(halved(left.itemsOf(0), 0));
        items.addAll(halved(right.itemsOf(0), DockLayout.UNITS / 2));
        return DockRow.of(left.show(), false, items)
            .withTrim(0, left.trim(0).halved(0).plus(right.trim(0).halved(DockLayout.UNITS / 2)));
    }

    @NonNull
    private static List<DockItem> halved(@NonNull List<DockItem> items, int from) {
        List<DockItem> out = new ArrayList<>(items.size());
        for (DockItem item : items) {
            int first = item.first() / 2;
            out.add(item.withFirst(from + first).withWidth(Math.max(1, item.end() / 2 - first)));
        }
        return out;
    }

    /**
     * {@code layout} with {@code items} as its top row, which is its last row: an edit never
     * moves the Dock's own rows, and the board shows the top row above them.
     */
    @NonNull
    public static DockLayout withTop(@NonNull DockLayout layout, @NonNull List<DockItem> items) {
        List<DockRow> rows = new ArrayList<>(layout.rows().size() + 1);
        for (DockRow row : layout.rows()) if (!row.isTop()) rows.add(row);
        int lines = 1;
        for (DockItem item : items) lines = Math.max(lines, item.lineEnd());
        rows.add(DockRow.of(DockRow.Show.TOP, false, items).withLines(lines));
        return layout.withRows(rows);
    }

    /**
     * A layout as it is always held: with one top row, empty when nothing stands on top, as its last
     * row. Every layout has one: Home's stands over Home, a Workspace's over its panes. The same layout when it is already so. An empty top row shows nowhere outside
     * the editor, where it is the board's place to drop a status item.
     */
    @NonNull
    public static DockLayout withTopRow(@NonNull DockLayout home) {
        List<DockRow> rows = home.rows();
        int tops = 0;
        for (DockRow row : rows) if (row.isTop()) tops++;
        if (tops == 1 && rows.get(rows.size() - 1).isTop()) return home;
        int at = topIndex(home);
        if (at < 0) return withTop(home, Collections.<DockItem>emptyList());
        // The first one stays as it is, its lines, groups and dividers with it.
        List<DockRow> held = new ArrayList<>(rows.size());
        for (DockRow row : rows) if (!row.isTop()) held.add(row);
        held.add(rows.get(at));
        return home.withRows(held);
    }

    /**
     * Every layout as it is always held: each that has a top ({@link DockLayoutKind#hasTop}) with one top row, last ({@link #withTopRow}); a linked
     * Linux apps follows Terminal's. The same layouts when they already are so.
     */
    @NonNull
    public static DockLayouts withTopRows(@NonNull DockLayouts layouts) {
        DockLayouts out = layouts;
        for (DockLayoutKind kind : DockLayoutKind.values()) {
            if (!kind.hasTop() || kind == DockLayoutKind.LINUX_APPS && out.isLinked()) continue;
            DockLayout layout = out.of(kind);
            DockLayout topped = withTopRow(layout);
            if (topped != layout) out = out.with(kind, topped);
        }
        return out;
    }
}
