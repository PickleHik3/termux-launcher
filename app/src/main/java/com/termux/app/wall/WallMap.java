package com.termux.app.wall;

import androidx.annotation.NonNull;

import com.termux.app.tiling.StackAxis;
import com.termux.app.tiling.StackStep;

/**
 * Which part of the wallpaper a place shows. Every place has a fixed spot, a column and a row, and the spot
 * alone decides: whatever else is open or closed, a place keeps its part of the picture, so the picture tells
 * where one is (the developer, 2026-12-31).
 *
 * <p>Home page 1 and the first window of every Workspace are column 0, Home page 2 and the second window
 * column 1, and so on; the Assistant's page is column -1. Home is row 0 and the Workspaces go down from it, one
 * a row. With the Workspaces beside Home, Workspace 1 goes on where Home's pages end, in their row, and the
 * others hang below it. {@link com.termux.app.tiling.PlaceMap} draws the same lines in Overview.
 *
 * <p>A step moves the picture by a set share of the screen, and by less where the picture has not that much left:
 * two steps to the right or down reach its edge at the soonest, one to the left. So a photo that Home shows whole
 * stands still, and the further it is zoomed in, the more places have a part of their own (the developer,
 * 2026-12-31). Past the picture's own edge its last part stays.
 * Pure; read on every frame of a slide, so nothing here allocates.
 */
public final class WallMap {

    /** How far one column moves the picture at most, in screens. */
    public static final float COLUMN_SCREENS = 1f / 8f;
    /** How far one row moves the picture at most, in screens. */
    public static final float ROW_SCREENS = 1f / 10f;
    /** How many columns to the right, and rows down, reach the picture's edge at the soonest. */
    public static final int STEPS_TO_EDGE = 2;

    /** The windows of the Workspaces. */
    public interface Windows {
        /** The window in front of the Workspace at {@code level}, from 0; between two while they slide. */
        float columnAt(int level);
    }

    private WallMap() {}

    /**
     * The column in front. {@code homeColumn} is Home's row where it stands now: a page from 0, -1 the
     * Assistant's, between two while they slide. {@code position} is the stack's on {@code step}, between two
     * places while it moves.
     */
    public static float column(float homeColumn, int homePages, float position, @NonNull StackStep step,
                               @NonNull StackAxis axis, @NonNull Windows windows) {
        int from = (int) Math.floor(Math.max(0f, position));
        float on = Math.max(0f, position) - from;
        float at = columnOf(step.levelAt(from, axis), homeColumn, homePages, axis.sideways(), windows);
        if (on == 0f) return at;
        return at + (columnOf(step.levelAt(from + 1, axis), homeColumn, homePages, axis.sideways(), windows) - at) * on;
    }

    /** The column of the place at {@code level} at rest: Home's page {@code column}, or a Workspace's window from 0. */
    public static float columnOf(int level, int column, int homePages, @NonNull StackAxis axis) {
        return column + (level > 0 && axis.sideways() ? homePages : 0);
    }

    /** The row of the place at {@code level} at rest; {@code firstLevel} as in {@link #row}. */
    public static float rowOf(int level, @NonNull StackAxis axis, int firstLevel) {
        return rowOf(level, 0f, axis.sideways() ? 1 : firstLevel);
    }

    private static float columnOf(int level, float homeColumn, int homePages, boolean beside,
                                  @NonNull Windows windows) {
        if (level == 0) return homeColumn;
        return (beside ? homePages : 0) + windows.columnAt(level);
    }

    /**
     * The row in front; {@code firstLevel} is the stack's top: 0 Home, or 1 where there is none. The Assistant has the
     * row of the Workspace it stands beside, {@code assistantBy} (0: Home's), and gives it up on the way to Home.
     */
    public static float row(float homeColumn, int assistantBy, float position, @NonNull StackStep step,
                            @NonNull StackAxis axis, int firstLevel) {
        int top = axis.sideways() ? 1 : firstLevel;
        float home = Math.max(0, assistantBy - top) * Math.max(0f, Math.min(1f, -homeColumn));
        int from = (int) Math.floor(Math.max(0f, position));
        float on = Math.max(0f, position) - from;
        float at = rowOf(step.levelAt(from, axis), home, top);
        return on == 0f ? at : at + (rowOf(step.levelAt(from + 1, axis), home, top) - at) * on;
    }

    private static float rowOf(int level, float home, int top) {
        return level == 0 ? home : Math.max(0, level - top);
    }

    /**
     * The window in front of a row that has scrolled {@code scroll} px, where window i rests at
     * {@code stops[i]}: a whole number at rest, between two while they slide.
     */
    public static float windowAt(float scroll, @NonNull float[] stops) {
        int last = stops.length - 1;
        if (last <= 0 || !(scroll > stops[0])) return 0f;
        for (int i = 0; i < last; i++) {
            if (scroll >= stops[i + 1]) continue;
            float gap = stops[i + 1] - stops[i];
            return gap <= 0f ? i : i + (scroll - stops[i]) / gap;
        }
        return last;
    }

    /**
     * How far {@code column} stands from column 0, px to the right: the pan of a picture that goes on for
     * {@code leftPx} and {@code rightPx} past the screen. A step is as long as that lets it be.
     */
    public static float acrossPx(float column, int widthPx, int leftPx, int rightPx) {
        float most = COLUMN_SCREENS * widthPx;
        int room = Math.max(0, column < 0 ? leftPx : rightPx);
        // The Assistant is the one column to the left.
        float step = Math.min(most, column < 0 ? room : (float) room / STEPS_TO_EDGE);
        return held(column * step, column < 0 ? -room : 0, column < 0 ? 0 : room);
    }

    /** How far {@code row} stands below row 0, px, on a picture that goes on for {@code belowPx} below the screen. */
    public static float downPx(float row, int heightPx, int belowPx) {
        int room = Math.max(0, belowPx);
        return held(row * Math.min(ROW_SCREENS * heightPx, (float) room / STEPS_TO_EDGE), 0, room);
    }

    static float held(float px, int least, int most) {
        return Float.isNaN(px) ? 0f : Math.max(least, Math.min(most, px));
    }
}
