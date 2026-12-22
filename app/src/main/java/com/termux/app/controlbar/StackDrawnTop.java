package com.termux.app.controlbar;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * Where what the accessory stack draws begins, read off its views (terl-kbd-room, pong 11-28): the
 * rows over the keyboard and the keyboard's column, each in the stack's own coordinates. The rows
 * count where they are drawn, not where they are laid out: Home's keyboard cover (#309) draws them
 * at their keyboard-down rect, under the keyboard, while their room stays laid out above it, and a
 * side's lane slid off the stack draws nothing there. A row host whose rows are all away draws
 * nothing either. {@link ControlBarPlacement#emptyTopPx} takes the two tops and answers how much
 * room the bar does not stand on.
 *
 * <p>At rest ({@code atRest}) the translations are left out: while another surface holds the
 * stack (the drawer, an editor) its writer draws nothing new, and the bar stands on the rest it
 * will draw when it lets go. Read on every frame the bar rides: it allocates nothing.
 */
public final class StackDrawnTop {

    private StackDrawnTop() {}

    /**
     * The top of the highest row {@code rows} draws, in its parent's coordinates, or -1 when it
     * draws none.
     */
    public static int rowsTopPx(@Nullable View rows, boolean atRest) {
        if (!shows(rows)) return -1;
        float top = Float.MAX_VALUE;
        if (rows instanceof ViewGroup && ((ViewGroup) rows).getChildCount() > 0) {
            ViewGroup group = (ViewGroup) rows;
            for (int i = 0; i < group.getChildCount(); i++) {
                float child = childTopPx(group.getChildAt(i), rows.getWidth(), atRest);
                if (!Float.isNaN(child)) top = Math.min(top, child);
            }
            if (top == Float.MAX_VALUE) return -1;
        } else {
            top = 0f;
        }
        return Math.max(0, Math.round(rows.getTop() + (atRest ? 0f : rows.getTranslationY()) + top));
    }

    /**
     * The keyboard column's drawn top in its parent's coordinates, or -1 when it is not shown: the
     * top of the highest thing it shows (the keyboard's card stands a gap below the column's top,
     * its host's top margin; pong round 4: the bar stood that gap higher than its own margin), the
     * column's own top when it holds nothing shown.
     */
    public static int keyboardTopPx(@Nullable View column, boolean atRest) {
        if (!shows(column)) return -1;
        float inner = 0f;
        if (column instanceof ViewGroup && ((ViewGroup) column).getChildCount() > 0) {
            ViewGroup group = (ViewGroup) column;
            float top = Float.MAX_VALUE;
            for (int i = 0; i < group.getChildCount(); i++) {
                float child = childTopPx(group.getChildAt(i), column.getWidth(), atRest);
                if (!Float.isNaN(child)) top = Math.min(top, child);
            }
            if (top != Float.MAX_VALUE) inner = top;
        }
        return Math.max(0, Math.round(column.getTop() + (atRest ? 0f : column.getTranslationY()) + inner));
    }

    /**
     * The top of {@code glass} (the keyboard's own glass) as drawn, in {@code stack}'s coordinates
     * (translations of the glass and of what it sits in counted, the stack's own left out), or -1
     * when the glass is not shown or is not inside the stack. The peek card rides on this, not on
     * the column's highest content, which a dock row or the height panel can supply.
     */
    public static int glassTopPx(@Nullable View glass, @Nullable View stack) {
        if (stack == null || !shows(glass)) return -1;
        float top = 0f;
        View view = glass;
        while (view != null && view != stack) {
            if (view.getVisibility() != View.VISIBLE) return -1;
            top += view.getTop() + view.getTranslationY();
            android.view.ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        if (view == null) return -1;
        return Math.max(0, Math.round(top));
    }

    /**
     * The bottom of {@code glass} as drawn, in {@code stack}'s coordinates: {@link #glassTopPx}'s
     * walk, with the bottom of every clip on the way counted (the stack's writer cuts a keyboard
     * sliding down from its bottom, {@code StackScene#keyboardTravelHiddenPx}), so a keyboard that
     * wears the band under the pill reveals it as it rises. -1 when the glass is not shown or is
     * not inside the stack. {@code clip} is the caller's scratch rect: nothing is allocated.
     */
    public static int glassBottomPx(@Nullable View glass, @Nullable View stack,
                                    @androidx.annotation.NonNull android.graphics.Rect clip) {
        if (stack == null || !shows(glass)) return -1;
        float bottom = glass.getHeight();
        View view = glass;
        while (view != null && view != stack) {
            if (view.getVisibility() != View.VISIBLE) return -1;
            if (view.getClipBounds(clip)) bottom = Math.min(bottom, clip.bottom);
            bottom += view.getTop() + view.getTranslationY();
            android.view.ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        if (view == null) return -1;
        return Math.max(0, Math.round(bottom));
    }

    /**
     * Where {@code card} ends as drawn, px from its own top: its height, less what the clips on it
     * and above it cut from its bottom (a keyboard sliding down ends where Android's navigation
     * begins). {@code clip} is the caller's scratch rect: nothing is allocated.
     */
    public static float shownBottomPx(@androidx.annotation.NonNull View card,
                                      @androidx.annotation.NonNull android.graphics.Rect clip) {
        float bottom = card.getHeight();
        float cardTop = 0f;
        View view = card;
        while (view != null) {
            if (view.getClipBounds(clip)) bottom = Math.min(bottom, clip.bottom - cardTop);
            cardTop += view.getTop() + view.getTranslationY();
            android.view.ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        return Math.max(0f, bottom);
    }

    /**
     * The glass's left in {@code stack}'s parent, walked up its parents (read at a layout, never
     * per frame); {@code dressedPx}, the side gap the keyboard was last dressed in, where the glass
     * is hidden (it keeps the left and width of its last layout, stale after a gap change), has no
     * size yet, or is not inside the stack.
     */
    public static int glassLeftPx(@Nullable View glass, @Nullable View stack, int dressedPx) {
        if (stack == null || glass == null || glass.getWidth() <= 0) return dressedPx;
        int left = 0;
        View view = glass;
        while (view != null && view != stack) {
            // A hidden ancestor leaves the glass VISIBLE with the bounds of its last layout.
            if (view.getVisibility() != View.VISIBLE) return dressedPx;
            left += view.getLeft();
            android.view.ViewParent parent = view.getParent();
            view = parent instanceof View ? (View) parent : null;
        }
        if (view == null) return dressedPx;
        return Math.max(0, stack.getLeft() + left);
    }

    /**
     * A row host's drawn top inside the rows, or NaN: shown, on the stack across its width, and, for
     * a host of rows, holding one that is shown.
     */
    private static float childTopPx(View child, int widthPx, boolean atRest) {
        if (!shows(child)) return Float.NaN;
        float tx = atRest ? 0f : child.getTranslationX();
        if (child.getRight() + tx <= 0f || child.getLeft() + tx >= widthPx) return Float.NaN;
        float top = child.getTop() + (atRest ? 0f : child.getTranslationY());
        if (!(child instanceof ViewGroup) || ((ViewGroup) child).getChildCount() == 0) return top;
        ViewGroup host = (ViewGroup) child;
        float inner = Float.MAX_VALUE;
        for (int i = 0; i < host.getChildCount(); i++) {
            View row = host.getChildAt(i);
            if (!shows(row)) continue;
            inner = Math.min(inner, row.getTop() + (atRest ? 0f : row.getTranslationY()));
        }
        return inner == Float.MAX_VALUE ? Float.NaN : top + inner;
    }

    private static boolean shows(@Nullable View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.getHeight() > 0
            && view.getWidth() > 0;
    }
}
