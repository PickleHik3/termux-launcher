package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.terminal.TerminalPaneController;

import org.junit.Test;

/** The seam between the stack's long window ids and the pane controller's int hosted ids (#418). */
public class TilingHostedIdsTest {

    @Test
    public void aPaneIdComesBackFromItsHostedId() {
        for (long id : new long[] {1, 2, 99, Integer.MAX_VALUE}) {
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
        assertTrue(TilingHostedIds.hostedId(1) < 0);
        assertNotEquals(TerminalPaneController.Window.NOT_HOSTED,
            TilingHostedIds.hostedId(Integer.MAX_VALUE));
    }

    @Test
    public void anIdTheHostedRangeCannotHoldIsRefused() {
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(0));
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(-5));
        assertEquals(TilingHostedIds.NONE, TilingHostedIds.hostedId(Integer.MAX_VALUE + 1L));
        assertEquals(TilingStack.NO_PANE, TilingHostedIds.paneId(7));
    }
}
