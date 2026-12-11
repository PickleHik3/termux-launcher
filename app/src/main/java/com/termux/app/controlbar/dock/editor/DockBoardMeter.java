package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.dock.DockCells;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.List;

/**
 * Arrange's meter line under the board: how many cells of the Dock in front are free. Counted from
 * the layout's own occupancy ({@link DockCells}), on the rows that show now (keyboard down, or
 * typing while the Keyboard preview is on) at the page in front; the A–Z strip has no cells.
 */
public final class DockBoardMeter {

    private DockBoardMeter() {}

    /**
     * The lines of {@code layout}'s rows shown {@code typing} or not, the A-Z strip left out: the
     * Rows stepper's number (a band of two lines counts two, as the row limit counts them).
     */
    public static int lines(@NonNull DockLayout layout, boolean typing) {
        int lines = 0;
        for (DockRow row : layout.rowsShown(typing)) {
            if (row.countsAsRow()) lines += Math.max(1, row.lines());
        }
        return lines;
    }

    /** Every cell of those lines: the meter's total, of which {@link #freeCells} are free. */
    public static int totalCells(@NonNull DockLayout layout, boolean typing) {
        return lines(layout, typing) * layout.cells();
    }

    /** The free cells of {@code layout}'s rows shown {@code typing} or not, at page {@code page}. */
    public static int freeCells(@NonNull DockLayout layout, boolean typing, int page) {
        int free = 0;
        int cells = layout.cells();
        for (DockRow row : layout.rowsShown(typing)) {
            if (row.holdsOnlyAz()) continue;
            List<DockItem> items = row.itemsOf(DockPages.rowPage(row, page));
            int lines = Math.max(1, row.lines());
            for (int line = 0; line < lines; line++) {
                for (int cell = 0; cell < cells; cell++) {
                    if (DockCells.isFree(items, line, cell)) free++;
                }
            }
        }
        return free;
    }
}
