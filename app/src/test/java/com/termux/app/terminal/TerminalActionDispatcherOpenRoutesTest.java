package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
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

/** pane.open and window.open: their arguments, refusals, ownership and the stack's ids in the answer. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherOpenRoutesTest {

    private final TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
    private PaneRoutesHost host;
    private TerminalSession usersShell;

    @Before public void attach() throws java.io.IOException {
        AgentPaneRegistry.getInstance().clear();
        host = new PaneRoutesHost();
        usersShell = host.addShell("user");
        dispatcher.attach(host);
    }

    @After public void detach() {
        dispatcher.detach(host);
        AgentPaneRegistry.getInstance().clear();
    }

    // --- pane.open ---

    @Test public void paneOpen_addsAnOwnedPaneAndTagsItInPaneList() throws JSONException {
        JSONObject result = dispatcher.execute("pane.open", new JSONObject()
            .put("command", new JSONArray().put("make").put("test"))
            .put("title", "build").put("tag", "claude"));
        assertTrue(result.toString(), result.getBoolean("ok"));
        JSONObject pane = result.getJSONObject("pane");
        String id = pane.getString("id");
        assertEquals("build", pane.getString("name"));
        assertEquals("claude", pane.getJSONObject("agent").getString("tag"));
        assertEquals("make", pane.getJSONObject("agent").getJSONArray("command").getString(0));
        assertTrue(pane.getBoolean("focused"));
        assertEquals(Arrays.asList("make", "test"), host.lastCommand);
        assertTrue(AgentPaneRegistry.getInstance().isOwned(id));

        // pane.list shows the agent's tag on its pane and none on the user's.
        JSONArray windows = dispatcher.execute("pane.list", new JSONObject()).getJSONArray("windows");
        assertEquals(2, windows.length());
        JSONObject users = windows.getJSONObject(0).getJSONArray("panes").getJSONObject(0);
        JSONObject agents = windows.getJSONObject(1).getJSONArray("panes").getJSONObject(0);
        assertTrue(users.isNull("agent"));
        assertEquals(id, agents.getString("id"));
        assertEquals("claude", agents.getJSONObject("agent").getString("tag"));
        assertFalse(windows.getJSONObject(0).getBoolean("owned"));
        assertTrue(windows.getJSONObject(1).getBoolean("owned"));
    }

    @Test public void paneOpen_acceptsACommandLineAndCanLeaveFocusAlone() throws JSONException {
        JSONObject result = dispatcher.execute("pane.open", new JSONObject()
            .put("command", "kitten icat out.png").put("focus", false));
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals(Arrays.asList("sh", "-c", "kitten icat out.png"), host.lastCommand);
        assertFalse(host.lastFocus);
        assertSame(usersShell, host.currentSession());
        assertFalse(result.getJSONObject("pane").getBoolean("focused"));
    }

    @Test public void paneOpen_withNoCommandOpensAPlainShell() throws JSONException {
        JSONObject result = dispatcher.execute("pane.open", new JSONObject());
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertTrue(host.lastCommand.isEmpty());
        assertTrue("focus defaults true", host.lastFocus);
        assertNull(host.lastCwd);
    }

    @Test public void paneOpen_refusesABadCommand() throws JSONException {
        JSONObject bad = dispatcher.execute("pane.open", new JSONObject().put("command", 42));
        assertEquals(400, bad.getInt("_statusCode"));
        assertEquals("bad_request", bad.getString("error"));
        JSONObject badElement = dispatcher.execute("pane.open", new JSONObject()
            .put("command", new JSONArray().put("ok").put(7)));
        assertEquals("bad_request", badElement.getString("error"));
        assertEquals(1, host.stack.size());
        assertEquals(0, AgentPaneRegistry.getInstance().size());
    }

    @Test public void paneOpen_refusesWhenNoPaneCanBeAdded() throws JSONException {
        host.refuseOpen = true;
        JSONObject result = dispatcher.execute("pane.open", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("pane_open_failed", result.getString("error"));
        assertEquals(0, AgentPaneRegistry.getInstance().size());
    }

    @Test public void paneOpen_acceptsPlacementFieldsAndIgnoresThem() throws JSONException {
        JSONObject result = dispatcher.execute("pane.open", new JSONObject()
            .put("from", "no-such-pane").put("direction", "left").put("size", 0.3)
            .put("columns", 40).put("focus", false));
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals(result.getJSONObject("pane").getString("id"), result.getString("id"));
        assertEquals(2, host.stack.size());
    }

    // --- window.open ---

    @Test public void windowOpen_answersTheStacksIdsAndOwnsItsShell() throws JSONException {
        JSONObject result = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("make").put("test"))
            .put("title", "build").put("cwd", "/data/proj").put("tag", "codex"));
        assertTrue(result.toString(), result.getBoolean("ok"));

        String id = result.getString("id");
        assertEquals("pane names the same shell", id, result.getString("pane"));
        assertEquals("the stack's index of its window", 1, result.getInt("window"));
        assertEquals("the stack's id of its window", host.stack.get(1).id, result.getLong("windowId"));
        assertEquals(id, host.stack.get(1).shell.mHandle);
        assertEquals(Arrays.asList("make", "test"), host.lastCommand);
        assertEquals("build", host.lastTitle);
        assertEquals("/data/proj", host.lastCwd);
        assertTrue("focus defaults true", host.lastFocus);
        assertTrue(AgentPaneRegistry.getInstance().isOwned(id));
        assertEquals("codex", AgentPaneRegistry.getInstance().get(id).tag);
    }

    @Test public void windowOpen_acceptsACommandLineAndNoFocus() throws JSONException {
        JSONObject line = dispatcher.execute("window.open", new JSONObject()
            .put("command", "kitten icat out.png"));
        assertTrue(line.toString(), line.getBoolean("ok"));
        assertEquals(Arrays.asList("sh", "-c", "kitten icat out.png"), host.lastCommand);
        assertTrue(host.lastFocus);

        JSONObject quiet = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("sleep").put("1")).put("focus", false));
        assertTrue(quiet.toString(), quiet.getBoolean("ok"));
        assertFalse(host.lastFocus);
    }

    @Test public void windowOpen_refusesABadOrMissingCommand() throws JSONException {
        for (JSONObject arguments : new JSONObject[] {
                new JSONObject().put("command", 42),
                new JSONObject(),
                new JSONObject().put("command", new JSONArray().put("ok").put(7)),
                new JSONObject().put("command", "   ")}) {
            JSONObject result = dispatcher.execute("window.open", arguments);
            assertEquals(arguments.toString(), 400, result.getInt("_statusCode"));
            assertEquals(arguments.toString(), "bad_request", result.getString("error"));
        }
        assertEquals(1, host.stack.size());
    }

    @Test public void windowOpen_refusesWhenNoWindowCanBeOpened() throws JSONException {
        host.refuseOpen = true;
        JSONObject result = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("make")));
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("window_open_failed", result.getString("error"));
        assertEquals(0, AgentPaneRegistry.getInstance().size());
    }

    @Test public void windowOpen_ownershipMatchesThePaneApi() throws JSONException {
        String opened = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("make"))).getString("id");

        assertTrue(dispatcher.execute("pane.write", new JSONObject()
            .put("id", opened).put("text", "ls").put("enter", true)).getBoolean("ok"));
        assertTrue(dispatcher.execute("pane.read", new JSONObject().put("id", opened)).getBoolean("ok"));
        JSONObject refused = dispatcher.execute("pane.write", new JSONObject()
            .put("id", usersShell.mHandle).put("text", "rm -rf /"));
        assertEquals(403, refused.getInt("_statusCode"));
        assertEquals("not_owned", refused.getString("error"));

        assertTrue(dispatcher.execute("pane.close", new JSONObject().put("id", opened)).getBoolean("ok"));
        assertFalse(AgentPaneRegistry.getInstance().isOwned(opened));
    }

    @Test public void windowOpen_aStoppedHostStillOpensAndOwnsAWindow() throws JSONException {
        host.visible = false;
        JSONObject result = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("make")).put("focus", true));
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertTrue(AgentPaneRegistry.getInstance().isOwned(result.getString("id")));
        assertFalse("no hint toast for a background-safe route", host.called("showTerminalActionHint"));
    }

    @Test public void windowOpen_compatibilityModeRefuses() throws JSONException {
        host.splitPanesEnabled = false;
        for (String tool : new String[] {"window.open", "pane.open"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject()
                .put("command", new JSONArray().put("make")));
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "splits_disabled", result.getString("error"));
        }
    }
}
