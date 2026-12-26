package com.termux.app.launcher.home;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The small menu a hold on empty Home opens under the Trmx desktop (decided 2026-11-28: a hold no
 * longer opens edit mode directly). Pure: its rows, in order, and where the card stands for a
 * press.
 *
 * <p>The rows (2026-12-11): Edit, Widgets, Wallpaper | Float terminal, Settings, in two
 * groups, what changes Home first and the rest after a divider. Widgets opens the widget
 * picker straight over Home, without edit mode's Add sheet; Float terminal opens a terminal as a
 * Float on the Home page in view, its glass over the widgets beneath.
 *
 * <p>While Home's layout is locked ({@link HomeLayoutLock}) Unlock Home stands in Widgets' place:
 * a widget could not land, and the lock's notice sends the person here to unlock.
 */
public final class HomeHoldMenu {

    private HomeHoldMenu() { }

    /** What a row does. */
    public enum Row {
        /** Opens edit mode with nothing selected: the bar names the page, every thing a tap away. */
        EDIT,
        /** Opens the widget picker over the Home page in view; a picked widget lands on it. */
        ADD_WIDGET,
        /** Unlocks Home's layout; only while it is locked. */
        UNLOCK_LAYOUT,
        /** Opens edit mode with the wallpaper selected and its card up. */
        WALLPAPER,
        /** Opens a terminal as a Float on the Home page in view, focused. */
        FLOAT_TERMINAL,
        /** Opens Settings. */
        SETTINGS
    }

    /** What the rows run; the activity answers. */
    public interface Actions {
        void edit();
        void addWidget();
        void unlockLayout();
        void wallpaper();
        void floatTerminal();
        void settings();
    }

    private static final List<Row> ROWS = Collections.unmodifiableList(
        Arrays.asList(Row.EDIT, Row.ADD_WIDGET, Row.WALLPAPER, Row.FLOAT_TERMINAL, Row.SETTINGS));

    private static final List<Row> LOCKED_ROWS = Collections.unmodifiableList(
        Arrays.asList(Row.EDIT, Row.UNLOCK_LAYOUT, Row.WALLPAPER, Row.FLOAT_TERMINAL, Row.SETTINGS));

    /** The rows, top to bottom, while Home's layout is {@code locked} or not. */
    @NonNull
    public static List<Row> rows(boolean locked) {
        return locked ? LOCKED_ROWS : ROWS;
    }

    /** Whether a divider stands above {@code row}: it opens the second group, the non-Home rows. */
    public static boolean startsGroup(@NonNull Row row) {
        return row == Row.FLOAT_TERMINAL;
    }

    /** Runs what {@code row} does through {@code actions}. */
    public static void run(@NonNull Row row, @NonNull Actions actions) {
        switch (row) {
            case EDIT: actions.edit(); break;
            case ADD_WIDGET: actions.addWidget(); break;
            case UNLOCK_LAYOUT: actions.unlockLayout(); break;
            case WALLPAPER: actions.wallpaper(); break;
            case FLOAT_TERMINAL: actions.floatTerminal(); break;
            case SETTINGS:
            default: actions.settings(); break;
        }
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
