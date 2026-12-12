package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import org.junit.Test;

/** The strip's window stepping, as an edge dwell during a carry reads it. */
public class ScrollingLayoutPolicyTest {

    /** Windows of 1000, 300 and 1000 wide with 20 between, in a 1000 wide room. */
    private static ScrollingLayoutPolicy.Layout unequal() {
        return new ScrollingLayoutPolicy.Layout(Arrays.asList(
            new ScrollingLayoutPolicy.Placement(1, 0, 0, 20f, 0f, 1020f, 800f),
            new ScrollingLayoutPolicy.Placement(2, 1, 0, 1040f, 0f, 1340f, 800f),
            new ScrollingLayoutPolicy.Placement(3, 2, 0, 1360f, 0f, 2360f, 800f)), 2380f);
    }

    @Test public void carryDwellMovesToAdjacentWindow() {
        ScrollingLayoutPolicy.Layout layout = unequal();

        assertEquals("the narrow bay, not a room's width on", 1040f, layout.adjacentWindowScroll(0f, true, 1000f), 0f);
        assertEquals("then the next, kept inside the strip", 1360f, layout.adjacentWindowScroll(1040f, true, 1000f), 0f);
        assertEquals("nothing after the last", 1360f, layout.adjacentWindowScroll(1360f, true, 1000f), 0f);
        assertEquals("back one bay", 1040f, layout.adjacentWindowScroll(1360f, false, 1000f), 0f);
        assertEquals("back to the first", 20f, layout.adjacentWindowScroll(1040f, false, 1000f), 0f);
        assertEquals("nothing before the first", 0f, layout.adjacentWindowScroll(0f, false, 1000f), 0f);
        assertEquals("from mid-bay, back goes to its start first", 1040f, layout.adjacentWindowScroll(1200f, false, 1000f), 0f);
        assertEquals("never past the strip's end", 880f, layout.adjacentWindowScroll(0f, true, 1500f), 0f);
    }
}
