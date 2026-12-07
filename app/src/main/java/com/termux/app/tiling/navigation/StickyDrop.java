package com.termux.app.tiling.navigation;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Sticky borders between landing places (spec landing-frame "Carry: changing landing place"): the
 * place a carried window would land in holds until the finger is clearly inside the next one,
 * {@link #MARGIN_DP} past the border in every direction, so a finger resting on a border never
 * makes the landing frame flutter. One rule covers every border: a window's side against its top
 * or bottom (the diagonal), its centre against a side, a window against a gap.
 *
 * <p>Pure: no Android views.
 */
public final class StickyDrop {

    private StickyDrop() {}

    /** How far past a border the finger goes before the landing place changes, in dp. */
    public static final float MARGIN_DP = 12f;

    /** The landing place under a point, as the hit test answers it. */
    public interface Probe {
        @NonNull
        NavigationDrop.Drop at(float x, float y);
    }

    /** Whether two drops land the same way: same kind, same window, same side. */
    public static boolean same(@Nullable NavigationDrop.Drop a, @Nullable NavigationDrop.Drop b) {
        if (a == null || b == null) return a == b;
        if (a.type != b.type || a.targetId != b.targetId) return false;
        // A tab join has no side.
        return a.type == NavigationDrop.Type.TAB || a.side == b.side;
    }

    /**
     * The drop for the finger at ({@code x}, {@code y}) when {@code held} was shown last: the new
     * place {@code probe} answers there once the points {@code marginPx} left, right, above and
     * below the finger all answer it too, else {@code held}. No held place takes the new one at once.
     */
    @NonNull
    public static NavigationDrop.Drop hold(@Nullable NavigationDrop.Drop held, @NonNull Probe probe, float x, float y,
                                           float marginPx) {
        return hold(held, probe::at, x, y, marginPx, StickyDrop::same);
    }

    /** Any landing place under a point: a drop, or a drop with its tab slot. */
    public interface PlaceProbe<T> {
        @NonNull
        T at(float x, float y);
    }

    /** Whether two landing places land the same way. */
    public interface Same<T> {
        boolean same(@NonNull T a, @NonNull T b);
    }

    /**
     * {@link #hold(NavigationDrop.Drop, Probe, float, float, float)} for any landing place: a tab
     * row's insertion slot holds the same way as a window's side, so a finger resting on a tab's
     * middle or on the row's edge never makes the frame flutter either.
     */
    @NonNull
    public static <T> T hold(@Nullable T held, @NonNull PlaceProbe<T> probe, float x, float y, float marginPx,
                             @NonNull Same<T> same) {
        T now = probe.at(x, y);
        if (held == null || same.same(held, now)) return now;
        if (!same.same(now, probe.at(x - marginPx, y))) return held;
        if (!same.same(now, probe.at(x + marginPx, y))) return held;
        if (!same.same(now, probe.at(x, y - marginPx))) return held;
        if (!same.same(now, probe.at(x, y + marginPx))) return held;
        return now;
    }
}
