package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where a row or an item of one layout stands in another, when only the two layouts are known (Undo,
 * Revert): by what it is, never by its number, which may be another row's or item's by then. The Dock
 * may hold several alike: they keep their order while they stay as many, and once one came or went
 * nobody can tell which, so none is named rather than a wrong one. Pure.
 */
public final class DockFollow {

    private DockFollow() {}

    /** Row {@code row} of {@code before} in {@code after}, or -1 when it is gone or cannot be told. */
    public static int row(@NonNull DockLayout before, @NonNull DockLayout after, int row) {
        List<DockRow> was = before.rows();
        List<DockRow> now = after.rows();
        if (row < 0 || row >= was.size()) return -1;
        int moved = alike(was, now, row);
        if (moved >= 0) return moved;
        // It was changed itself: as many rows, one less like it, and one more like the one in its place.
        return was.size() == now.size() && fewer(was, now, was.get(row)) && fewer(now, was, now.get(row)) ? row : -1;
    }

    /** The item at {@code spot} of {@code before} in {@code after}, or null when it is gone or cannot be told. */
    @Nullable
    public static DockEdit.Spot item(@NonNull DockLayout before, @NonNull DockLayout after, @NonNull DockEdit.Spot spot) {
        DockItem followed = DockEdit.itemAt(before, spot);
        if (followed == null) return null;
        // With its row, where that moved as it is.
        int row = alike(before.rows(), after.rows(), spot.row);
        if (row >= 0) return DockEdit.Spot.at(row, spot.page, followed);
        DockItem there = DockEdit.itemAt(after, spot);
        if (there != null && same(there, followed)) return DockEdit.Spot.at(spot.row, spot.page, there);
        List<DockEdit.Spot> was = like(before, followed);
        List<DockEdit.Spot> now = like(after, followed);
        if (was.size() == now.size()) {
            // Those that stand where one like them stood did not move; the others did, in their order.
            List<DockEdit.Spot> left = new ArrayList<>(was);
            left.removeAll(now);
            now.removeAll(was);
            int nth = left.indexOf(DockEdit.Spot.at(spot.row, spot.page, followed));
            return nth >= 0 && nth < now.size() ? now.get(nth) : null;
        }
        // One less like it, and one more like the one in its place: it was changed itself.
        return there != null && now.size() < was.size() && like(before, there).size() < like(after, there).size()
            ? DockEdit.Spot.at(spot.row, spot.page, there) : null;
    }

    /** The row of {@code now} that is row {@code row} of {@code was}, both holding as many equal ones; else -1. */
    private static int alike(@NonNull List<DockRow> was, @NonNull List<DockRow> now, int row) {
        DockRow followed = was.get(row);
        if (Collections.frequency(was, followed) != Collections.frequency(now, followed)) return -1;
        int nth = Collections.frequency(was.subList(0, row), followed);
        for (int i = 0; i < now.size(); i++) if (now.get(i).equals(followed) && nth-- == 0) return i;
        return -1;
    }

    /** Whether {@code now} holds fewer rows equal to {@code row} than {@code was}. */
    private static boolean fewer(@NonNull List<DockRow> was, @NonNull List<DockRow> now, @NonNull DockRow row) {
        return Collections.frequency(now, row) < Collections.frequency(was, row);
    }

    private static boolean same(@NonNull DockItem a, @NonNull DockItem b) {
        return a.isBlock() ? a.block() == b.block() : !b.isBlock() && a.button().equals(b.button());
    }

    /** Where every item like {@code item} stands in {@code layout}, in reading order. */
    @NonNull
    private static List<DockEdit.Spot> like(@NonNull DockLayout layout, @NonNull DockItem item) {
        List<DockEdit.Spot> found = new ArrayList<>();
        for (int r = 0; r < layout.rows().size(); r++) {
            List<List<DockItem>> pages = layout.rows().get(r).pages();
            for (int p = 0; p < pages.size(); p++) {
                for (DockItem each : pages.get(p)) if (same(each, item)) found.add(DockEdit.Spot.at(r, p, each));
            }
        }
        return found;
    }
}
