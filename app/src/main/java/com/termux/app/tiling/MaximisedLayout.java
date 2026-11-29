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

    /**
     * Whether window {@code windowId} already stands where {@link #over} would put it (within half
     * a pixel), so maximising it would change nothing; false when it is not in {@code layout}.
     */
    public static boolean fills(@NonNull ScrollingLayoutPolicy.Layout layout, long windowId,
                                float scroll, float width, float height) {
        for (ScrollingLayoutPolicy.Placement p : layout.placements) {
            if (p.windowId != windowId) continue;
            return Math.abs(p.left - scroll) < 0.5f && Math.abs(p.top) < 0.5f
                && Math.abs(p.right - (scroll + width)) < 0.5f && Math.abs(p.bottom - height) < 0.5f;
        }
        return false;
    }
}
