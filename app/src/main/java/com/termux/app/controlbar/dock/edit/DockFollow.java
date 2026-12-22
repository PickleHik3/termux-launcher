package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.List;

/**
 * Where a row or an item of one layout stands in another, when only the two layouts are known (Undo,
 * Revert): by what it is, never by its number, which may be another row's or item's by then. Pure.
 */
public final class DockFollow {

    private DockFollow() {}

    /** Row {@code row} of {@code before} in {@code after}, or -1 when it is gone. */
    public static int row(@NonNull DockLayout before, @NonNull DockLayout after, int row) {
        List<DockRow> was = before.rows();
        List<DockRow> now = after.rows();
        if (row < 0 || row >= was.size()) return -1;
        DockRow followed = was.get(row);
        if (row < now.size() && now.get(row).equals(followed)) return row;
        int moved = now.indexOf(followed);
        if (moved >= 0) return moved;
        // It was changed itself: it is still in its place, unless rows came or went or another stands there.
        return was.size() == now.size() && !was.contains(now.get(row)) ? row : -1;
    }

    /** The item at {@code spot} of {@code before} in {@code after}, or null when it is gone. */
    @Nullable
    public static DockEdit.Spot item(@NonNull DockLayout before, @NonNull DockLayout after, @NonNull DockEdit.Spot spot) {
        DockItem followed = DockEdit.itemAt(before, spot);
        if (followed == null) return null;
        DockItem there = DockEdit.itemAt(after, spot);
        if (there != null && same(there, followed)) return DockEdit.Spot.at(spot.row, spot.page, there);
        DockEdit.Spot moved = only(after, followed);
        if (moved != null) return moved;
        // Not there under its own name: the one in its place is it with something changed, unless it stood elsewhere.
        return there != null && !holds(before, there) && !holds(after, followed)
            ? DockEdit.Spot.at(spot.row, spot.page, there) : null;
    }

    private static boolean same(@NonNull DockItem a, @NonNull DockItem b) {
        return a.isBlock() ? a.block() == b.block() : !b.isBlock() && a.button().equals(b.button());
    }

    private static boolean holds(@NonNull DockLayout layout, @NonNull DockItem item) {
        for (DockRow row : layout.rows()) {
            for (List<DockItem> page : row.pages()) for (DockItem each : page) if (same(each, item)) return true;
        }
        return false;
    }

    /** Where {@code item} stands in {@code layout}; null when it does not, or more than one like it does. */
    @Nullable
    private static DockEdit.Spot only(@NonNull DockLayout layout, @NonNull DockItem item) {
        DockEdit.Spot found = null;
        for (int r = 0; r < layout.rows().size(); r++) {
            List<List<DockItem>> pages = layout.rows().get(r).pages();
            for (int p = 0; p < pages.size(); p++) {
                for (DockItem each : pages.get(p)) {
                    if (!same(each, item)) continue;
                    if (found != null) return null;
                    found = DockEdit.Spot.at(r, p, each);
                }
            }
        }
        return found;
    }
}
