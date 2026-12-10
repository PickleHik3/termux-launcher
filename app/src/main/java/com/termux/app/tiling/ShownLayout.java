package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What a Workspace's page shows, worked out from its bays as laid out for the room with the
 * keyboard down: the row (or a full-screen window alone), the focused window maximised over the
 * room (#425), then the keyboard's fold or shortening (#487). The render places this, and the
 * landing frame's plan ({@link LandingPlan}) reads it, so the frame a carried window is shown
 * landing in is the frame the drop renders: one owner for the number (AGENTS.md).
 *
 * <p>Pure: no Android views.
 */
public final class ShownLayout {

    private ShownLayout() {}

    /** The room the page shows its windows in, as the render reads it. */
    public static final class Room {
        @NonNull public final KeyboardFold.Mode keyboardMode;
        /** The view's width, which shows the strip from its scroll. */
        public final float viewWidth;
        /** The viewport the bays are laid out for, keyboard down. */
        public final float viewportWidth;
        public final float viewportHeight;
        /** How far down the room stays visible above the keyboard; {@link #viewportHeight} or more with it down. */
        public final float visibleBottom;
        public final float gap;
        public final float density;
        public final boolean barAtBottom;
        /** A full-screen window's room. */
        public final float fullWidth;
        public final float fullHeight;

        public Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                    float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                    float fullHeight) {
            this.keyboardMode = keyboardMode;
            this.viewWidth = viewWidth;
            this.viewportWidth = viewportWidth;
            this.viewportHeight = viewportHeight;
            this.visibleBottom = visibleBottom;
            this.gap = gap;
            this.density = density;
            this.barAtBottom = barAtBottom;
            this.fullWidth = fullWidth;
            this.fullHeight = fullHeight;
        }

        /** The room {@code metrics} describe with the keyboard down. */
        @NonNull
        public static Room down(@NonNull Bays.Metrics metrics) {
            return new Room(KeyboardFold.Mode.SHORTEN, metrics.width, metrics.width, metrics.height, metrics.height,
                metrics.gap, metrics.density, false, metrics.width, metrics.height);
        }
    }

    /** A page's windows as shown. */
    public static final class Shown {
        /** The row as laid out, or the full-screen window alone. */
        @NonNull public final ScrollingLayoutPolicy.Layout row;
        /** {@link #row} with the maximised window over the room; {@link #row} itself when none is. */
        @NonNull public final ScrollingLayoutPolicy.Layout maxed;
        /** The keyboard's fold or shortening; null with the keyboard down or full screen. */
        @Nullable public final KeyboardFold.Arranged covered;
        /** What the page places. */
        @NonNull public final ScrollingLayoutPolicy.Layout layout;

        Shown(@NonNull ScrollingLayoutPolicy.Layout row, @NonNull ScrollingLayoutPolicy.Layout maxed,
              @Nullable KeyboardFold.Arranged covered) {
            this.row = row;
            this.maxed = maxed;
            this.covered = covered;
            this.layout = covered != null ? covered.layout : maxed;
        }

        /** Whether window {@code id} is placed and not folded away under the keyboard. */
        public boolean shows(long id) {
            KeyboardRoom.Shown cover = covered == null ? null : covered.covers.get(id);
            if (cover != null && (cover.clipRight <= cover.clipLeft || cover.clipBottom <= cover.clipTop)) return false;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.windowId == id) return true;
            return false;
        }
    }

    /**
     * The page of a Workspace whose bays are {@code arranged}, its strip shown from {@code scroll},
     * window {@code focused} in focus, {@code maximised} maximised and {@code fullScreen} full screen
     * (each {@link TilingStack#NO_WINDOW} for none), in {@code room}.
     */
    @NonNull
    public static Shown of(@NonNull Bays.Arranged arranged, float scroll, long focused, long maximised,
                           long fullScreen, @NonNull Room room) {
        boolean full = fullScreen != TilingStack.NO_WINDOW;
        ScrollingLayoutPolicy.Layout row = full
            ? ScrollingLayoutPolicy.single(fullScreen, room.fullWidth, room.fullHeight)
            : arranged.layout();
        long max = full ? TilingStack.NO_WINDOW : maximised;
        ScrollingLayoutPolicy.Layout maxed = max == TilingStack.NO_WINDOW ? row
            : MaximisedLayout.over(row, max, scroll, room.viewportWidth, room.viewportHeight);
        KeyboardFold.Arranged covered = full ? null
            : KeyboardFold.arrange(room.keyboardMode, maxed, focused, scroll, room.viewWidth, room.viewportHeight,
                room.visibleBottom, room.gap, room.density, room.barAtBottom);
        return new Shown(row, maxed, covered);
    }

    /**
     * {@code workspace}'s focused window when it is maximised (#425): it alone fills the room; the
     * Display place's one window always does (ADR 0055). {@link TilingStack#NO_WINDOW} otherwise;
     * a maximised window not in focus stands in its tile.
     */
    public static long maximisedOf(@NonNull TilingWorkspace workspace) {
        TilingWindow focused = workspace.focusedWindow();
        if (workspace.isDisplayPlace()) return focused == null ? TilingStack.NO_WINDOW : focused.id();
        return focused != null && focused.isMaximised() && !focused.isMinimised() && !focused.isFloat()
            ? focused.id() : TilingStack.NO_WINDOW;
    }
}
