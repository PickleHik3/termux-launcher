package com.termux.app.launcher.az;

import android.graphics.RectF;

import androidx.annotation.NonNull;

import com.termux.app.launcher.model.LauncherAppEntry;

import java.util.List;

/**
 * The Dock's Pinned apps row, lent to the A-Z scrub when the letters ride it: while a finger holds
 * a letter, the letter's apps stand in the pins' place, and the finger slides up onto the row to
 * pick one. With no row to ride (the letters on a side of Home, or a Dock with no Pinned apps) the
 * scrub fans its own floating strip instead ({@link AzFloatingStripPolicy}).
 *
 * <p>Everything here is in screen coordinates, the space the scrub hit-tests in.
 */
public interface AzPinnedRow {

    /** The row's rectangle on screen; false, {@code out} untouched, when it is not shown. */
    boolean boundsOnScreen(@NonNull RectF out);

    /** How many apps the row shows at once. */
    int capacity();

    /**
     * Shows {@code apps} in the pins' place; an empty list puts the pins back where they were. The
     * ring round the app under the finger is the scrub's own layer's, not the row's.
     */
    void show(@NonNull List<LauncherAppEntry> apps);

    /**
     * Whether the apps {@link #show} last put up still stand: the row can give its pins back on its
     * own (a tap on one of them, another place in front, the terminal's app search taking it).
     */
    boolean holdsApps();

    /**
     * The slot of the shown apps under the screen point, its icon's rectangle on screen in
     * {@code iconOut}; -1 when the point is on none.
     */
    int slotAt(float screenX, float screenY, @NonNull RectF iconOut);
}
