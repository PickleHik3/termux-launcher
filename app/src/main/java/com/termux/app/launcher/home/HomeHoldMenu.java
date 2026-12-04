package com.termux.app.launcher.home;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The small menu a hold on empty Home opens under the Terl desktop (decided 2026-11-28: a hold no
 * longer opens edit mode directly). Pure: its rows, in order, and where the card stands for a
 * press.
 *
 * <p>The rows (one edit mode, 2026-12-04): Edit, Wallpaper | New terminal, Settings, in two
 * groups, what changes Home first and the rest after a divider. Edit pages stands among the first
 * until the pages view's pinch is wired; that view removes it.
 */
public final class HomeHoldMenu {

    private HomeHoldMenu() { }

    /** What a row does. */
    public enum Row {
        /** Opens edit mode with nothing selected: the bar names the page, every thing a tap away. */
        EDIT,
        /**
         * Opens today's page editor. Temporary: the pages view (a pinch in under edit mode) takes
         * its place, and this row goes when that view is wired.
         */
        EDIT_PAGES,
        /** Opens edit mode with the wallpaper selected and its card up. */
        WALLPAPER,
        /** Opens a new terminal, as the bar's + tool does. */
        NEW_TERMINAL,
        /** Opens Settings. */
        SETTINGS
    }

    private static final List<Row> ROWS = Collections.unmodifiableList(
        Arrays.asList(Row.EDIT, Row.EDIT_PAGES, Row.WALLPAPER, Row.NEW_TERMINAL, Row.SETTINGS));

    /** The rows, top to bottom. */
    @NonNull
    public static List<Row> rows() {
        return ROWS;
    }

    /** Whether a divider stands above {@code row}: it opens the second group, the non-Home rows. */
    public static boolean startsGroup(@NonNull Row row) {
        return row == Row.NEW_TERMINAL;
    }

    /**
     * Where a {@code widthPx} x {@code heightPx} card stands for a press at {@code pressX},
     * {@code pressY} in a room {@code roomWidthPx} x {@code roomHeightPx} (all in the room's
     * pixels): its top-left corner at the press, as a context menu opens under the finger; flipped
     * to the press's left or above it where it would run off that side, and kept {@code gapPx}
     * inside the room. Returns {left, top}.
     */
    @NonNull
    public static int[] place(float pressX, float pressY, int widthPx, int heightPx,
                              int roomWidthPx, int roomHeightPx, int gapPx) {
        int x = Math.round(pressX);
        int y = Math.round(pressY);
        int left = x + widthPx + gapPx <= roomWidthPx ? x : x - widthPx;
        int top = y + heightPx + gapPx <= roomHeightPx ? y : y - heightPx;
        left = clamp(left, gapPx, roomWidthPx - widthPx - gapPx);
        top = clamp(top, gapPx, roomHeightPx - heightPx - gapPx);
        return new int[] {left, top};
    }

    private static int clamp(int value, int min, int max) {
        if (max < min) return Math.max(0, min);
        return Math.max(min, Math.min(max, value));
    }
}
