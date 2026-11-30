package com.termux.app.tiling;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/** Whether maximising a window would change its bounds: Maximize shows only where it would. */
public class MaximisedLayoutTest {

    @Test
    public void aWindowThatFillsTheRoomGainsNothingFromMaximise() {
        // Window 1 fills a 1080×2000 room scrolled to 1080; window 2 is half of the next column's height.
        ScrollingLayoutPolicy.Layout layout = new ScrollingLayoutPolicy.Layout(Arrays.asList(
            new ScrollingLayoutPolicy.Placement(1, 0, 0, 1080f, 0f, 2160f, 2000f),
            new ScrollingLayoutPolicy.Placement(2, 1, 0, 2160f, 0f, 2700f, 1000f)), 2700f);

        assertTrue(MaximisedLayout.fills(layout, 1, 1080f, 1080f, 2000f));
        assertFalse("narrower or shorter than the room", MaximisedLayout.fills(layout, 2, 2160f, 1080f, 2000f));
        assertFalse("scrolled away, maximise brings it in", MaximisedLayout.fills(layout, 1, 0f, 1080f, 2000f));
        assertFalse("not laid out", MaximisedLayout.fills(layout, 3, 1080f, 1080f, 2000f));
    }

    @Test
    public void onPongAFullWidthWindowFillsAndEveryRealChangeShowsMaximize() {
        // Pong: 1080×2412 at 420dpi (2.625). The room is the screen less the 12dp edge each side,
        // the status bar above and the Workspace's control bar (104dp and its 6dp margins) below;
        // windows keep the 8dp gap between them.
        float d = 2.625f;
        float edge = 12f * d;
        float width = 1080f - 2f * edge;
        float height = 2412f - 110f - (104f + 2f * 6f) * d - 2f * edge;
        float gap = 8f * d;
        ScrollingLayoutPolicy.Viewport v = new ScrollingLayoutPolicy.Viewport(width, height, gap, false);
        ScrollingLayoutPolicy.State state = ScrollingLayoutPolicy.open(ScrollingLayoutPolicy.State.EMPTY, v, 1);
        state = ScrollingLayoutPolicy.open(state, v, 2);
        state = ScrollingLayoutPolicy.open(state, v, 3);
        ScrollingLayoutPolicy.Layout layout = ScrollingLayoutPolicy.layout(state, v);
        // Window 3, full width and focused, stands exactly in the room: Maximize stays out.
        assertTrue(MaximisedLayout.fills(layout, 3, state.scroll, width, height, gap));
        assertTrue(MaximisedLayout.fills(layout, 3, state.scroll, width, height));
        // Window 2 is scrolled a whole column away: maximising brings it in.
        assertFalse(MaximisedLayout.fills(layout, 2, state.scroll, width, height, gap));
        // Scrolled by just over a gap, Maximize shows; by a gap or less it does not.
        assertFalse(MaximisedLayout.fills(layout, 3, state.scroll - gap - 1f, width, height, gap));
        assertTrue(MaximisedLayout.fills(layout, 3, state.scroll - gap, width, height, gap));
        // Half width, or stacked under another window: Maximize shows.
        ScrollingLayoutPolicy.State half = ScrollingLayoutPolicy.setWidthPreset(state, v, 3, 0.5f);
        assertFalse(MaximisedLayout.fills(ScrollingLayoutPolicy.layout(half, v), 3, half.scroll, width, height, gap));
        ScrollingLayoutPolicy.State stacked = ScrollingLayoutPolicy.stackInto(state, v, 3, -1);
        assertFalse(MaximisedLayout.fills(ScrollingLayoutPolicy.layout(stacked, v), 3, stacked.scroll, width, height,
            gap));
    }
}
