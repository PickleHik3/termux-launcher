package com.termux.app.tiling;

/**
 * Where a pane nobody placed by hand goes in a Workspace's row of windows (ADR 0050, amending
 * ADR 0048 §2), pure: Hyprland's dwindle inside a window, then a new window to the right.
 *
 * <p>With Auto tile on, the focused pane splits along its longer side (side by side when it is
 * wider than tall, else one over the other) and the new window takes the second half. A window holds
 * {@link #PORTRAIT_CAP} panes when it is taller than wide and {@link #LANDSCAPE_CAP} when wider;
 * once the focused window holds that many, or a half would fall under the least pane, the new window
 * opens a full-screen window right of it. With Auto tile off every new window is a new window to the
 * right. Splits and drops by hand are not this policy's: they keep ADR 0048 §3.
 *
 * <p>{@link Windows#sync} asks this for every tile it has not placed yet; the tests hold the two
 * to the same answer.
 */
public final class WindowPlacement {

    /** How many panes new windows fill a window taller than wide with. */
    public static final int PORTRAIT_CAP = 3;
    /** How many panes new windows fill a window wider than tall with. */
    public static final int LANDSCAPE_CAP = 4;

    /** Where the new window goes. */
    public enum Kind {
        /** The focused pane splits side by side, the new window on the right. */
        SPLIT_BESIDE,
        /** The focused pane splits one over the other, the new window below. */
        SPLIT_BELOW,
        /** A new full-screen window right of the focused one. */
        NEW_WINDOW
    }

    private WindowPlacement() {}

    /** The panes a window holds before new windows open the next one: {@code wide} when the window is wider than tall. */
    public static int cap(boolean wide) {
        return wide ? LANDSCAPE_CAP : PORTRAIT_CAP;
    }

    /**
     * Where a new window goes. {@code autoTile} is the Workspace's switch; {@code windowSize} how many
     * panes the focused window holds (0 for no window); {@code wide} whether windows are wider than tall;
     * {@code width} and {@code height} the focused pane's size at home, {@code gap} the gap
     * between windows, and {@code minWidth}, {@code minHeight} the least pane (0 for none), all px.
     */
    public static Kind place(boolean autoTile, int windowSize, boolean wide, float width, float height, float gap,
                             float minWidth, float minHeight) {
        if (!autoTile || windowSize <= 0 || windowSize >= cap(wide)) return Kind.NEW_WINDOW;
        // Not measured yet (a restore before the first layout): the cap still rules and windows split
        // along their own orientation, so the panes do not each become a window that never re-tiles.
        if (width <= 0f || height <= 0f) return wide ? Kind.SPLIT_BESIDE : Kind.SPLIT_BELOW;
        boolean beside = width > height;
        if (!fitsHalf(beside ? width : height, gap, beside ? minWidth : minHeight)) return Kind.NEW_WINDOW;
        return beside ? Kind.SPLIT_BESIDE : Kind.SPLIT_BELOW;
    }

    /** Slack in px for a half that lands a fraction of a pixel under the least pane. */
    private static final float EPS = 0.5f;

    /**
     * Whether a pane {@code extent} px long along the split's axis can split into two halves of
     * at least {@code min}: the one test {@link #place} and {@link Windows#split} share.
     */
    public static boolean fitsHalf(float extent, float gap, float min) {
        float half = (extent - gap) / 2f;
        return half > 0f && half >= min - EPS;
    }
}
