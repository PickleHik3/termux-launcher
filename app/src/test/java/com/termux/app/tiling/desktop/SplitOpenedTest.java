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
        assertEquals(7L, TilingDesktop.splitOpened(false, new HashSet<>(Arrays.asList(3L)), 7L));
    }

    @Test
    public void framingTheOnePaneOpensNothing() {
        // Frame a single pane turned on: the same pane, now framed, grows its frame where it stands.
        assertEquals(TilingStack.NO_PANE,
            TilingDesktop.splitOpened(false, new HashSet<>(Arrays.asList(3L)), 3L));
    }

    @Test
    public void turningBareOpensNothing() {
        assertEquals(TilingStack.NO_PANE,
            TilingDesktop.splitOpened(true, new HashSet<>(Arrays.asList(3L, 7L)), 3L));
    }
}
