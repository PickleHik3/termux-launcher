package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Where windows stand while the keyboard is up (spec "The tiling wall", The keyboard; ADR 0048
 * §6): they keep their places and only resize. The focused window takes the room above the
 * keyboard; a window above it becomes a strip along the top, one below a strip along the bottom
 * just above the keyboard, and one beside it a sliver on its own side, level with it. Only the
 * focused window changes its real size: the others are moved and clipped, covered rather than
 * resized, so nothing in them redraws. Pure; the desktop applies the answer to its frames.
 *
 * <p>Coordinates are the page's: windows as the layout placed them for the room with the keyboard
 * down, x along the strip, y from the room's top (0).
 */
public final class KeyboardRoom {

    /** A strip along the top or the bottom, in dp (Proposed, from the mock). */
    public static final float STRIP_DP = 60f;
    /** A sliver at the side, in dp (Proposed, from the mock). */
    public static final float SLIVER_DP = 44f;

    /** A window as laid out with the keyboard down. */
    public static final class Window {
        public final long id;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        public Window(long id, float left, float top, float right, float bottom) {
            this.id = id;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /**
     * A window as it stands with the keyboard up: its real bounds, moved by ({@code dx}, {@code dy})
     * and, when covered, clipped to the clip box (in its own coordinates, before the move).
     */
    public static final class Shown {
        public final long id;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        public final float dx;
        public final float dy;
        public final float clipLeft;
        public final float clipTop;
        public final float clipRight;
        public final float clipBottom;

        Shown(long id, float left, float top, float right, float bottom, float dx, float dy,
              float clipLeft, float clipTop, float clipRight, float clipBottom) {
            this.id = id;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.dx = dx;
            this.dy = dy;
            this.clipLeft = clipLeft;
            this.clipTop = clipTop;
            this.clipRight = clipRight;
            this.clipBottom = clipBottom;
        }

        /** Whether the window shows only part of itself (a strip or a sliver). */
        public boolean covered() {
            return !Float.isNaN(clipLeft);
        }

        static Shown as(@NonNull Window w) {
            return new Shown(w.id, w.left, w.top, w.right, w.bottom, 0f, 0f, Float.NaN, Float.NaN, Float.NaN, Float.NaN);
        }
    }

    private static final float EPS = 0.5f;

    private KeyboardRoom() {}

    /**
     * Whether the keyboard takes room from the windows: a docked in-app keyboard or the system IME
     * does; a floating in-app keyboard lies over the windows and takes none.
     */
    public static boolean takesRoom(boolean inAppShown, boolean inAppFloating, boolean imeVisible) {
        return (inAppShown && !inAppFloating) || imeVisible;
    }

    /**
     * The windows of {@code windows} as they stand with the keyboard up, the room ending at
     * {@code visibleBottom}; the view shows x from {@code viewLeft} to {@code viewRight}. Windows
     * off the view are left as they are. Null when the keyboard leaves every window whole (it is
     * down) or {@code focused} is not among them.
     */
    @Nullable
    public static List<Shown> arrange(@NonNull List<Window> windows, long focused, float viewLeft, float viewRight,
                                      float visibleBottom, float gap, float density) {
        return arrange(windows, focused, viewLeft, viewRight, visibleBottom, gap, density, false);
    }

    /**
     * As above; with {@code barAtBottom} the strip a window above or below shows is its bottom edge,
     * where the titlebar is, standing where its top strip would.
     */
    @Nullable
    public static List<Shown> arrange(@NonNull List<Window> windows, long focused, float viewLeft, float viewRight,
                                      float visibleBottom, float gap, float density, boolean barAtBottom) {
        Window f = null;
        float lowest = 0f;
        for (Window w : windows) {
            if (w.id == focused) f = w;
            if (w.right > viewLeft + EPS && w.left < viewRight - EPS) lowest = Math.max(lowest, w.bottom);
        }
        if (f == null || lowest <= visibleBottom + EPS) return null;
        float strip = STRIP_DP * density;
        float sliver = SLIVER_DP * density;
        boolean above = false;
        boolean below = false;
        Window leftOf = null;
        Window rightOf = null;
        for (Window w : windows) {
            if (w == f || !onView(w, viewLeft, viewRight)) continue;
            if (w.top < f.bottom - EPS && w.bottom > f.top + EPS) {
                if (w.right <= f.left + EPS) {
                    if (leftOf == null || w.right > leftOf.right) leftOf = w;
                } else if (w.left >= f.right - EPS) {
                    if (rightOf == null || w.left < rightOf.left) rightOf = w;
                }
            } else if (w.bottom <= f.top + EPS) {
                above = true;
            } else if (w.top >= f.bottom - EPS) {
                below = true;
            }
        }
        float top = above ? strip + gap : f.top;
        float bottom = below ? visibleBottom - strip - gap : visibleBottom;
        float left = leftOf == null ? f.left : Math.max(leftOf.left, viewLeft) + sliver + gap;
        float right = rightOf == null ? f.right : Math.min(rightOf.right, viewRight) - sliver - gap;
        List<Shown> out = new ArrayList<>(windows.size());
        for (Window w : windows) {
            if (w == f) {
                out.add(new Shown(w.id, left, top, right, bottom, 0f, 0f, Float.NaN, Float.NaN, Float.NaN, Float.NaN));
            } else if (!onView(w, viewLeft, viewRight)) {
                out.add(Shown.as(w));
            } else if (w == leftOf || w == rightOf) {
                // A sliver of its far side, level with the focused window.
                float shownLeft = w == leftOf ? Math.max(w.left, viewLeft) : Math.min(w.right, viewRight) - sliver;
                float clipLeft = shownLeft - w.left;
                out.add(new Shown(w.id, w.left, w.top, w.right, w.bottom, 0f, top - w.top,
                    clipLeft, 0f, clipLeft + sliver, bottom - top));
            } else if (w.bottom <= f.top + EPS) {
                float from = barAtBottom ? Math.max(0f, w.bottom - w.top - strip) : 0f;
                out.add(new Shown(w.id, w.left, w.top, w.right, w.bottom, 0f, -(w.top + from),
                    0f, from, w.right - w.left, from + strip));
            } else if (w.top >= f.bottom - EPS) {
                float from = barAtBottom ? Math.max(0f, w.bottom - w.top - strip) : 0f;
                out.add(new Shown(w.id, w.left, w.top, w.right, w.bottom, 0f, visibleBottom - strip - (w.top + from),
                    0f, from, w.right - w.left, from + strip));
            } else {
                // Beside, past the nearest neighbour: under the focused window, out of sight.
                out.add(new Shown(w.id, w.left, w.top, w.right, w.bottom, 0f, 0f, 0f, 0f, 0f, 0f));
            }
        }
        return out;
    }

    /** A layout as {@link #over} leaves it: the focused window's new bounds, and how the others are covered. */
    public static final class Covered {
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        /** Each covered window's move and clip, by its id. */
        @NonNull public final java.util.Map<Long, Shown> covers;

        Covered(@NonNull ScrollingLayoutPolicy.Layout layout, @NonNull java.util.Map<Long, Shown> covers) {
            this.layout = layout;
            this.covers = covers;
        }
    }

    /**
     * {@link #arrange} over a page's layout scrolled by {@code scroll}, the view {@code viewWidth}
     * wide: the focused window's placement takes its new bounds, the others keep theirs and are
     * listed with their cover. Null when the keyboard leaves every window whole.
     */
    @Nullable
    public static Covered over(@NonNull ScrollingLayoutPolicy.Layout layout, long focused, float scroll,
                               float viewWidth, float visibleBottom, float gap, float density) {
        return over(layout, focused, scroll, viewWidth, visibleBottom, gap, density, false);
    }

    /** As above, the covered windows' strips taken from their titlebar edge ({@code barAtBottom}: the bottom). */
    @Nullable
    public static Covered over(@NonNull ScrollingLayoutPolicy.Layout layout, long focused, float scroll,
                               float viewWidth, float visibleBottom, float gap, float density, boolean barAtBottom) {
        List<Window> windows = new ArrayList<>(layout.placements.size());
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            windows.add(new Window(p.windowId, p.left, p.top, p.right, p.bottom));
        }
        List<Shown> shown = arrange(windows, focused, scroll, scroll + viewWidth, visibleBottom, gap, density,
            barAtBottom);
        if (shown == null) return null;
        List<ScrollingLayoutPolicy.Placement> placements = new ArrayList<>(layout.placements.size());
        java.util.Map<Long, Shown> covers = new java.util.HashMap<>();
        for (int i = 0; i < shown.size(); i++) {
            Shown s = shown.get(i);
            ScrollingLayoutPolicy.Placement p = layout.placements.get(i);
            placements.add(s.id == focused
                ? new ScrollingLayoutPolicy.Placement(p.windowId, p.column, p.row, s.left, s.top, s.right, s.bottom) : p);
            if (s.covered()) covers.put(s.id, s);
        }
        return new Covered(new ScrollingLayoutPolicy.Layout(placements, layout.stripWidth), covers);
    }

    private static boolean onView(@NonNull Window w, float viewLeft, float viewRight) {
        return w.right > viewLeft + EPS && w.left < viewRight - EPS;
    }
}
