package com.termux.app.controlbar.dock.editor;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.DockPages;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.List;

/**
 * How much room the Dock in front has free, for the Layout tab's table to know when to refresh.
 * Counted from the layout's own occupancy, on the rows that show now (keyboard down, or typing
 * while the Keyboard preview is on) at the page in front; the A–Z strip has no room.
 */
public final class DockBoardMeter {

    private DockBoardMeter() {}

    /**
     * The lines of {@code layout}'s rows shown {@code typing} or not, the A-Z strip left out (a band
     * of two lines counts two, as the row limit counts them).
     */
    public static int lines(@NonNull DockLayout layout, boolean typing) {
        int lines = 0;
        for (DockRow row : layout.rowsShown(typing)) {
            if (row.countsAsRow()) lines += Math.max(1, row.lines());
        }
        return lines;
    }

    /** All the room of those lines, in units: the total of which {@link #freeRoom} is free. */
    public static int totalRoom(@NonNull DockLayout layout, boolean typing) {
        return lines(layout, typing) * DockLayout.UNITS;
    }

    /** The free room of {@code layout}'s rows shown {@code typing} or not, at page {@code page}, in units. */
    public static int freeRoom(@NonNull DockLayout layout, boolean typing, int page) {
        int free = 0;
        for (DockRow row : layout.rowsShown(typing)) {
            if (row.holdsOnlyAz()) continue;
            List<DockItem> items = row.itemsOf(DockPages.rowPage(row, page));
            int lines = Math.max(1, row.lines());
            for (int line = 0; line < lines; line++) {
                int taken = 0;
                for (DockItem item : items) if (line >= item.line() && line < item.lineEnd()) taken += item.width();
                free += Math.max(0, DockLayout.UNITS - taken);
            }
        }
        return free;
    }
}
