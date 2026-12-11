package com.termux.app.controlbar.dock;

import androidx.annotation.NonNull;

import java.util.List;

/**
 * Which row the app matches of a {@code %word} at a prompt borrow (spec "App search from the
 * prompt"): the row holding the Pinned apps block when one shows, else the first row that shows, else
 * none, and then a row appears for the search and leaves with it.
 */
public final class DockSearchRow {

    /** The answer when no row shows. */
    public static final int APPEARS = -1;

    private DockSearchRow() {}

    /**
     * The index in {@link DockLayout#rows()} of the shown row the matches borrow, or {@link #APPEARS}.
     * Only what {@code page} (0-based) shows counts: a turning row its own page in front, an
     * every-page row its first page. The A-Z strip is never borrowed: it is a strip, not a row of
     * the Dock proper.
     */
    public static int pick(@NonNull DockLayout layout, boolean typing, int page) {
        List<DockRow> rows = layout.rows();
        int first = APPEARS;
        for (int i = 0; i < rows.size(); i++) {
            DockRow row = rows.get(i);
            if (!row.shows(typing) || row.holdsOnlyAz()) continue;
            if (holdsOn(row, page)) return i;
            if (first == APPEARS) first = i;
        }
        return first;
    }

    private static boolean holdsOn(@NonNull DockRow row, int page) {
        for (DockItem item : row.itemsOf(page)) if (item.block() == DockBlock.PINNED_APPS) return true;
        return false;
    }
}
