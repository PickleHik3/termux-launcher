package com.termux.app.tiling;

import androidx.annotation.NonNull;

import java.util.Collections;

/**
 * A maximised pane laid out (#425): while it is its Workspace's focused pane it alone fills
 * the Workspace's room, and the others are not shown. Pure; the layouts' own answers are kept and
 * only replaced here.
 */
public final class MaximisedLayout {

    private MaximisedLayout() {}

    /**
     * A Scrolling layout with pane {@code paneId} filling the screen, which starts
     * {@code scroll} along the strip and is {@code width}×{@code height}; {@code layout} itself
     * when the pane is not in it.
     */
    @NonNull
    public static ScrollingLayoutPolicy.Layout over(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId,
                                                    float scroll, float width, float height) {
        return over(layout, paneId, scroll, width, height, 0f, 0f);
    }

    /** As above, its frame going on {@code sideLeft} and {@code sideRight} px past the room ({@link Windows.Metrics#withSides}). */
    @NonNull
    static ScrollingLayoutPolicy.Layout over(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId,
                                             float scroll, float width, float height, float sideLeft, float sideRight) {
        ScrollingLayoutPolicy.Placement found = null;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == paneId) found = p;
        if (found == null) return layout;
        return new ScrollingLayoutPolicy.Layout(Collections.singletonList(new ScrollingLayoutPolicy.Placement(
            paneId, found.column, 0, scroll, 0f, scroll + width, height, sideLeft, sideRight)), layout.stripWidth);
    }

    /** {@link #fills(ScrollingLayoutPolicy.Layout, long, float, float, float, float)} within half a pixel. */
    public static boolean fills(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId,
                                float scroll, float width, float height) {
        return fills(layout, paneId, scroll, width, height, 0f);
    }

    /**
     * Whether pane {@code paneId} already stands where {@link #over} would put it, so
     * maximising it would change nothing worth a button: each of its four edges lies within
     * {@code slack} px (at least half a pixel) of the Workspace's room as shown, which starts
     * {@code scroll} along the strip and is {@code width}×{@code height}. The header passes the
     * pane gap, so a change no larger than the gaps does not count. False when it is not in
     * {@code layout}.
     */
    public static boolean fills(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId,
                                float scroll, float width, float height, float slack) {
        float within = Math.max(0.5f, slack);
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.paneId != paneId) continue;
            return Math.abs(p.left - scroll) <= within && Math.abs(p.top) <= within
                && Math.abs(p.right - (scroll + width)) <= within && Math.abs(p.bottom - height) <= within;
        }
        return false;
    }
}
