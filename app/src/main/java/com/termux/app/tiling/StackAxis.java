package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Where Trmx's Workspaces stand against Home, the one owner of the axis the stack moves along.
 * One rule either way (the developer, 2026-12-12, spec panes-and-workspaces; {@link PlaceMap}):
 * a Workspace's panes go across and Workspaces go down, one under another. {@link #BELOW} (the
 * default) puts Workspace 1 under Home, so the whole stack moves up and down. {@link #BESIDE} puts
 * Workspace 1 at the end of Home's line, right of its last page: the one step between Home and
 * Workspace 1 runs sideways, and every step between Workspaces runs down as Below.
 *
 * <p>Everything that depends on the axis asks here: where a place stands ({@link #offsetXPx},
 * {@link #offsetYPx}), how a throw moves the stack ({@link #placeVelocity}), what a focus direction does at a Workspace's edge ({@link #stepOf}, read by
 * {@link Windows#neighbour}), where Home goes as the stack leaves it, and whether the wallpaper
 * drifts down ({@link #wallpaperDriftsDown}). Pure: no Android views.
 */
public enum StackAxis {
    BELOW,
    BESIDE;

    /** The axis a stored {@code workspaces.place} word names; anything else is {@link #BELOW}. */
    @NonNull
    public static StackAxis read(@Nullable String stored) {
        return TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE.equals(stored) ? BESIDE : BELOW;
    }

    /** Whether the stack moves sideways. */
    public boolean sideways() {
        return this == BESIDE;
    }

    /** The stored word for this axis. */
    @NonNull
    public String word() {
        return sideways() ? TERMUX_APP.TRMX_WORKSPACES_PLACE_BESIDE : TERMUX_APP.TRMX_WORKSPACES_PLACE_BELOW;
    }

    /** How near a whole level the stack counts as resting on it. */
    private static final float REST = 0.001f;

    /**
     * Whether the stack at {@code position} stands on Home's line, between Home and Workspace 1:
     * Beside only, where that one step runs sideways.
     */
    public boolean onHomesLine(float position) {
        return sideways() && position < 1f - REST;
    }

    /** Whether travel between {@code from} and {@code to} runs sideways: Beside, between Home and Workspace 1. */
    public boolean sidewaysBetween(float from, float to) {
        return sideways() && Math.max(from, to) <= 1f + REST;
    }

    /** Where the place at {@code level} stands along x, in px, at {@code position}; 0 when the stack is vertical. */
    public float offsetXPx(int level, float position, int widthPx) {
        if (!sideways()) return 0f;
        // Home is column 0, every Workspace column 1: they hang below Workspace 1.
        return (Math.min(level, 1) - Math.min(position, 1f)) * widthPx;
    }

    /**
     * Where the place at {@code level} stands along y, in px, at {@code position}. Between
     * Workspaces it is a whole pixel, and the next one starts where it ends: a row each of them
     * half covers would show the wallpaper through as a line.
     */
    public float offsetYPx(int level, float position, float heightPx) {
        // Rows below Workspace 1's. Beside, Home and Workspace 1 share row 0.
        int row = sideways() ? Math.max(level - 1, 0) : level - 1;
        if (position >= 1f) return Math.round(row * heightPx) - Math.round((position - 1f) * heightPx);
        return sideways() ? row * heightPx : TilingLivePolicy.offsetPx(level, position, heightPx);
    }

    /** How far one place is from the next between {@code from} and {@code to}, in px: the screen's width or height. */
    public int extentPx(float from, float to, int widthPx, int heightPx) {
        return sidewaysBetween(from, to) ? widthPx : heightPx;
    }

    /**
     * The speed a throw of ({@code vx}, {@code vy}) px/s moves the stack at from {@code position},
     * in places per second: the stack follows the finger, so it is the speed's opposite over one
     * place, along Home's line sideways and down the Workspaces.
     */
    public float placeVelocity(float vx, float vy, float position, int widthPx, float heightPx) {
        if (onHomesLine(position)) return widthPx > 0 ? -vx / widthPx : 0f;
        return heightPx > 0 ? -vy / heightPx : 0f;
    }

    /**
     * The step through the stack (-1 previous, 1 next, 0 none) a focus {@code direction}
     * ({@link Windows#LEFT} to {@link Windows#DOWN}) takes past the edge of the place at {@code level}:
     * up and down between Workspaces (and Below, Home); Beside, left from Workspace 1 to Home and
     * right from Home to Workspace 1.
     */
    public int stepOf(int direction, int level) {
        if (sideways() && level <= 0) return direction == Windows.RIGHT ? 1 : 0;
        if (sideways() && level == 1) return direction == Windows.LEFT ? -1 : direction == Windows.DOWN ? 1 : 0;
        return direction == Windows.UP ? -1 : direction == Windows.DOWN ? 1 : 0;
    }

    /**
     * What a strip scroll leaves of {@code delta} px of drag when it can only scroll between 0 and
     * {@code max}, from {@code scroll}: the share that runs on into the next or previous place
     * (positive toward the later one), 0 while the strip takes it all. Used where the stack and a
     * Workspace's strip share the sideways axis ({@link #BESIDE}).
     */
    public static float overflowPx(float scroll, float max, float delta) {
        float target = scroll + delta;
        if (target < 0f) return target;
        if (target > max) return target - max;
        return 0f;
    }

    /** The stack's x shift of Home's column at {@code travel} (0 at rest, 1 wholly away), px. */
    public float homeShiftXPx(float travel, int widthPx) {
        return sideways() ? -travel * widthPx : 0f;
    }

    /** The stack's y shift of Home's column at {@code travel} (0 at rest, 1 wholly away), px. */
    public float homeShiftYPx(float travel, int heightPx) {
        return sideways() ? 0f : -travel * heightPx;
    }

    /**
     * Whether the wallpaper drifts down as the stack moves, and keeps its reach below the home
     * view: only under {@link #BELOW}. Beside, the stack pans the picture sideways along Home's
     * line by the reach to the right Home's pages share ({@code WallCanvas#besidePanPx}), and it
     * holds still down the Workspaces.
     */
    public boolean wallpaperDriftsDown() {
        return !sideways();
    }

    /**
     * The release velocity across the strip, which a settle must not see: on Home's line Beside
     * the drag ignores vertical movement, so a vertical flick is no throw. Elsewhere it keeps both.
     */
    public float settleCrossVelocity(float vy, float position) {
        return onHomesLine(position) ? 0f : vy;
    }
}
