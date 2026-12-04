package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP;

/**
 * Where Terl's Workspaces stand against Home, the one owner of the axis the stack moves along.
 * {@link #BELOW} (the default) stacks the Workspaces under Home, which sits on top with its pages
 * side by side: the stack moves up and down, and sideways moves among one Workspace's windows.
 * {@link #BESIDE} lays Home's pages and every Workspace's windows on one sideways strip: the stack
 * moves sideways, past a Workspace's last window on to the next Workspace, and up and down have
 * nothing to do on a Workspace.
 *
 * <p>Everything that depends on the axis asks here: where a place stands ({@link #offsetXPx},
 * {@link #offsetYPx}), how a pan or a throw moves the stack ({@link #stackPanPx}, {@link
 * #placeVelocity}), what a focus direction does at a Workspace's edge ({@link #stepOf}, read by
 * {@link Bays#neighbour}), where Home goes as the stack leaves it, and whether the wallpaper
 * drifts down ({@link #wallpaperDriftsDown}). Pure: no Android views.
 */
public enum StackAxis {
    BELOW,
    BESIDE;

    /** The axis a stored {@code workspaces.place} word names; anything else is {@link #BELOW}. */
    @NonNull
    public static StackAxis read(@Nullable String stored) {
        return TERMUX_APP.TERL_WORKSPACES_PLACE_BESIDE.equals(stored) ? BESIDE : BELOW;
    }

    /** Whether the stack moves sideways. */
    public boolean sideways() {
        return this == BESIDE;
    }

    /** The stored word for this axis. */
    @NonNull
    public String word() {
        return sideways() ? TERMUX_APP.TERL_WORKSPACES_PLACE_BESIDE : TERMUX_APP.TERL_WORKSPACES_PLACE_BELOW;
    }

    /** Where the place at {@code level} stands along x, in px, at {@code position}; 0 when the stack is vertical. */
    public float offsetXPx(int level, float position, int widthPx) {
        return sideways() ? TilingLivePolicy.offsetPx(level, position, widthPx) : 0f;
    }

    /** Where the place at {@code level} stands along y, in px, at {@code position}; 0 when the stack is sideways. */
    public float offsetYPx(int level, float position, int heightPx) {
        return sideways() ? 0f : TilingLivePolicy.offsetPx(level, position, heightPx);
    }

    /** How far one place is from the next, in px: the screen's width or height by the axis. */
    public int extentPx(int widthPx, int heightPx) {
        return sideways() ? widthPx : heightPx;
    }

    /**
     * A drag's {@code dx}, {@code dy} px as places through the stack (toward the later ones when
     * positive): the part along the axis over {@code extentPx}.
     */
    public float stackPanPx(float dx, float dy) {
        return sideways() ? dx : dy;
    }

    /**
     * The speed a throw of ({@code vx}, {@code vy}) px/s moves the stack at, in places per second:
     * the stack follows the finger, so it is the speed's opposite over {@code extentPx}.
     */
    public float placeVelocity(float vx, float vy, int extentPx) {
        return extentPx > 0 ? -stackPanPx(vx, vy) / extentPx : 0f;
    }

    /**
     * The step through the stack (-1 previous, 1 next, 0 none) a focus {@code direction}
     * ({@link Bays#LEFT} to {@link Bays#DOWN}) takes past a Workspace's edge: up and down under
     * {@link #BELOW}, left and right under {@link #BESIDE}. The other pair has nothing to do there.
     */
    public int stepOf(int direction) {
        if (sideways()) return direction == Bays.LEFT ? -1 : direction == Bays.RIGHT ? 1 : 0;
        return direction == Bays.UP ? -1 : direction == Bays.DOWN ? 1 : 0;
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
     * view: only under {@link #BELOW}. Beside, the stack pans the picture sideways by the reach to
     * the right that Home's own pages share ({@code WallCanvas#sidewaysStackPanPx}).
     */
    public boolean wallpaperDriftsDown() {
        return !sideways();
    }

    /**
     * Whether a dwell at the right edge of a row's end arms a new bay past it rather than moving
     * on. Below, the right edge has nothing else to lead to. Beside it leads on to the next
     * Workspace when there is one ({@code nextPlaceExists}), so a new bay is armed only on the last
     * Workspace.
     */
    public boolean rightDwellArmsNewBay(boolean atRowEnd, boolean nextPlaceExists) {
        return atRowEnd && !(sideways() && nextPlaceExists);
    }

    /**
     * The release velocity across the strip, which a settle must not see: Beside the drag ignores
     * vertical movement, so a vertical flick is no throw. Below keeps both axes.
     */
    public float settleCrossVelocity(float vy) {
        return sideways() ? 0f : vy;
    }
}
