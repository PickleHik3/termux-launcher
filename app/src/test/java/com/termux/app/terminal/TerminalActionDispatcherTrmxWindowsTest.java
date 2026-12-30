package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.terminal.TerminalSession;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

/** What the API lists and does of windows and Workspaces (ADR 0083): a window with its panes, never a pane alone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherTrmxWindowsTest {

    private final TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
    private PaneRoutesHost host;
    private TerminalSession fish;
    private TerminalSession htop;
    private PaneRoutesHost.Entry firefox;

    /** Workspace 1 holds fish (1); Workspace 2, called notes, htop (2) with Firefox (3) beside it. */
    @Before public void attach() throws java.io.IOException {
        AgentPaneRegistry.getInstance().clear();
        host = new PaneRoutesHost();
        fish = host.addShell("fish");
        htop = host.addShell("htop");
        firefox = host.addLinuxApp("Firefox", 2);
        host.workspaces.add("notes");
        for (long id : new long[] {2, 3}) {
            host.entry(id).workspace = 2;
            host.entry(id).onScreen = false;
        }
        dispatcher.attach(host);
    }

    @After public void detach() {
        dispatcher.detach(host);
        AgentPaneRegistry.getInstance().clear();
    }

    private JSONObject run(String tool, Object... fields) throws JSONException {
        JSONObject arguments = new JSONObject();
        for (int i = 0; i < fields.length; i += 2) arguments.put((String) fields[i], fields[i + 1]);
        return dispatcher.execute(tool, arguments);
    }

    private static void refused(JSONObject result, int status, String code) throws JSONException {
        assertEquals(result.toString(), status, result.getInt("_statusCode"));
        assertEquals(code, result.getString("error"));
    }

    @Test public void theListHasEachWindowWithItsPanes() throws JSONException {
        JSONObject result = run("pane.list");

        JSONArray windows = result.getJSONArray("windows");
        assertEquals(2, windows.length());
        JSONObject second = windows.getJSONObject(1);
        assertEquals(2, second.getLong("id"));
        assertEquals(2, second.getInt("workspace"));
        assertEquals("notes", second.getString("workspaceName"));
        assertEquals("Workspace 2", second.getString("place"));
        assertEquals(htop.mHandle, second.getString("focusedPane"));
        assertFalse(second.getBoolean("current"));
        JSONArray panes = second.getJSONArray("panes");
        assertEquals(2, panes.length());
        JSONObject shell = panes.getJSONObject(0);
        assertEquals(htop.mHandle, shell.getString("id"));
        assertEquals(2, shell.getLong("number"));
        assertEquals(2, shell.getLong("window"));
        assertEquals(40, shell.getJSONObject("geometry").getInt("columns"));
        JSONObject app = panes.getJSONObject(1);
        assertTrue("no terminal, no id: only its number", app.isNull("id"));
        assertEquals(3, app.getLong("number"));
        assertEquals("linux_app", app.getString("kind"));
        assertEquals("Firefox", app.getString("name"));
        assertEquals(fish.mHandle, result.getString("activePane"));
        assertEquals("Workspace 1", result.getString("front"));
        assertTrue(windows.getJSONObject(0).getBoolean("current"));
    }

    @Test public void aWindowIsNamedByItsLowestPaneWhicheverOneIsAsked() throws JSONException {
        assertEquals(2, run("pane.info", "id", "3").getJSONObject("window").getLong("id"));
        assertEquals(3, run("pane.info", "id", "3").getJSONObject("pane").getLong("number"));
        assertEquals(htop.mHandle, run("pane.info", "id", htop.mHandle).getJSONObject("pane").getString("id"));
    }

    @Test public void windowFocusGoesBackToThePaneFocusedThereOrToThePaneNamed() throws JSONException {
        host.current = 3;
        assertTrue(run("window.focus", "id", "1").getBoolean("ok"));
        host.calls.clear();
        // Its own id: the pane last in focus there; the stand-in says it is its first.
        assertEquals(2, run("window.focus", "id", "2").getJSONObject("window").getLong("id"));
        run("window.focus", "id", "3");
        run("window.focus", "id", fish.mHandle);
        assertEquals(Arrays.asList("focus 2", "focus 3", "focus 1"), host.calls);
    }

    @Test public void aLinuxAppIsFocusedByItsNumberAndHasNoTerminalToType() throws JSONException {
        assertTrue(run("pane.focus", "id", "3").getBoolean("ok"));
        assertEquals(firefox.id, host.current);
        refused(run("pane.write", "id", "3", "text", "x"), 409, "no_terminal");
        refused(run("pane.read", "id", "3"), 409, "no_terminal");
    }

    @Test public void anUnknownWindowIsNotFound() throws JSONException {
        refused(run("window.focus", "id", "99"), 404, "window_not_found");
        refused(run("window.focus"), 400, "bad_request");
        refused(run("window.close_by_id", "id", "99"), 404, "window_not_found");
        assertTrue(host.calls.isEmpty());
    }

    @Test public void windowCloseClosesEveryPaneAndOnlyWhenAllWereOpenedHere() throws JSONException {
        AgentPaneRegistry opened = AgentPaneRegistry.getInstance();
        opened.register(htop.mHandle, "", Collections.emptyList(), null);
        refused(run("window.close_by_id", "id", "2"), 403, "not_owned");
        assertEquals("nothing closed: Firefox is the user's", 3, host.stack.size());

        String more = run("pane.open", "from", htop.mHandle).getString("id");
        host.stack.remove(firefox);
        JSONObject closed = run("window.close_by_id", "id", "2");
        assertTrue(closed.toString(), closed.getBoolean("closed"));
        assertEquals(2, closed.getInt("panes"));
        assertEquals(1, host.stack.size());
        assertFalse(opened.isOwned(htop.mHandle) || opened.isOwned(more));
        refused(run("window.close_by_id", "id", "1"), 403, "not_owned");
    }

    @Test public void windowCloseSaysClosedOnlyOnceTheWindowHasGone() throws JSONException {
        host.stack.remove(firefox);
        AgentPaneRegistry.getInstance().register(htop.mHandle, "", Collections.emptyList(), null);
        host.refuseClose = true;
        refused(run("window.close_by_id", "id", "2"), 409, "not_closed");
        assertTrue("still owned: a retry may close it", AgentPaneRegistry.getInstance().isOwned(htop.mHandle));
        host.refuseClose = false;
        assertTrue(run("window.close_by_id", "id", "2").getBoolean("ok"));
    }

    @Test public void workspacesAreListedGoneToAndNamed() throws JSONException {
        JSONArray all = run("workspace.stack").getJSONArray("workspaces");
        assertEquals(2, all.length());
        assertTrue(all.getJSONObject(0).isNull("name"));
        assertTrue(all.getJSONObject(0).getBoolean("current"));
        assertEquals("notes", all.getJSONObject(1).getString("name"));
        assertEquals(1, all.getJSONObject(1).getInt("windows"));
        assertEquals(2, all.getJSONObject(1).getInt("panes"));

        assertTrue(run("workspace.focus", "workspace", "Notes").getJSONObject("workspace").getBoolean("current"));
        assertEquals(2, host.workspaceInFront);
        assertEquals(1, run("workspace.focus", "workspace", "1").getJSONObject("workspace").getInt("number"));

        assertEquals("web", run("workspace.name", "workspace", "2", "name", "web").getJSONObject("workspace").getString("name"));
        assertTrue(run("workspace.name", "workspace", "web", "name", "").getJSONObject("workspace").isNull("name"));
        refused(run("workspace.focus", "workspace", "7"), 404, "workspace_not_found");
        refused(run("workspace.focus"), 400, "bad_request");
        refused(run("workspace.name", "workspace", "1"), 400, "bad_request");
    }

    @Test public void theyAllAnswerWhileAnotherAppIsInFront() throws JSONException {
        host.visible = false;
        for (String tool : new String[] {"workspace.stack", "pane.list"}) assertTrue(tool, run(tool).getBoolean("ok"));
        assertTrue(run("workspace.focus", "workspace", "2").getBoolean("ok"));
        assertTrue(run("agent.status", "id", fish.mHandle, "state", "working").getBoolean("ok"));
    }

    @Test public void terminalStateCountsTheWindowsAndThePanesOnScreen() throws JSONException {
        JSONObject state = run("terminal.state");
        assertEquals(2, state.getInt("windows"));
        assertEquals(0, state.getInt("currentWindow"));
        assertEquals("Workspace 1 is in front", 1, state.getInt("visiblePanes"));
        assertEquals(0, state.getInt("floatingPanes"));

        host.entry(1).onScreen = false;
        PaneRoutesHost.Entry floats = host.entry(2);
        floats.floating = floats.onScreen = true;
        host.current = 2;
        state = run("terminal.state");
        assertEquals(1, state.getInt("currentWindow"));
        assertEquals(1, state.getInt("visiblePanes"));
        assertEquals(1, state.getInt("floatingPanes"));
        assertTrue(state.getBoolean("focusedPaneFloating"));
    }
}
