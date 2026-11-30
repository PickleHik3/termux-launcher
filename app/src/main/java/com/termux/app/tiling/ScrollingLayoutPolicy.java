package com.termux.app.tiling;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The value types a Workspace's layout is told in: the room it stands in ({@link Viewport}), each
 * window's rectangle ({@link Placement}) and the whole strip ({@link Layout}). The bays
 * ({@link Bays}) work out where windows stand; these carry the answer to the views, to maximise
 * ({@link MaximisedLayout}), to the keyboard's cover ({@link KeyboardRoom}) and to the tab strips.
 *
 * <p>Coordinates are strip coordinates: x grows along the row of bays from the first one's left
 * edge, y from the top of the viewport. A placement's on-screen x is {@code left - scroll}.
 */
public final class ScrollingLayoutPolicy {

    /** The focused window of a Workspace with no windows. */
    public static final long NO_WINDOW = -1;

    private ScrollingLayoutPolicy() {}

    /** The room the windows stand in: its size, the gap between windows, and the screen's orientation. */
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

    /** A window's rectangle in strip coordinates, with its bay ({@code column}) and its place in it ({@code row}). */
    public static final class Placement {
        public final long windowId;
        public final int column;
        public final int row;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        Placement(long windowId, int column, int row, float left, float top, float right, float bottom) {
            this.windowId = windowId;
            this.column = column;
            this.row = row;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public float width() {
            return right - left;
        }

        public float height() {
            return bottom - top;
        }
    }

    /** Every window's placement, and the strip's whole width. */
    public static final class Layout {
        public final List<Placement> placements;
        public final float stripWidth;

        Layout(List<Placement> placements, float stripWidth) {
            this.placements = Collections.unmodifiableList(placements);
            this.stripWidth = stripWidth;
        }
    }

    /** One window filling {@code width} by {@code height} (full screen, #426). */
    public static Layout single(long windowId, float width, float height) {
        List<Placement> out = new ArrayList<>();
        out.add(new Placement(windowId, 0, 0, 0f, 0f, width, height));
        return new Layout(out, width);
    }
}
