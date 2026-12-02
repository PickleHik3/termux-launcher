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
public final class BayPlacement {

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
        NEW_BAY
    }

    private BayPlacement() {}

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
    public static Kind place(boolean autoTile, int baySize, boolean wide, float width, float height, float gap,
                             float minWidth, float minHeight) {
        if (!autoTile || baySize <= 0 || baySize >= cap(wide) || width <= 0f || height <= 0f) return Kind.NEW_BAY;
        boolean beside = width > height;
        float half = ((beside ? width : height) - gap) / 2f;
        if (half <= 0f || half < (beside ? minWidth : minHeight)) return Kind.NEW_BAY;
        return beside ? Kind.SPLIT_BESIDE : Kind.SPLIT_BELOW;
    }
}
