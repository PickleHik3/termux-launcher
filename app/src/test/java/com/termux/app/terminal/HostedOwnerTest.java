package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A hosted terminal's owner: a Workspace pane and a Terminal widget are never the same owner. */
public class HostedOwnerTest {

    @Test public void aPaneAndAWidgetAreNeverTheSameOwnerWhateverTheirNumbers() {
        for (int n = -5; n <= 5; n++) {
            assertNotEquals(HostedOwner.workspacePane(n), HostedOwner.terminalWidget(n));
        }
        // Built-in widgets are keyed from -1 down, AppWidgets from 0 up, panes from 1 up.
        assertNotEquals(HostedOwner.workspacePane(1), HostedOwner.terminalWidget(-1));
        assertNotEquals(HostedOwner.workspacePane(Integer.MIN_VALUE), HostedOwner.terminalWidget(Integer.MIN_VALUE));
    }

    @Test public void anOwnerKnowsItsKindAndNumber() {
        HostedOwner pane = HostedOwner.workspacePane(3_000_000_000L);
        assertTrue(pane.isWorkspacePane());
        assertFalse(pane.isTerminalWidget());
        assertEquals(3_000_000_000L, pane.paneId());

        HostedOwner widget = HostedOwner.terminalWidget(-2);
        assertTrue(widget.isTerminalWidget());
        assertFalse(widget.isWorkspacePane());
        assertEquals(-2, widget.widgetKey());
    }

    @Test public void sameKindAndNumberAreEqual() {
        assertEquals(HostedOwner.workspacePane(7), HostedOwner.workspacePane(7));
        assertEquals(HostedOwner.terminalWidget(-1).hashCode(), HostedOwner.terminalWidget(-1).hashCode());
    }

    @Test(expected = IllegalStateException.class)
    public void aWidgetHasNoPaneId() {
        HostedOwner.terminalWidget(1).paneId();
    }

    @Test(expected = IllegalStateException.class)
    public void aPaneHasNoWidgetKey() {
        HostedOwner.workspacePane(1).widgetKey();
    }
}
