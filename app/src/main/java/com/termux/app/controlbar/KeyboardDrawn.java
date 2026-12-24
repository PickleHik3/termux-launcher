package com.termux.app.controlbar;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

/**
 * Where the launcher's keyboard is drawn in its container (the stack the bar stands on), read off
 * its views on every frame the bar rides: it allocates nothing.
 */
public final class KeyboardDrawn {

    private KeyboardDrawn() {}

    /**
     * The room {@code stack} keeps above the highest thing {@code column}, the keyboard's column in
     * it, shows: a Floating keyboard's card stands a gap below the column's top (pong round 4: the
     * bar stood that gap higher than its own margin). 0 when it shows nothing or is elsewhere.
     */
    public static int emptyTopPx(@Nullable View column, @Nullable View stack) {
        if (!shows(column) || column.getParent() != stack || !(column instanceof ViewGroup)) return 0;
        ViewGroup group = (ViewGroup) column;
        int top = Integer.MAX_VALUE;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (shows(child)) top = Math.min(top, child.getTop());
        }
        return top == Integer.MAX_VALUE ? 0 : Math.max(0, column.getTop() + top);
    }

    /**
     * The top of {@code glass} (the keyboard's own glass) as drawn, in {@code stack}'s coordinates
     * (translations of the glass and of what it sits in counted, the stack's own left out), or -1
     * when the glass is not shown or is not inside the stack. The peek card rides on this, not on
     * the column's highest content, which the height panel can supply.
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
     * walk, with the bottom of every clip on the way counted (a keyboard sliding down is cut from
     * its bottom), so a keyboard that wears the band under the pill reveals it as it rises. -1 when
     * the glass is not shown or is not inside the stack. {@code clip} is the caller's scratch rect:
     * nothing is allocated.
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

    private static boolean shows(@Nullable View view) {
        return view != null && view.getVisibility() == View.VISIBLE && view.getHeight() > 0
            && view.getWidth() > 0;
    }
}
