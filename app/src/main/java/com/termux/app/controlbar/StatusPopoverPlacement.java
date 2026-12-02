package com.termux.app.controlbar;

import androidx.annotation.NonNull;

/**
 * Where the status popover stands (#494), pure: from the status group's rect, the safe area, the
 * keyboard's top and the popover's size, the popover's rect and the way it opens. It opens away from
 * the bar: upward from a dock at the bottom, downward from a bar at the top, and the other way only
 * when that side has more room. It is clamped inside the safe area, right-aligned to the anchor where
 * it can be, and its bottom never passes the keyboard's top: where the room is short it is shortened,
 * never laid over the keyboard. All values are px in one coordinate space.
 */
public final class StatusPopoverPlacement {

    private StatusPopoverPlacement() {}

    /** The air between the popover and the bar, dp (the board's 8 dp above the dock). */
    public static final float GAP_DP = 8f;
    /** The least air between the popover and the safe area's sides, dp. */
    public static final float MARGIN_DP = 8f;
    /** How long the popover takes to open (decelerating) and to close (accelerating), ms (Motion board). */
    public static final long OPEN_MS = 180L;
    public static final long CLOSE_MS = 120L;
    /** The scale the popover grows from as it opens, and shrinks to as it closes. */
    public static final float START_SCALE = 0.94f;

    /** Which way the popover opens from its anchor. */
    public enum Direction { UP, DOWN }

    /** What {@link #place} answers when no keyboard stands. */
    public static final int NO_KEYBOARD = Integer.MAX_VALUE;

    /**
     * The anchor's top: for a dock along the bottom, the reading cell's or the dock's drawn top when
     * that stands higher; a rail keeps the cell's.
     */
    public static int anchorTop(int cellTop, int drawnTop, boolean rail) {
        return rail ? cellTop : Math.min(cellTop, drawnTop);
    }

    /** A rect, left/top inclusive, right/bottom exclusive. */
    public static final class Box {
        public final int left;
        public final int top;
        public final int right;
        public final int bottom;

        public Box(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        public int width() {
            return right - left;
        }

        public int height() {
            return bottom - top;
        }

        @NonNull
        @Override
        public String toString() {
            return "Box(" + left + ", " + top + ", " + right + ", " + bottom + ")";
        }
    }

    /** Where the popover stands and which way it opened. */
    public static final class Result {
        @NonNull public final Box box;
        @NonNull public final Direction direction;

        Result(@NonNull Box box, @NonNull Direction direction) {
            this.box = box;
            this.direction = direction;
        }
    }

    /**
     * @param anchor the status group's rect
     * @param safe the safe area (the window less the system bars and the cutout)
     * @param keyboardTop the keyboard's top edge, or {@link #NO_KEYBOARD}
     * @param width the popover's wanted width
     * @param height the popover's wanted height
     * @param barOnTop whether the bar stands at the top of the screen (the popover opens downward)
     * @param gap the air between the popover and the anchor
     * @param margin the least air between the popover and the safe area's sides
     */
    @NonNull
    public static Result place(@NonNull Box anchor, @NonNull Box safe, int keyboardTop, int width,
                               int height, boolean barOnTop, int gap, int margin) {
        int floor = Math.min(safe.bottom, keyboardTop);
        int ceiling = safe.top;
        int innerLeft = safe.left + margin;
        int innerRight = Math.max(innerLeft, safe.right - margin);
        int w = Math.max(0, Math.min(width, innerRight - innerLeft));
        int left = Math.max(innerLeft, Math.min(innerRight - w, anchor.right - w));

        int upBottom = Math.min(anchor.top - gap, floor);
        int roomAbove = Math.max(0, upBottom - ceiling);
        int downTop = Math.max(anchor.bottom + gap, ceiling);
        int roomBelow = Math.max(0, floor - downTop);
        boolean up = barOnTop
            ? !(roomBelow >= height || roomBelow >= roomAbove)
            : roomAbove >= height || roomAbove >= roomBelow;

        int h = Math.max(0, Math.min(height, up ? roomAbove : roomBelow));
        Box box = up
            ? new Box(left, upBottom - h, left + w, upBottom)
            : new Box(left, downTop, left + w, downTop + h);
        return new Result(box, up ? Direction.UP : Direction.DOWN);
    }
}
