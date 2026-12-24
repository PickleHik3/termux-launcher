package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.ControlBarTool;
import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.leader.Leader;
import com.termux.app.terminal.TerminalKeyBindingResolver;
import com.termux.app.wall.UseAs;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** The practice draws and names what this layout's Dock really holds. */
public class GettingAroundLayoutTest {

    private static DockLayout workspace(UseAs useAs, String place) {
        return DockShippedLayouts.derive(useAs, place, false, false).of(DockLayoutKind.TERMINAL);
    }

    @Test
    public void theWorkspaceNumberIsWhereTheLayoutHasIt() {
        assertTrue(GettingAroundSection.numberRow(workspace(UseAs.HOME, StatusPlacement.TOP)).isTop());
        assertTrue(GettingAroundSection.numberRow(
            workspace(UseAs.TERMINAL_HOME, StatusPlacement.TOP)).isTop());
        assertFalse(GettingAroundSection.numberRow(workspace(UseAs.HOME, StatusPlacement.DOCK)).isTop());
        assertFalse(GettingAroundSection.numberRow(workspace(UseAs.TERMINAL, StatusPlacement.TOP)).isTop());
        assertNull(GettingAroundSection.numberRow(workspace(UseAs.HOME, StatusPlacement.HIDDEN)));
    }

    @Test
    public void newTerminalIsNamedOnlyWhereTheDockHasIt() {
        assertTrue(GettingAroundSection.hasTool(
            workspace(UseAs.HOME, StatusPlacement.TOP), ControlBarTool.NEW_TERMINAL));
        assertTrue(GettingAroundSection.hasTool(
            workspace(UseAs.TERMINAL, StatusPlacement.TOP), ControlBarTool.NEW_TERMINAL));
        assertFalse(GettingAroundSection.hasTool(
            workspace(UseAs.TERMINAL_HOME, StatusPlacement.TOP), ControlBarTool.NEW_TERMINAL));
    }

    /** A leader of one's own rewrites the strokes as typed; the key after it stays the same. */
    @Test
    public void newPanesKeyIsFoundUnderEveryLeader() {
        Leader before = TerminalKeyBindingResolver.getInstance().leader();
        try {
            for (Leader leader : Arrays.asList(Leader.TRMX_KEY, Leader.CTRL_ALT,
                    Leader.of(Leader.CUSTOM_NAME, "ctrl+shift"), Leader.of(Leader.CUSTOM_NAME, "ctrl+b"))) {
                TerminalKeyBindingResolver.setLeader(leader);
                assertEquals(leader.toString(), "enter", GettingAroundSection.paneKey(
                    TerminalKeyBindingResolver.getInstance().holdersByStoredStroke()));
            }
        } finally {
            TerminalKeyBindingResolver.setLeader(before);
        }
        assertNull(GettingAroundSection.paneKey(Collections.emptyMap()));
    }

    @Test
    public void newPanesKeyMayHaveShiftBesideIt() {
        assertEquals("shift+n", GettingAroundSection.paneKey(Collections.singletonMap(
            Leader.CANONICAL_PREFIX + "shift+n", new TerminalKeyBindingResolver.Hint("pane.new", null))));
    }
}
