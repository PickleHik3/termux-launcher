package com.termux.app.wall;

import androidx.annotation.NonNull;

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
 * <p>A step moves the picture by a set share of the screen. Past the picture's own edge its last part stays.
 * Pure; read on every frame of a slide, so nothing here allocates.
 */
public final class WallMap {

    /** How far one column moves the picture, in screens. */
    public static final float COLUMN_SCREENS = 1f / 8f;
    /** How far one row moves the picture, in screens. */
    public static final float ROW_SCREENS = 1f / 10f;

    /** The windows of the Workspaces. */
    public interface Windows {
        /** The window in front of the Workspace at {@code level}, from 0; between two while they slide. */
        float columnAt(int level);
    }

    private WallMap() {}

    /**
     * The column in front. {@code homeColumn} is Home's row where it stands now: a page from 0, -1 the
     * Assistant's, between two while they slide. {@code position} is the stack's ({@code 0} Home, {@code n}
     * Workspace n), between two while it moves.
     */
    public static float column(float homeColumn, int homePages, float position, boolean beside,
                               @NonNull Windows windows) {
        int level = (int) Math.floor(Math.max(0f, position));
        float on = Math.max(0f, position) - level;
        float at = columnOf(level, homeColumn, homePages, beside, windows);
        if (on == 0f) return at;
        return at + (columnOf(level + 1, homeColumn, homePages, beside, windows) - at) * on;
    }

    private static float columnOf(int level, float homeColumn, int homePages, boolean beside,
                                  @NonNull Windows windows) {
        if (level == 0) return homeColumn;
        return (beside ? homePages : 0) + windows.columnAt(level);
    }

    /** The row in front; {@code firstLevel} is the stack's top: 0 Home, or 1 where there is none. */
    public static float row(float position, int firstLevel, boolean beside) {
        return Math.max(0f, position - (beside ? 1 : firstLevel));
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
     * {@code leftPx} and {@code rightPx} past the screen.
     */
    public static float acrossPx(float column, int widthPx, int leftPx, int rightPx) {
        return held(column * COLUMN_SCREENS * widthPx, -Math.max(0, leftPx), Math.max(0, rightPx));
    }

    /** How far {@code row} stands below row 0, px, on a picture that goes on for {@code belowPx} below the screen. */
    public static float downPx(float row, int heightPx, int belowPx) {
        return held(row * ROW_SCREENS * heightPx, 0, Math.max(0, belowPx));
    }

    static float held(float px, int least, int most) {
        return Float.isNaN(px) ? 0f : Math.max(least, Math.min(most, px));
    }
}
