package com.termux.app.tiling;

/**
 * Where a window nobody placed by hand goes in a Workspace's row of bays (ADR 0050, amending
 * ADR 0048 §2), pure: Hyprland's dwindle inside a bay, then a new bay to the right.
 *
 * <p>With Auto tile on, the focused window splits along its longer side (side by side when it is
 * wider than tall, else one over the other) and the new window takes the second half. A bay holds
 * {@link #PORTRAIT_CAP} windows when it is taller than wide and {@link #LANDSCAPE_CAP} when wider;
 * once the focused bay holds that many, or a half would fall under the least pane, the new window
 * opens a full-screen bay right of it. With Auto tile off every new window is a new bay to the
 * right. Splits and drops by hand are not this policy's: they keep ADR 0048 §3.
 *
 * <p>{@link Bays#sync} asks this for every tile it has not placed yet; the tests hold the two
 * to the same answer.
 */
public final class WindowPlacement {

    /** How many windows new windows fill a bay taller than wide with. */
    public static final int PORTRAIT_CAP = 3;
    /** How many windows new windows fill a bay wider than tall with. */
    public static final int LANDSCAPE_CAP = 4;

    /** Where the new window goes. */
    public enum Kind {
        /** The focused window splits side by side, the new window on the right. */
        SPLIT_BESIDE,
        /** The focused window splits one over the other, the new window below. */
        SPLIT_BELOW,
        /** A new full-screen bay right of the focused one. */
        NEW_WINDOW
    }

    private WindowPlacement() {}

    /** The windows a bay holds before new windows open the next one: {@code wide} when the bay is wider than tall. */
    public static int cap(boolean wide) {
        return wide ? LANDSCAPE_CAP : PORTRAIT_CAP;
    }

    /**
     * Where a new window goes. {@code autoTile} is the Workspace's switch; {@code baySize} how many
     * windows the focused bay holds (0 for no bay); {@code wide} whether bays are wider than tall;
     * {@code width} and {@code height} the focused window's size at home, {@code gap} the gap
     * between windows, and {@code minWidth}, {@code minHeight} the least pane (0 for none), all px.
     */
    public static Kind place(boolean autoTile, int windowSize, boolean wide, float width, float height, float gap,
                             float minWidth, float minHeight) {
        if (!autoTile || windowSize <= 0 || windowSize >= cap(wide)) return Kind.NEW_WINDOW;
        // Not measured yet (a restore before the first layout): the cap still rules and bays split
        // along their own orientation, so the windows do not each become a bay that never re-tiles.
        if (width <= 0f || height <= 0f) return wide ? Kind.SPLIT_BESIDE : Kind.SPLIT_BELOW;
        boolean beside = width > height;
        if (!fitsHalf(beside ? width : height, gap, beside ? minWidth : minHeight)) return Kind.NEW_WINDOW;
        return beside ? Kind.SPLIT_BESIDE : Kind.SPLIT_BELOW;
    }

    /** Slack in px for a half that lands a fraction of a pixel under the least pane. */
    private static final float EPS = 0.5f;

    /**
     * Whether a window {@code extent} px long along the split's axis can split into two halves of
     * at least {@code min}: the one test {@link #place} and {@link Bays#split} share.
     */
    public static boolean fitsHalf(float extent, float gap, float min) {
        float half = (extent - gap) / 2f;
        return half > 0f && half >= min - EPS;
    }
}
