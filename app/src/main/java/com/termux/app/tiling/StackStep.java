package com.termux.app.tiling;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The step between Home's row and a Workspace: which Workspace it leads to, and on which side of the screen that one
 * stands. From Home it is Workspace 1, where {@link StackAxis} puts it. The Assistant stands left of every Workspace, so
 * from there a step leads sideways to the one it stands beside, and up or down to that one's neighbours.
 *
 * <p>On a step of the Assistant's the stack's position is a share of the way, 0 the Assistant and 1 the Workspace, and
 * nothing else shows; on Home's own it is a level, as everywhere else in the stack. Pure.
 */
public final class StackStep {

    /** Where the Workspace stands, seen from Home's row. */
    public enum Side { BELOW, ABOVE, RIGHT }

    private static final StackStep HOME_BELOW = new StackStep(Side.BELOW, 1);
    private static final StackStep HOME_BESIDE = new StackStep(Side.RIGHT, 1);

    @NonNull public final Side side;
    /** The Workspace the step leads to. */
    public final int level;

    public StackStep(@NonNull Side side, int level) {
        this.side = side;
        this.level = level;
    }

    /** Home's own step: to Workspace 1, where {@code axis} puts it. */
    @NonNull
    public static StackStep ofHome(@NonNull StackAxis axis) {
        return axis.sideways() ? HOME_BESIDE : HOME_BELOW;
    }

    /** Whether this is Home's own step on {@code axis}: positions are levels. */
    public boolean isHomes(@NonNull StackAxis axis) {
        return equals(ofHome(axis));
    }

    /** Whether the screen goes sideways on it. */
    public boolean sideways() {
        return side == Side.RIGHT;
    }

    /** Where {@code level} stands on this step as a position of the stack. */
    public float positionOf(int level, @NonNull StackAxis axis) {
        return isHomes(axis) || level == 0 ? level : 1f;
    }

    /** The level the stack is nearest to at {@code position}. */
    public int levelAt(float position, @NonNull StackAxis axis) {
        int nearest = Math.round(position);
        return isHomes(axis) || nearest <= 0 ? nearest : level;
    }

    /** Whether any of the place at {@code level} shows at {@code position}. */
    public boolean shows(int level, float position, @NonNull StackAxis axis) {
        if (isHomes(axis)) return TilingLivePolicy.onScreen(level, position);
        return level == 0 ? position < 1f : level == this.level && position > 0f;
    }

    /** Where the place at {@code level} stands along x at {@code position}, px. */
    public float offsetXPx(int level, float position, int widthPx, @NonNull StackAxis axis) {
        if (isHomes(axis)) return axis.offsetXPx(level, position, widthPx);
        return sideways() ? along(level, position) * widthPx : 0f;
    }

    /** Where the place at {@code level} stands along y at {@code position}, px. */
    public float offsetYPx(int level, float position, float heightPx, @NonNull StackAxis axis) {
        if (isHomes(axis)) return axis.offsetYPx(level, position, heightPx);
        if (sideways()) return 0f;
        return (side == Side.ABOVE ? -1f : 1f) * along(level, position) * heightPx;
    }

    private static float along(int level, float position) {
        return (level == 0 ? 0f : 1f) - position;
    }

    /** The shift of Home's row at {@code travel} (0 at rest, 1 wholly away) along x, px. */
    public float homeShiftXPx(float travel, int widthPx) {
        return sideways() ? -travel * widthPx : 0f;
    }

    /** The shift of Home's row at {@code travel} along y, px. */
    public float homeShiftYPx(float travel, int heightPx) {
        return sideways() ? 0f : (side == Side.ABOVE ? travel : -travel) * heightPx;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof StackStep && ((StackStep) other).side == side && ((StackStep) other).level == level;
    }

    @Override
    public int hashCode() {
        return side.hashCode() * 31 + level;
    }

    @NonNull
    @Override
    public String toString() {
        return side + " " + level;
    }
}
