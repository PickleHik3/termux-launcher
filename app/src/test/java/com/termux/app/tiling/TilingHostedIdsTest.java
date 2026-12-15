package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.TerminalPaneController;

import org.junit.Test;

/** The seam between the stack's long pane ids and the pane controller's int hosted ids (#418). */
public class TilingHostedIdsTest {

    @Test
    public void aPaneIdComesBackFromItsHostedId() {
        for (long id : new long[] {1, 2, 99, TilingHostedIds.MAX_PANE_ID}) {
            int hosted = TilingHostedIds.hostedId(id);
            assertTrue(TilingHostedIds.isTilingPane(hosted));
            assertEquals(id, TilingHostedIds.paneId(hosted));
        }
    }

    @Test
    public void hostedIdsNeverMeetAWidgetsOrTheUnhostedMark() {
        // AppWidget ids are 0 or more; the pane controller's "not hosted" is Integer.MIN_VALUE.
        assertFalse(TilingHostedIds.isTilingPane(0));
        assertFalse(TilingHostedIds.isTilingPane(42));
        assertFalse(TilingHostedIds.isTilingPane(TerminalPaneController.Window.NOT_HOSTED));
        assertNotEquals(TerminalPaneController.Window.NOT_HOSTED, TilingHostedIds.hostedId(1));
        assertNotEquals(TerminalPaneController.Window.NOT_HOSTED,
            TilingHostedIds.hostedId(TilingHostedIds.MAX_PANE_ID));
    }

    @Test
    public void aBuiltInWidgetsKeyIsNeverATilingPane() {
        // Built-in widgets (the Terminal widget, Home's app icons) are keyed from -1 downward:
        // the first Terminal widget on a fresh Home is -1, which pane 1 was once hosted as.
        for (int key = -1; key >= -100_000; key--) {
            assertFalse("built-in key " + key, TilingHostedIds.isTilingPane(key));
        }
        assertTrue(TilingHostedIds.hostedId(1) < -TilingHostedIds.MAX_PANE_ID);
    }

    @Test
    public void anIdTheHostedRangeCannotHoldIsRefused() {
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(0));
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(-5));
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(TilingHostedIds.MAX_PANE_ID + 1L));
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(Integer.MAX_VALUE + 1L));
        assertEquals(TilingStack.NO_PANE, TilingHostedIds.paneId(7));
    }
}
