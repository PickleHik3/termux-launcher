package com.termux.app.things;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A provider that can take what the user picks in the Add sheet: Home widgets, the Dock, the pages
 * view. The sheet asks {@link #canPlace} to choose what it shows (in replace mode only entries that
 * fit the replaced thing's place, size and row), and {@link #place} when the user picks one. A
 * placement applies at once and goes into the one Undo journal as one step.
 */
public interface AddTarget {

    /**
     * Whether {@code item} can go in, beside the selection or, when {@code replacing} names one of
     * this target's things, in that thing's place keeping its size and row.
     */
    boolean canPlace(@NonNull AddItem item, @Nullable String replacing);

    /**
     * Places {@code item}; with {@code replacing}, swaps it in for that thing. Returns the new
     * thing's id, which edit mode selects, or null when it could not be placed (the target shows
     * the reason where the user looked).
     */
    @Nullable
    String place(@NonNull AddItem item, @Nullable String replacing);
}
