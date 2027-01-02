package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.controlbar.dock.model.DockTrim;

import java.util.ArrayList;
import java.util.List;

/**
 * Layouts drawn on the old cell grid, brought onto units ({@link DockLayout#UNITS}): the shipped
 * sets are still written in cells of a {@code cells}-wide line, and a saved layout from before the
 * canvas (format 3) is read in cells.
 * Each passes through {@link #toUnits} once. Pure.
 */
public final class DockCellLayouts {

    /** The cells the shipped sets are drawn on, and an old saved layout with no cells line had. */
    public static final int SHIPPED_CELLS = 10;

    /** A key's width in the shipped sets: one of their cells, a tenth of the line. */
    public static final int SHIPPED_KEY_WIDTH = DockLayout.UNITS / SHIPPED_CELLS;

    private DockCellLayouts() {}

    /**
     * {@code width} units as shipped keys across ({@link #SHIPPED_CELLS} to the line), at least one:
     * the count an item's form is chosen by ({@code DockItemForm}, the Workspaces reel), so a block
     * wears the same form at the same share of the line as it did on the shipped grid.
     */
    public static int cellsOf(int width) {
        return Math.max(1, Math.round(width * (float) SHIPPED_CELLS / DockLayout.UNITS));
    }

    /** Unit of cell edge {@code cell} on a line of {@code cells} cells. */
    public static int unit(int cell, int cells) {
        return DockLayout.unitOfCell(cell, cells);
    }

    /** {@code layout}, whose items, groups and dividers stand on a line of {@code cells} cells, on units. */
    @NonNull
    public static DockLayout toUnits(@NonNull DockLayout layout, int cells) {
        List<DockRow> rows = new ArrayList<>(layout.rows().size());
        for (DockRow row : layout.rows()) rows.add(toUnits(row, cells));
        return new DockLayout(rows, layout.steady(), layout.look(), layout.frequent());
    }

    /** {@code row}, standing on a line of {@code cells} cells, on units. */
    @NonNull
    public static DockRow toUnits(@NonNull DockRow row, int cells) {
        List<List<DockItem>> pages = new ArrayList<>(row.pages().size());
        List<DockTrim> trims = new ArrayList<>(row.pages().size());
        for (int p = 0; p < row.pages().size(); p++) {
            pages.add(toUnits(row.pages().get(p), cells));
            trims.add(toUnits(row.trim(p), cells));
        }
        return new DockRow(pages, trims, row.show(), row.everyPage(), row.lines());
    }

    /** {@code items}, standing on a line of {@code cells} cells, on units. */
    @NonNull
    public static List<DockItem> toUnits(@NonNull List<DockItem> items, int cells) {
        List<DockItem> out = new ArrayList<>(items.size());
        for (DockItem item : items) out.add(toUnits(item, cells));
        return out;
    }

    /** {@code item}, standing on a line of {@code cells} cells, on units. */
    @NonNull
    public static DockItem toUnits(@NonNull DockItem item, int cells) {
        int first = unit(item.first(), cells);
        return item.withFirst(first).withWidth(unit(item.end(), cells) - first);
    }

    @NonNull
    private static DockTrim toUnits(@NonNull DockTrim trim, int cells) {
        if (trim.isEmpty()) return trim;
        List<DockGroup> groups = new ArrayList<>(trim.groups().size());
        for (DockGroup group : trim.groups()) {
            int first = unit(group.first(), cells);
            groups.add(new DockGroup(group.line(), first, group.lines(), unit(group.end(), cells) - first));
        }
        List<DockDivider> dividers = new ArrayList<>(trim.dividers().size());
        for (DockDivider divider : trim.dividers()) {
            dividers.add(new DockDivider(divider.line(), unit(divider.cell(), cells)));
        }
        return DockTrim.of(groups, dividers);
    }
}
