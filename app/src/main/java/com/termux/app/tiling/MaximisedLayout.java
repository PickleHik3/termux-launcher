package com.termux.app.tiling;

import androidx.annotation.NonNull;

import java.util.Collections;

/**
 * A maximised window laid out (#425): while it is its Workspace's focused window it alone fills
 * the Workspace's room, and the others are not shown. Pure; the layouts' own answers are kept and
 * only replaced here.
 */
public final class MaximisedLayout {

    private MaximisedLayout() {}

    /**
     * A Scrolling layout with window {@code windowId} filling the screen, which starts
     * {@code scroll} along the strip and is {@code width}×{@code height}; {@code layout} itself
     * when the window is not in it.
     */
    @NonNull
    public static ScrollingLayoutPolicy.Layout over(@NonNull ScrollingLayoutPolicy.Layout layout, long windowId,
                                                    float scroll, float width, float height) {
        ScrollingLayoutPolicy.Placement found = null;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.windowId == windowId) found = p;
        if (found == null) return layout;
        return new ScrollingLayoutPolicy.Layout(Collections.singletonList(new ScrollingLayoutPolicy.Placement(
            windowId, found.column, 0, scroll, 0f, scroll + width, height)), layout.stripWidth);
    }

    /** {@link #fills(ScrollingLayoutPolicy.Layout, long, float, float, float, float)} within half a pixel. */
    public static boolean fills(@NonNull ScrollingLayoutPolicy.Layout layout, long windowId,
                                float scroll, float width, float height) {
        return fills(layout, windowId, scroll, width, height, 0f);
    }

    /**
     * Whether window {@code windowId} already stands where {@link #over} would put it, so
     * maximising it would change nothing worth a button: each of its four edges lies within
     * {@code slack} px (at least half a pixel) of the Workspace's room as shown, which starts
     * {@code scroll} along the strip and is {@code width}×{@code height}. The header passes the
     * window gap, so a change no larger than the gaps does not count. False when it is not in
     * {@code layout}.
     */
    public static boolean fills(@NonNull ScrollingLayoutPolicy.Layout layout, long windowId,
                                float scroll, float width, float height, float slack) {
        float within = Math.max(0.5f, slack);
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.windowId != windowId) continue;
            return Math.abs(p.left - scroll) <= within && Math.abs(p.top) <= within
                && Math.abs(p.right - (scroll + width)) <= within && Math.abs(p.bottom - height) <= within;
        }
        return false;
    }
}
