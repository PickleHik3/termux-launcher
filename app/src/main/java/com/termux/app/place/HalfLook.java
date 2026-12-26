package com.termux.app.place;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceProperty;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.SurfaceSlot;

import java.util.Arrays;

/**
 * The look values one half of the wall dresses its chrome in (ADR 0013): the blur, opacity, grain
 * and tint the dock, the keyboard and the status bar resolve to there, and whether each still
 * follows that half's Look. A value, read once where the chrome is arranged or settles, so two
 * halves are compared without asking the store per frame.
 */
public final class HalfLook {

    /** The surfaces whose look is held per half, stack first. */
    private static final SurfaceSlot[] SLOTS = {SurfaceSlot.DOCK, SurfaceSlot.KEYBOARD,
        SurfaceSlot.STATUS};
    private static final SurfaceProperty[] PROPERTIES = {SurfaceProperty.BLUR,
        SurfaceProperty.OPACITY, SurfaceProperty.GRAIN, SurfaceProperty.TINT};
    /** Cells per slot: a value and a link for each property. */
    private static final int PER_SLOT = PROPERTIES.length * 2;
    /** Where the status bar's cells begin: after the dock's, the keyboard's and its backdrop. */
    private static final int STATUS_START = 2 * PER_SLOT + 1;
    private static final int CELLS = STATUS_START + PER_SLOT;

    /** A look with nothing read: the half of a launcher without preferences yet. */
    public static final HalfLook NONE = new HalfLook(new int[CELLS]);

    @NonNull private final int[] mCells;

    private HalfLook(@NonNull int[] cells) {
        mCells = cells;
    }

    /** The half's look as the preferences hold it now; {@link #NONE} without them. */
    @NonNull
    public static HalfLook read(@Nullable TermuxAppSharedPreferences preferences,
                                int pageId) {
        if (preferences == null) return NONE;
        int[] cells = new int[CELLS];
        int i = 0;
        for (SurfaceSlot slot : SLOTS) {
            for (SurfaceProperty property : PROPERTIES) {
                cells[i++] = preferences.getSurfaceValue(slot, property, pageId);
                cells[i++] = preferences.isSurfaceInheriting(slot, property, pageId) ? 1 : 0;
            }
            // The keyboard's whole-stack fade, its Opacity once detached, sits with the stack.
            if (slot == SurfaceSlot.KEYBOARD)
                cells[i++] = preferences.getInAppKeyboardBackdropOpacity(pageId);
        }
        return new HalfLook(cells);
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        return other instanceof HalfLook && Arrays.equals(mCells, ((HalfLook) other).mCells);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(mCells);
    }

    @NonNull
    @Override
    public String toString() {
        return "HalfLook" + Arrays.toString(mCells);
    }
}
