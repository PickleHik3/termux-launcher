package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;

import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.Test;

/** The ids old doors had (session.panel, session.browser, the Workspace picker) all open Overview. */
public class OverviewDoorsRoutingTest {

    @Test
    public void theOldDoorIdsAreOverviews() {
        for (String old : new String[] {"session.panel", "session.browser", "workspace.picker",
            "workspace.save_prompt", "app.open_drawer"}) {
            assertEquals(old, LauncherToolRegistry.TOOL_OVERVIEW_TOGGLE,
                com.termux.shared.termux.tools.ToolAliases.canonical(old));
        }
    }
}
