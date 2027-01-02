package com.termux.launcherctl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.models.LauncherToolRegistry;
import com.termux.app.terminal.TerminalActionDispatcher;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.HashSet;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
public class ActionRoutesTest {

    private static String refusal(String id) throws Exception {
        org.json.JSONObject refusal =
            ActionRoutes.refusalOf(id, LauncherToolRegistry.getInstance().getTool(id));
        return refusal == null ? null : refusal.getString("error");
    }

    @Test
    public void placesAndScreensAreRunnable() throws Exception {
        for (String id : new String[]{"wall.widgets", "wall.terminal", "app.open_app_drawer",
            "app.open_settings", "app.command_palette", "edit_mode.open", "overview.toggle",
            "workspace.go.2"}) {
            assertNull(id, refusal(id));
        }
    }

    /** What the pane routes keep a script out of, an action must not let it into. */
    @Test
    public void whatReachesTheUsersShellsOrAsksFirstIsRefused() throws Exception {
        for (String id : new String[]{"pane.close_focused", "clipboard.paste", "clipboard.copy_selected",
            "terminal.share_transcript", "terminal.share_selected", "terminal.reset",
            "voice.dictate", "fonts.install"}) {
            assertEquals(id, "needs_user", refusal(id));
        }
        // The pane routes' own tools check who opened the pane; by id they would not be asked.
        for (String id : new String[]{"pane.write", "pane.read", "pane.close", "terminal.state",
            "workspace.delete", "contact.open", "device.restart", "", "nope"}) {
            assertEquals(id, "no_action", refusal(id));
        }
    }

    @Test
    public void everyListedActionIsOneTheDispatcherRuns() {
        Set<String> ids = new HashSet<>();
        for (LauncherToolRegistry.ToolMetadata tool : ActionRoutes.actions()) {
            assertTrue(tool.name, TerminalActionDispatcher.handles(tool.name));
            ids.add(tool.name);
        }
        assertTrue(ids.contains("wall.widgets"));
        assertFalse(ids.contains("pane.close_focused"));
    }
}
