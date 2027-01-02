package com.termux.app.controlbar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorGestures;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.controlbar.dock.model.DockRow;

/**
 * One button of the live Dock carried along it: the same drops and the same parting as Edit Dock,
 * read against the Dock as it stood when the button was lifted. It holds no view: {@link ControlBar}
 * shows {@link #shown} and stores {@link #result}.
 */
final class DockItemMove {

    @NonNull private final DockLayouts mLayouts;
    @NonNull private final DockLayoutKind mKind;
    @NonNull private final Geometry mGeometry;
    @NonNull private final Item mItem;
    /** The stored row of each row index the geometry names (a steady layout shows fewer than it stores). */
    @NonNull private final int[] mStoredRows;
    @NonNull private final DockEdit.Spot mSpot;
    private final int mGrabCell;
    @Nullable private DockEditorGestures.Drop mDrop;
    @Nullable private DockEdit.Result mResult;
    private boolean mAsked;

    private DockItemMove(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull Geometry geometry,
                         @NonNull Item item, @NonNull int[] storedRows, boolean playerAway, float x) {
        mLayouts = layouts;
        mKind = kind;
        mGeometry = geometry;
        mItem = item;
        mStoredRows = storedRows;
        DockEdit.Spot spot = stored(item.spot.row, item.spot.page, item.spot.first, item.spot.line);
        DockItem there = playerAway ? DockEdit.itemAt(layouts.of(kind), spot) : null;
        // It widened to the left over a player that is away: its own place starts where the player's ends.
        if (there != null && there.isBlock() && there.media().hides()) {
            spot = stored(item.spot.row, item.spot.page, there.end(), item.spot.line);
        }
        mSpot = spot;
        Row row = geometry.row(item.spot.row);
        int cell = row == null ? item.spot.first : row.unitAt(x);
        mGrabCell = Math.max(item.spot.first, Math.min(item.end() - 1, cell));
    }

    /**
     * Lifts {@code item} of {@code geometry}, the Dock showing {@code shown} of {@code layouts}, with
     * the finger at {@code x}; null when what is shown is not what is stored, row for row (Minimal's
     * Dock), so nothing here can be moved. {@code drawn} is {@code shown} as the geometry has it: with
     * nothing playing, less a player that is away then ({@link com.termux.app.controlbar.dock.PlayerAway}).
     */
    @Nullable
    static DockItemMove lift(@NonNull DockLayouts layouts, @NonNull DockLayoutKind kind, @NonNull DockLayout shown,
                             @NonNull DockLayout drawn, @NonNull Geometry geometry, @NonNull Item item, float x) {
        // Linux apps while linked is Terminal's layout, and is changed there (as Edit Dock does).
        if (kind == DockLayoutKind.LINUX_APPS && layouts.isLinked()) kind = DockLayoutKind.TERMINAL;
        java.util.List<DockRow> stored = layouts.of(kind).rows();
        int[] rows = new int[shown.rows().size()];
        int at = 0;
        for (int i = 0; i < rows.length; i++) {
            java.util.List<java.util.List<DockItem>> pages = shown.rows().get(i).pages();
            // A row that is not shown now is passed over; an equal one hidden beside it reads the same.
            while (at < stored.size() && !(stored.get(at).pages().equals(pages)
                && stored.get(at).isTop() == shown.rows().get(i).isTop()
                && !(layouts.of(kind).steady() && stored.get(at).show() == DockRow.Show.TYPING))) at++;
            if (at >= stored.size()) return null;
            rows[i] = at++;
            // A line closed with the player gone: the lines of the geometry are not the stored ones.
            if (drawn.rows().get(i).lines() != shown.rows().get(i).lines()) return null;
        }
        if (item.spot.row < 0 || item.spot.row >= rows.length) return null;
        DockItemMove move = new DockItemMove(layouts, kind, geometry, item, rows, !drawn.equals(shown), x);
        DockItem carried = DockEdit.itemAt(layouts.of(kind), move.mSpot);
        return carried == null || carried.isBlock() ? null : move;
    }

    @NonNull
    private DockEdit.Spot stored(int row, int page, int first, int line) {
        return DockEdit.Spot.of(mStoredRows[row], page, first, line);
    }

    /** The finger is at ({@code x}, {@code y}) of the geometry; true when what is shown may have changed. */
    boolean to(float x, float y) {
        DockEditorGestures.Drop drop = DockEditorGestures.carryDrop(mGeometry, mItem, mGrabCell, mItem.spot.line, x, y);
        // The first place always counts: the Dock is still drawn with the button in it.
        if (mAsked && java.util.Objects.equals(drop, mDrop)) return false;
        mAsked = true;
        mDrop = drop;
        mResult = drop == null ? null
            : DockEdit.move(mLayouts, mKind, mSpot, mStoredRows[drop.row], drop.page, drop.first, drop.line);
        return true;
    }

    /** The Dock without the carried button: the rest parted for it where it would land, else as they stand. */
    @NonNull
    DockLayout shown() {
        DockEdit.Result result = mResult;
        DockLayout stored = mLayouts.of(mKind);
        if (result != null && result.isOk() && result.spot() != null
            && result.layouts().of(mKind).rows().size() == stored.rows().size()) {
            return DockEdit.lifted(result.layouts().of(mKind), result.spot(), false);
        }
        return DockEdit.lifted(stored, mSpot, false);
    }

    /** What a lift now gives; null off the Dock. A refusal says why. */
    @Nullable
    DockEdit.Result result() {
        return mResult;
    }

    @NonNull
    DockLayouts before() {
        return mLayouts;
    }

    /** Where the carried button stands in {@link #before}. */
    @NonNull
    DockEdit.Spot spot() {
        return mSpot;
    }
}
