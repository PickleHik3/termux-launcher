package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** How the layouts read a held mark's changes (#425): reorder, minimised, maximised. */
public class PaneMenuLayoutTest {

    private static final float W = 1000f;
    private static final float H = 2000f;
    private static final float GAP = 20f;
    private static final ScrollingLayoutPolicy.Viewport PORTRAIT =
        new ScrollingLayoutPolicy.Viewport(W, H, GAP, false);

    private static TilingStack withShells(int count) {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        for (int i = 0; i < count; i++) stack.open(PaneSpec.shell(null));
        return stack;
    }

    private static ScrollingLayoutPolicy.Placement placementOf(ScrollingLayoutPolicy.Layout layout, long id) {
        for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.paneId == id) return p;
        return null;
    }

    /** Workspace 1's panes laid out as windows in the portrait room. */
    private static ScrollingLayoutPolicy.Layout layoutOf(TilingStack stack) {
        Windows.Metrics m = new Windows.Metrics(PORTRAIT.width, PORTRAIT.height, PORTRAIT.gap, 1f, 0f, 0f);
        return Windows.arrange(Windows.sync(Windows.tilesOf(stack.workspace(1)), null, -1L, m), m).layout();
    }

    private static List<Long> ids(ScrollingLayoutPolicy.Layout layout) {
        List<Long> ids = new ArrayList<>();
        for (ScrollingLayoutPolicy.Placement p : layout.placements) ids.add(p.paneId);
        return ids;
    }

    @Test
    public void aMinimisedPaneHoldsNoPlaceInItsWindow() {
        TilingStack stack = withShells(3);
        stack.setMinimised(2, true);

        assertEquals(java.util.Arrays.asList(1L, 3L), ids(layoutOf(stack)));
    }


    @Test
    public void aMaximisedPaneFillsTheRoomAloneWhereTheScreenIs() {
        TilingStack stack = withShells(3);
        ScrollingLayoutPolicy.Layout layout = layoutOf(stack);

        ScrollingLayoutPolicy.Layout max = MaximisedLayout.over(layout, 2, 640f, W, H, 0f, 0f);

        assertEquals(1, max.placements.size());
        ScrollingLayoutPolicy.Placement p = max.placements.get(0);
        assertEquals(2, p.paneId);
        assertEquals(640f, p.left, 0.01f);
        assertEquals(640f + W, p.right, 0.01f);
        assertEquals(0f, p.top, 0.01f);
        assertEquals(H, p.bottom, 0.01f);
        assertEquals(layout.stripWidth, max.stripWidth, 0.01f);
    }

    @Test
    public void aPaneNotInTheLayoutLeavesItAsItIs() {
        TilingStack stack = withShells(2);
        ScrollingLayoutPolicy.Layout layout = layoutOf(stack);

        assertSame(layout, MaximisedLayout.over(layout, 99, 0f, W, H, 0f, 0f));
    }

}
