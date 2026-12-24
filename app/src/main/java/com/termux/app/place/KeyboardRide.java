package com.termux.app.place;

/**
 * How the docked keyboard crosses the seam between two pages: one that both ends have up stays
 * where it is, and one that a single end has up rides sideways with that end's page, at its rest
 * height. Pure in the crossing's progress.
 */
public final class KeyboardRide {

    private KeyboardRide() {}

    /** The leaving page slides out to the left, to the right, or no crossing says. */
    public static final int LEAVES_LEFT = -1;
    public static final int LEAVES_RIGHT = 1;
    public static final int LEAVES_UNKNOWN = 0;

    /** Which way the leaving page slides out while the wall moves toward {@code towardSide}. */
    public static int leavesDirectionOf(int towardSide) {
        return towardSide > 0 ? LEAVES_LEFT : towardSide < 0 ? LEAVES_RIGHT : LEAVES_UNKNOWN;
    }

    /** Whether the keyboard rides with a page: exactly one end has it up. */
    public static boolean rides(boolean fromUp, boolean toUp) {
        return fromUp != toUp;
    }

    /**
     * Which way the leaving page slides out: the wall's own direction where it says one, else Home
     * to the left of every page that is not Home; {@link #LEAVES_UNKNOWN} between two of one side.
     */
    public static int leavesDirection(int wallDirection, boolean fromHome, boolean toHome) {
        if (wallDirection != LEAVES_UNKNOWN) return Integer.signum(wallDirection);
        if (fromHome == toHome) return LEAVES_UNKNOWN;
        return fromHome ? LEAVES_LEFT : LEAVES_RIGHT;
    }

    /**
     * How far across the keyboard is drawn at progress {@code p} on a wall {@code widthPx} wide: out
     * with the leaving page that has it up, or in with the arriving one from the other side.
     */
    public static float txPx(boolean fromUp, boolean toUp, int direction, float p, int widthPx) {
        if (!rides(fromUp, toUp) || direction == LEAVES_UNKNOWN) return 0f;
        float q = p < 0f ? 0f : p > 1f ? 1f : p;
        float walls = fromUp ? q : -(1f - q);
        return Integer.signum(direction) * walls * Math.max(0, widthPx);
    }
}
