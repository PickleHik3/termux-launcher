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
     * when the pane is not in it. Its frame goes on {@code sideLeft} and {@code sideRight} px past
     * that room ({@link Windows.Metrics#withSides}).
     */
    @NonNull
    static ScrollingLayoutPolicy.Layout over(@NonNull ScrollingLayoutPolicy.Layout layout, long paneId,
                                             float scroll, float width, float height, float sideLeft, float sideRight) {
        ScrollingLayoutPolicy.Placement found = null;
        for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == paneId) found = p;
        if (found == null) return layout;
        return new ScrollingLayoutPolicy.Layout(Collections.singletonList(new ScrollingLayoutPolicy.Placement(
            paneId, found.column, 0, scroll, 0f, scroll + width, height, sideLeft, sideRight)), layout.stripWidth);
    }
}
