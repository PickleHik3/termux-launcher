package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * Which item stands on a unit of a page: the one answer to occupancy in a band of lines (spec
 * "Rows × columns and tall items"). A cell is a unit on a line; an item covers every cell of its
 * width on every one of its lines, so a tall item takes the cells under it and a one-line item
 * leaves the lines above and below it free. The editor's checks, its empty-cell marks, the edits
 * and the Settings switches all ask here rather than reading columns alone. Pure.
 */
public final class DockCells {

    private DockCells() {}

    /** The index in {@code items} of the item covering {@code cell} on {@code line}, or -1 when the cell is free. */
    public static int indexAt(@NonNull List<DockItem> items, int line, int cell) {
        for (int i = 0; i < items.size(); i++) if (items.get(i).covers(line, cell)) return i;
        return -1;
    }

    /** The item covering {@code cell} on {@code line}, or null when the cell is free. */
    @Nullable
    public static DockItem at(@NonNull List<DockItem> items, int line, int cell) {
        int at = indexAt(items, line, cell);
        return at < 0 ? null : items.get(at);
    }

    /** Whether no item covers {@code cell} on {@code line}. */
    public static boolean isFree(@NonNull List<DockItem> items, int line, int cell) {
        return indexAt(items, line, cell) < 0;
    }

    /** Whether {@code candidate}'s cells, on every line it covers, are free of every item but {@code skip}. */
    public static boolean fits(@NonNull List<DockItem> items, @NonNull DockItem candidate, @Nullable DockItem skip) {
        for (DockItem item : items) {
            if (item != skip && item.overlaps(candidate)) return false;
        }
        return true;
    }

    /**
     * The first unit of the first free run {@code width} units wide on {@code line} of a line
     * {@link DockLayout#UNITS} across, left to right, or -1; {@code skip} counts as free.
     */
    public static int firstFreeRun(@NonNull List<DockItem> items, int width, int line, @Nullable DockItem skip) {
        int at = 0;
        while (at + width <= DockLayout.UNITS) {
            int blockedTo = -1;
            for (DockItem item : items) {
                if (item == skip || line < item.line() || line >= item.lineEnd()) continue;
                if (item.first() < at + width && at < item.end()) blockedTo = Math.max(blockedTo, item.end());
            }
            if (blockedTo < 0) return at;
            at = blockedTo;
        }
        return -1;
    }

    /** Whether an item of {@code items} covers both line {@code line - 1} and line {@code line}. */
    public static boolean crosses(@NonNull List<DockItem> items, int line) {
        for (DockItem item : items) if (item.line() < line && item.lineEnd() > line) return true;
        return false;
    }
}
