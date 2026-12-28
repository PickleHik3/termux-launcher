package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * What a Workspace's page shows, worked out from its windows as laid out for the room with the
 * keyboard down: the row (or a full-screen pane alone), the focused pane maximised over the
 * room (#425), then the keyboard's fold or shortening (#487). The render places this, and the
 * landing frame's plan ({@link LandingPlan}) reads it, so the frame a carried pane is shown
 * landing in is the frame the drop renders: one owner for the number (AGENTS.md).
 *
 * <p>Pure: no Android views.
 */
public final class ShownLayout {

    private ShownLayout() {}

    /** The room the page shows its panes in, as the render reads it. */
    public static final class Room {
        @NonNull public final KeyboardFold.Mode keyboardMode;
        /** The view's width, which shows the strip from its scroll. */
        public final float viewWidth;
        /** The viewport the windows are laid out for, keyboard down. */
        public final float viewportWidth;
        public final float viewportHeight;
        /** How far down the room stays visible above the keyboard; {@link #viewportHeight} or more with it down. */
        public final float visibleBottom;
        public final float gap;
        public final float density;
        public final boolean barAtBottom;
        /** A full-screen pane's room. */
        public final float fullWidth;
        public final float fullHeight;
        /** The capsules' room a folded page keeps ({@link KeyboardFold.Reserve}). */
        @NonNull public final KeyboardFold.Reserve foldReserve;
        /** How far past the keyboard's room a title bar at the bottom ends, px ({@link KeyboardFold.Arranged#bareBelow}). */
        public final float lineBelow;
        /** How far a pane over the whole room goes on past it at that side ({@link Windows.Metrics#withSides}). */
        final float sideLeft;
        final float sideRight;

        public Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                    float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                    float fullHeight) {
            this(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density, barAtBottom,
                fullWidth, fullHeight, KeyboardFold.Reserve.NONE, 0f);
        }

        public Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                    float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                    float fullHeight, @NonNull KeyboardFold.Reserve foldReserve, float lineBelow) {
            this(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density, barAtBottom,
                fullWidth, fullHeight, foldReserve, lineBelow, 0f, 0f);
        }

        private Room(@NonNull KeyboardFold.Mode keyboardMode, float viewWidth, float viewportWidth, float viewportHeight,
                     float visibleBottom, float gap, float density, boolean barAtBottom, float fullWidth,
                     float fullHeight, @NonNull KeyboardFold.Reserve foldReserve, float lineBelow, float sideLeft,
                     float sideRight) {
            this.sideLeft = sideLeft;
            this.sideRight = sideRight;
            this.foldReserve = foldReserve;
            this.lineBelow = lineBelow;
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

        /** This room, a pane over all of it going on {@code left} and {@code right} px past its sides. */
        @NonNull
        public Room withSides(float left, float right) {
            return new Room(keyboardMode, viewWidth, viewportWidth, viewportHeight, visibleBottom, gap, density,
                barAtBottom, fullWidth, fullHeight, foldReserve, lineBelow, left, right);
        }

        /**
         * How far a bare pane folded reaches down under the capsules, px: their
         * row's room, where its lines pass under them while the transcript is scrolled back. None
         * with the title bar at the bottom, which stands there.
         */
        public float bareBelow() {
            return barAtBottom ? 0f : foldReserve.bottom;
        }

        /** The room {@code metrics} describe with the keyboard down. */
        @NonNull
        public static Room down(@NonNull Windows.Metrics metrics) {
            return new Room(KeyboardFold.Mode.SHORTEN, metrics.width, metrics.width, metrics.height, metrics.height,
                metrics.gap, metrics.density, false, metrics.width, metrics.height)
                .withSides(metrics.sideLeft, metrics.sideRight);
        }
    }

    /** A page's panes as shown. */
    public static final class Shown {
        /** The row as laid out, or the full-screen pane alone. */
        @NonNull public final ScrollingLayoutPolicy.Layout row;
        /** {@link #row} with the maximised pane over the room; {@link #row} itself when none is. */
        @NonNull public final ScrollingLayoutPolicy.Layout maxed;
        /** The keyboard's fold or shortening; null with the keyboard down or full screen. */
        @Nullable public final KeyboardFold.Arranged covered;
        /** What the page places. */
        @NonNull public final ScrollingLayoutPolicy.Layout layout;
        /** How far a bare pane reaches under the capsules folded ({@link Room#bareBelow}); 0 unfolded. */
        public final float bareBelow;

        Shown(@NonNull ScrollingLayoutPolicy.Layout row, @NonNull ScrollingLayoutPolicy.Layout maxed,
              @Nullable KeyboardFold.Arranged covered, float bareBelow) {
            this.row = row;
            this.maxed = maxed;
            this.covered = covered;
            this.layout = covered != null ? covered.layout : maxed;
            this.bareBelow = covered != null && covered.folded() ? Math.max(0f, bareBelow) : 0f;
        }

        /**
         * {@link #layout} as the page stands it when some windows are bare ({@code bare}, by window
         * index): folded, every pane that keeps no frame stands edge to edge, reaching down under the
         * capsules ({@link #bareBelow}); over the keyboard a shortened bare window keeps its reach
         * under the top row, and a lone pane lifted clear of the keyboard has it already: both reach
         * their title line on the Dock ({@link KeyboardFold.Arranged#bareBelow}). Not a maximised one,
         * which wears its frame. The page and the landing frame's plan both read it.
         */
        @NonNull
        public ScrollingLayoutPolicy.Layout overBare(@NonNull boolean[] bare,
                                                     @NonNull Windows.Metrics metrics) {
            if (covered == null) return layout;
            if (covered.folded()) return Windows.bareOverFold(layout, metrics, bareBelow);
            boolean anyBare = false;
            for (boolean b : bare) anyBare |= b;
            if (!anyBare) return layout;
            if (!covered.shortened() || maxed != row) return layout;
            return covered.scaleY < 1f
                ? Windows.bareOverShorten(layout, bare, metrics, covered.scaleY, covered.bareBelow)
                : Windows.bareOverLift(layout, bare, metrics, covered.bareBelow);
        }

        /**
         * The panes that stand bare: no rim, no corners. Each alone in its window ({@code bare}, by
         * window index), and folded each whatever its window holds. Maximised over the room a pane
         * is framed.
         */
        @NonNull
        public Set<Long> bareIds(@NonNull boolean[] bare, @NonNull Windows.Metrics metrics) {
            Set<Long> out = new HashSet<>();
            if (maxed != row) return out;
            boolean folded = covered != null && covered.folded();
            for (ScrollingLayoutPolicy.Placement p : layout.placements) {
                if (p.column < 0) continue;
                if (folded ? metrics.baresAlone(p.paneId) : p.column < bare.length && bare[p.column]) out.add(p.paneId);
            }
            return out;
        }

        /** Whether pane {@code id} is placed and not folded away under the keyboard. */
        public boolean shows(long id) {
            KeyboardRoom.Shown cover = covered == null ? null : covered.covers.get(id);
            if (cover != null && (cover.clipRight <= cover.clipLeft || cover.clipBottom <= cover.clipTop)) return false;
            for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == id) return true;
            return false;
        }
    }

    /**
     * The page of a Workspace whose windows are {@code arranged}, its strip shown from {@code scroll},
     * pane {@code focused} in focus, {@code front} in front where the panes fold
     * ({@link Windows.State#front}: a Float in focus does not unfold them), {@code maximised}
     * maximised and {@code fullScreen} full screen (each {@link TilingStack#NO_PANE} for none), in
     * {@code room}.
     */
    @NonNull
    public static Shown of(@NonNull Windows.Arranged arranged, float scroll, long focused, long front,
                           long maximised, long fullScreen, @NonNull Room room) {
        boolean full = fullScreen != TilingStack.NO_PANE;
        ScrollingLayoutPolicy.Layout row = full
            ? ScrollingLayoutPolicy.single(fullScreen, room.fullWidth, room.fullHeight, room.sideLeft, room.sideRight)
            : arranged.layout();
        long max = full ? TilingStack.NO_PANE : maximised;
        ScrollingLayoutPolicy.Layout maxed = max == TilingStack.NO_PANE ? row
            : MaximisedLayout.over(row, max, scroll, room.viewportWidth, room.viewportHeight,
                room.sideLeft, room.sideRight);
        boolean folds = room.keyboardMode == KeyboardFold.Mode.FOLD && maxed.placements.size() > 1;
        KeyboardFold.Arranged covered = full ? null
            : KeyboardFold.arrange(room.keyboardMode, maxed, folds ? front : focused, scroll, room.viewWidth,
                room.viewportHeight, room.visibleBottom, room.gap, room.density, room.barAtBottom,
                room.foldReserve);
        // Not at a side the capsules stand on.
        if (covered != null) covered = covered.reaching(room.lineBelow).withSides(
            room.foldReserve.left > 0f ? 0f : room.sideLeft, room.foldReserve.right > 0f ? 0f : room.sideRight);
        return new Shown(row, maxed, covered, room.bareBelow());
    }

    /**
     * {@code workspace}'s focused pane when it is maximised (#425): it alone fills the room; the
     * Display place's one pane always does (ADR 0055). {@link TilingStack#NO_PANE} otherwise;
     * a maximised pane not in focus stands in its tile.
     */
    public static long maximisedOf(@NonNull TilingWorkspace workspace) {
        TilingPane focused = workspace.focusedPane();
        if (workspace.isDisplayPlace()) return focused == null ? TilingStack.NO_PANE : focused.id();
        return focused != null && focused.isMaximised() && !focused.isMinimised() && !focused.isFloat()
            ? focused.id() : TilingStack.NO_PANE;
    }
}
