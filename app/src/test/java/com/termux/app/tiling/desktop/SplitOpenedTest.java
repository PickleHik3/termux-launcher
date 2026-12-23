package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;

import com.termux.app.tiling.TilingStack;

import java.util.Arrays;
import java.util.HashSet;

import org.junit.Test;

/** Which pane opens out of an edge as a window turns bare or split (spec bare-window-glass). */
public class SplitOpenedTest {

    @Test
    public void aSplitOpensTheNewPane() {
        assertEquals(7L, TilingDesktop.splitOpened(true, new HashSet<>(Arrays.asList(3L)), 7L));
    }

    @Test
    public void aPaneThatShowedOpensNothing() {
        assertEquals(TilingStack.NO_PANE,
            TilingDesktop.splitOpened(true, new HashSet<>(Arrays.asList(3L, 7L)), 3L));
    }

    @Test
    public void aWindowOfOneTileOpensNothing() {
        // A tab group alone in its window shows another tab: the pane is new, the tile is not.
        assertEquals(TilingStack.NO_PANE,
            TilingDesktop.splitOpened(false, new HashSet<>(Arrays.asList(3L)), 7L));
    }
}
