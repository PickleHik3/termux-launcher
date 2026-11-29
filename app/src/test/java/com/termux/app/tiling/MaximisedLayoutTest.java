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
}
