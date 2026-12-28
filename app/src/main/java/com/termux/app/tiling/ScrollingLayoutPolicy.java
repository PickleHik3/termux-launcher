package com.termux.app.tiling;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The value types a Workspace's layout is told in: the room it stands in ({@link Viewport}), each
 * pane's rectangle ({@link Placement}) and the whole strip ({@link Layout}). The windows
 * ({@link Windows}) work out where panes stand; these carry the answer to the views, to maximise
 * ({@link MaximisedLayout}), to the keyboard's cover ({@link KeyboardRoom}) and to the tab strips.
 *
 * <p>Coordinates are strip coordinates: x grows along the row of windows from the first one's left
 * edge, y from the top of the viewport. A placement's on-screen x is {@code left - scroll}.
 */
public final class ScrollingLayoutPolicy {

    private ScrollingLayoutPolicy() {}

    /** The room the panes stand in: its size, the gap between panes, and the screen's orientation. */
    public static final class Viewport {
        public final float width;
        public final float height;
        public final float gap;
        public final boolean landscape;

        public Viewport(float width, float height, float gap, boolean landscape) {
            this.width = width;
            this.height = height;
            this.gap = gap;
            this.landscape = landscape;
        }
    }

    /** A pane's rectangle in strip coordinates, with its window ({@code column}) and its place in it ({@code row}). */
    public static final class Placement {
        public final long paneId;
        public final int column;
        public final int row;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        /**
         * How far the pane's frame goes on past its place at that side, under a camera at the screen's
         * side, px; what the frame holds stays in the place. 0 for none.
         */
        public final float reachLeft;
        public final float reachRight;

        Placement(long paneId, int column, int row, float left, float top, float right, float bottom) {
            this(paneId, column, row, left, top, right, bottom, 0f, 0f);
        }

        Placement(long paneId, int column, int row, float left, float top, float right, float bottom,
                  float reachLeft, float reachRight) {
            this.paneId = paneId;
            this.column = column;
            this.row = row;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
            this.reachLeft = reachLeft;
            this.reachRight = reachRight;
        }

        /** This pane in another place, its frame reaching as far past it. */
        Placement at(float left, float top, float right, float bottom) {
            return new Placement(paneId, column, row, left, top, right, bottom, reachLeft, reachRight);
        }

        /** This place, its frame reaching {@code left} and {@code right} px past it. */
        Placement reaching(float left, float right) {
            return left == reachLeft && right == reachRight ? this
                : new Placement(paneId, column, row, this.left, top, this.right, bottom, left, right);
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }
    }

    /** Every pane's placement, and the strip's whole width. */
    public static final class Layout {
        public final List<Placement> placements;
        public final float stripWidth;

        Layout(List<Placement> placements, float stripWidth) {
            this.placements = Collections.unmodifiableList(placements);
            this.stripWidth = stripWidth;
        }

        /**
         * Every pane's frame rather than its place: {@code left} and {@code right} are where the frame
         * ends, and {@code reachLeft} and {@code reachRight} how far in from there what it holds
         * stands. What the views lay out; the policies keep to the places.
         */
        public Layout frames() {
            boolean reaches = false;
            for (Placement p : placements) reaches |= p.reachLeft > 0f || p.reachRight > 0f;
            if (!reaches) return this;
            List<Placement> all = new ArrayList<>(placements.size());
            for (Placement p : placements) all.add(p.at(p.left - p.reachLeft, p.top, p.right + p.reachRight, p.bottom));
            return new Layout(all, stripWidth);
        }

        /** This one and pane {@code paneId} at a place of its own, in no window of the row. */
        public Layout with(long paneId, float left, float top, float right, float bottom) {
            List<Placement> all = new ArrayList<>(placements);
            all.add(new Placement(paneId, -1, 0, left, top, right, bottom));
            return new Layout(all, stripWidth);
        }

        /**
         * The scroll one window on from {@code scroll}, in a room {@code room} wide, kept inside the
         * strip: toward the later windows when {@code forward}, its next window's left edge; backward,
         * the start of the window at the viewport's left edge when it is scrolled into, else the
         * window before. Whatever the windows' widths. The scroll as given when there is no such window.
         */
        public float adjacentWindowScroll(float scroll, boolean forward, float room) {
            float eps = 1f;
            float most = Math.max(0f, stripWidth - room);
            // The leftmost window with any of itself right of the viewport's left edge.
            int current = Integer.MAX_VALUE;
            for (Placement p : placements) if (p.right > scroll + eps && p.column < current) current = p.column;
            if (current == Integer.MAX_VALUE) return scroll;
            float own = windowLeft(current);
            if (!forward && own < scroll - eps) return Math.max(0f, Math.min(most, own));
            float left = windowLeft(forward ? current + 1 : current - 1);
            return left == Float.MAX_VALUE ? scroll : Math.max(0f, Math.min(most, left));
        }

        private float windowLeft(int column) {
            float left = Float.MAX_VALUE;
            for (Placement p : placements) if (p.column == column && p.left < left) left = p.left;
            return left;
        }
    }

    /** One pane filling {@code width} by {@code height} (full screen, #426). */
    public static Layout single(long paneId, float width, float height) {
        return single(paneId, width, height, 0f, 0f);
    }

    /** {@link #single(long, float, float)}, its frame reaching {@code reachLeft} and {@code reachRight} px past the sides. */
    static Layout single(long paneId, float width, float height, float reachLeft, float reachRight) {
        List<Placement> out = new ArrayList<>();
        out.add(new Placement(paneId, 0, 0, 0f, 0f, width, height, reachLeft, reachRight));
        return new Layout(out, width);
    }
}
