package com.termux.app.controlbar.dock.edit;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where a row or an item of one layout stands in another, when only the two layouts are known (Undo,
 * Revert): by what it is, never by its number, which may be another row's or item's by then. The Dock
 * may hold several alike, and two edits may come to the same Dock: where the layouts cannot tell which
 * it is, none is named rather than a wrong one. Pure.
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
        List<DockEdit.Spot> was = like(before, followed);
        List<DockEdit.Spot> now = like(after, followed);
        // The only one of its name on the Dock, wherever it went.
        if (was.size() == 1 && now.size() == 1) return now.get(0);
        DockItem there = DockEdit.itemAt(after, spot);
        boolean stands = there != null && same(there, followed);
        int row = alike(before.rows(), after.rows(), spot.row);
        // One of several: its row moved as it is, or it stands in its place. Where the two disagree, two
        // different edits come to the same Dock, and nobody can tell which it was.
        if (row >= 0) return stands && row != spot.row ? null : DockEdit.Spot.at(row, spot.page, followed);
        if (there == null || !onlyRowChanged(before.rows(), after.rows(), spot.row)) return null;
        // Its row alone changed: it stands in its place, or it was changed there (one less like it, one more like that).
        boolean changed = now.size() < was.size() && like(before, there).size() < like(after, there).size();
        return stands || changed ? DockEdit.Spot.at(spot.row, spot.page, there) : null;
    }

    /** Whether every row but row {@code row} stands where it stood, as it was. */
    private static boolean onlyRowChanged(@NonNull List<DockRow> was, @NonNull List<DockRow> now, int row) {
        if (was.size() != now.size()) return false;
        for (int i = 0; i < was.size(); i++) if (i != row && !was.get(i).equals(now.get(i))) return false;
        return true;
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
