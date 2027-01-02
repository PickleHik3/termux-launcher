package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPlacement;
import com.termux.app.controlbar.dock.DockShippedLayouts;
import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockLayoutKind;
import com.termux.app.leader.Leader;
import com.termux.app.page.UseAs;
import com.termux.app.terminal.TerminalKeyBindingResolver;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** The guide names what this layout's Dock really holds. */
public class GettingAroundLayoutTest {

    private static DockLayout workspace(UseAs useAs, String place) {
        return DockShippedLayouts.derive(useAs, place, false, false).of(DockLayoutKind.TERMINAL);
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
