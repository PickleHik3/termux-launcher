package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** How the layouts read a held mark's changes (#425): reorder, minimised, maximised. */
public class WindowMenuLayoutTest {

    private static final float W = 1000f;
    private static final float H = 2000f;
    private static final float GAP = 20f;
    private static final ScrollingLayoutPolicy.Viewport PORTRAIT =
        new ScrollingLayoutPolicy.Viewport(W, H, GAP, false);

    private static TilingStack withShells(int count) {
        TilingStack stack = TilingStack.empty(1);
        stack.goTo(Place.workspace(1));
        for (int i = 0; i < count; i++) stack.open(WindowSpec.shell(null));
        return stack;
    }

    private static ScrollingLayoutPolicy.Placement placementOf(ScrollingLayoutPolicy.Layout layout, long id) {
        for (ScrollingLayoutPolicy.Placement p : layout.placements) if (p.windowId == id) return p;
        return null;
    }

    private static List<Long> ids(ScrollingLayoutPolicy.Layout layout) {
        List<Long> ids = new ArrayList<>();
        for (ScrollingLayoutPolicy.Placement p : layout.placements) ids.add(p.windowId);
        return ids;
    }

    @Test
    public void aMinimisedWindowHasNoColumn() {
        TilingStack stack = withShells(3);
        stack.setMinimised(2, true);

        ScrollingLayoutPolicy.State state = ScrollingColumns.sync(stack.workspace(1), null, PORTRAIT);

        assertEquals(2, state.columnCount());
        assertEquals(java.util.Arrays.asList(1L, 3L), ids(ScrollingLayoutPolicy.layout(state, PORTRAIT)));
    }

    @Test
    public void aMinimisedWindowsColumnKeptAsideComesBackAtItsWidth() {
        TilingStack stack = withShells(2);
        ScrollingLayoutPolicy.State state = ScrollingColumns.sync(stack.workspace(1), null, PORTRAIT);
        state = ScrollingLayoutPolicy.resizeFromGap(state, PORTRAIT, 0, -400f);
        float width = state.column(0).widthFraction;
        ScrollingLayoutPolicy.Column kept = ScrollingColumns.columnOf(state, 1);
        stack.setMinimised(1, true);
        state = ScrollingColumns.sync(stack.workspace(1), state, PORTRAIT);
        assertEquals(null, ScrollingColumns.columnOf(state, 1));

        stack.focusWindow(1);
        state = ScrollingColumns.sync(stack.workspace(1), ScrollingColumns.withColumn(state, kept), PORTRAIT);

        assertEquals(width, ScrollingColumns.columnOf(state, 1).widthFraction, 0.0001f);
    }

    @Test
    public void aMaximisedWindowFillsTheRoomAloneWhereTheScreenIs() {
        TilingStack stack = withShells(3);
        ScrollingLayoutPolicy.State state = ScrollingColumns.sync(stack.workspace(1), null, PORTRAIT);
        ScrollingLayoutPolicy.Layout layout = ScrollingLayoutPolicy.layout(state, PORTRAIT);

        ScrollingLayoutPolicy.Layout max = MaximisedLayout.over(layout, 2, 640f, W, H);

        assertEquals(1, max.placements.size());
        ScrollingLayoutPolicy.Placement p = max.placements.get(0);
        assertEquals(2, p.windowId);
        assertEquals(640f, p.left, 0.01f);
        assertEquals(640f + W, p.right, 0.01f);
        assertEquals(0f, p.top, 0.01f);
        assertEquals(H, p.bottom, 0.01f);
        assertEquals(layout.stripWidth, max.stripWidth, 0.01f);
    }

    @Test
    public void aWindowNotInTheLayoutLeavesItAsItIs() {
        TilingStack stack = withShells(2);
        ScrollingLayoutPolicy.State state = ScrollingColumns.sync(stack.workspace(1), null, PORTRAIT);
        ScrollingLayoutPolicy.Layout layout = ScrollingLayoutPolicy.layout(state, PORTRAIT);

        assertSame(layout, MaximisedLayout.over(layout, 99, 0f, W, H));
    }

}
