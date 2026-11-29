package com.termux.app.tiling;

import androidx.annotation.NonNull;

/**
 * Where Auto puts a window opened "here" (the bar's New window here, leader+J, an app opened from
 * search here): the one owner of the rule (ADR 0045, spec section A), in this order:
 *
 * <ol>
 *   <li>The focused column is full width: it halves and the new window is a half column right of
 *   it ({@link Step#HALVE}). In landscape, once two halves stand side by side, the focused one and
 *   its half neighbour narrow to thirds and the new window is a third ({@link Step#THIRDS}).</li>
 *   <li>The focused column is narrower and holds one window (not a tab group): the new window
 *   stacks below it, when both halves stay usable ({@link Step#STACK}).</li>
 *   <li>Otherwise a new column of the focused column's width, right of it ({@link Step#NEW_COLUMN}).</li>
 * </ol>
 *
 * <p>A tab group is never split into: the new window goes beside the group. Pure: no Android.
 */
public final class AutoPlacement {

    private AutoPlacement() {}

    /** How the new window is placed. */
    public enum Step { HALVE, THIRDS, STACK, NEW_COLUMN }

    /** The landscape thirds' width. */
    public static final float THIRD = 1f / 3f;

    private static final float HALF = 0.5f;
    private static final float EPSILON = 0.01f;

    /** The step, and for {@link Step#THIRDS} the half column beside the focused one that narrows too. */
    public static final class Decision {
        @NonNull public final Step step;
        /** The top window of the half neighbour that narrows to a third; {@link ScrollingLayoutPolicy#NO_WINDOW} otherwise. */
        public final long neighbour;

        Decision(@NonNull Step step, long neighbour) {
            this.step = step;
            this.neighbour = neighbour;
        }
    }

    /**
     * Where a window opened beside {@code focused} goes in {@code state} laid out in {@code v}.
     * {@code tabGroup}: the focused window is a tab of a group. {@code minWidthPx} and
     * {@code minHeightPx}: the larger of the focused window's and the new window's usable minimum
     * (a terminal about 40 columns by 8 rows, a Linux app its own).
     */
    @NonNull
    public static Decision place(@NonNull ScrollingLayoutPolicy.State state,
                                 @NonNull ScrollingLayoutPolicy.Viewport v, long focused, boolean tabGroup,
                                 float minWidthPx, float minHeightPx) {
        int index = state.columnIndexOf(focused);
        if (index < 0) return new Decision(Step.NEW_COLUMN, ScrollingLayoutPolicy.NO_WINDOW);
        ScrollingLayoutPolicy.Column column = state.column(index);
        if (column.widthFraction >= 1f - EPSILON) return new Decision(Step.HALVE, ScrollingLayoutPolicy.NO_WINDOW);
        if (v.landscape && Math.abs(column.widthFraction - HALF) < EPSILON) {
            long neighbour = halfNeighbour(state, index);
            if (neighbour != ScrollingLayoutPolicy.NO_WINDOW) return new Decision(Step.THIRDS, neighbour);
        }
        if (column.windowCount() == 1 && !tabGroup && stackFits(column, v, minWidthPx, minHeightPx)) {
            return new Decision(Step.STACK, ScrollingLayoutPolicy.NO_WINDOW);
        }
        return new Decision(Step.NEW_COLUMN, ScrollingLayoutPolicy.NO_WINDOW);
    }

    /** Whether two windows stacked in {@code column} would each be at least the minimum. */
    static boolean stackFits(@NonNull ScrollingLayoutPolicy.Column column, @NonNull ScrollingLayoutPolicy.Viewport v,
                             float minWidthPx, float minHeightPx) {
        float width = ScrollingLayoutPolicy.widthPx(column.widthFraction, v);
        float half = Math.max(0f, v.height - v.gap) / 2f;
        return width >= minWidthPx && half >= minHeightPx;
    }

    /** The top window of a half column beside column {@code index} (the right one first), else none. */
    private static long halfNeighbour(@NonNull ScrollingLayoutPolicy.State state, int index) {
        for (int at : new int[] {index + 1, index - 1}) {
            if (at < 0 || at >= state.columnCount()) continue;
            ScrollingLayoutPolicy.Column beside = state.column(at);
            if (Math.abs(beside.widthFraction - HALF) < EPSILON) return beside.windowAt(0);
        }
        return ScrollingLayoutPolicy.NO_WINDOW;
    }

    /**
     * {@code synced} (the state with {@code opened} already a column right of {@code focused}'s, or
     * stacked under it for {@link Step#STACK}) settled by {@code decision}: halves, thirds, or the
     * new column at the focused column's width.
     */
    @NonNull
    public static ScrollingLayoutPolicy.State settle(@NonNull Decision decision,
                                                     @NonNull ScrollingLayoutPolicy.State synced,
                                                     @NonNull ScrollingLayoutPolicy.Viewport v,
                                                     long focused, long opened) {
        switch (decision.step) {
            case HALVE:
                return ScrollingLayoutPolicy.splitBeside(synced, v, focused, opened);
            case THIRDS: {
                ScrollingLayoutPolicy.State out = ScrollingLayoutPolicy.withWidthOf(synced, v, decision.neighbour, THIRD, true);
                out = ScrollingLayoutPolicy.withWidthOf(out, v, focused, THIRD, true);
                return ScrollingLayoutPolicy.withWidthOf(out, v, opened, THIRD, true);
            }
            case NEW_COLUMN:
                return ScrollingLayoutPolicy.matchWidth(synced, v, focused, opened);
            case STACK:
            default:
                return synced;
        }
    }
}
