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
        assertEquals(Arrays.asList("make", "test"), host.lastRequest.command);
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
        assertEquals(Arrays.asList("sh", "-c", "kitten icat out.png"), host.lastRequest.command);
        assertFalse(host.lastRequest.focus);
        assertSame(usersShell, host.currentSession());
        assertFalse(result.getJSONObject("pane").getBoolean("focused"));
    }

    @Test public void paneOpen_withNoCommandOpensAPlainShell() throws JSONException {
        JSONObject result = dispatcher.execute("pane.open", new JSONObject());
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertTrue(host.lastRequest.command.isEmpty());
        assertTrue("focus defaults true", host.lastRequest.focus);
        assertNull(host.lastRequest.cwd);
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

    // --- where it opens ---

    private JSONObject open(Object... fields) throws JSONException {
        JSONObject arguments = new JSONObject();
        for (int i = 0; i < fields.length; i += 2) arguments.put((String) fields[i], fields[i + 1]);
        return dispatcher.execute("pane.open", arguments);
    }

    @Test public void paneOpen_takesASideAndASize() throws JSONException {
        assertTrue(open("from", usersShell.mHandle, "direction", "left", "size", "0.3").getBoolean("ok"));
        assertEquals(host.stack.get(0).id, host.lastRequest.from);
        assertEquals(PaneRequest.Side.LEFT, host.lastRequest.side);
        assertEquals(0.3f, host.lastRequest.share, 0.001f);
        assertTrue(open("direction", "down", "rows", 12).getBoolean("ok"));
        assertEquals(12, host.lastRequest.rows);
        assertTrue("a pane's number names it too", open("from", host.stack.get(0).id, "columns", "40").getBoolean("ok"));
        assertEquals(40, host.lastRequest.columns);
    }

    @Test public void paneOpen_refusesWhatItCannotPlace() throws JSONException {
        assertEquals(400, open("direction", "sideways").getInt("_statusCode"));
        assertEquals(400, open("size", 7).getInt("_statusCode"));
        assertEquals("one size", 400, open("size", 0.5, "rows", 4).getInt("_statusCode"));
        assertEquals("a width, for a pane beside", 400, open("direction", "right", "rows", 4).getInt("_statusCode"));
        assertEquals("pane_not_found", open("from", "no-such-pane").getString("error"));
        assertEquals("workspace_not_found", open("workspace", "5").getString("error"));
        assertEquals(1, host.stack.size());
    }

    @Test public void paneOpen_startsFromThePaneThatAsksEvenWhereAnotherIsInFocus() throws JSONException {
        TerminalSession asks = host.addShell("agent");
        JSONObject opened = open("caller", asks.mHandle, "focus", false);
        assertEquals(host.stack.get(1).id, host.lastRequest.from);
        assertEquals("beside it", host.stack.get(1).id, opened.getLong("windowId"));
        assertEquals(host.stack.get(2).id, opened.getLong("number"));
        assertEquals(1, opened.getInt("workspace"));
    }

    @Test public void paneOpen_whatHasNoPaneKeepsItsPanesInOneWorkspace() throws JSONException {
        assertEquals("a new one the first time", 2, open("caller", "assistant-7", "focus", false).getInt("workspace"));
        assertTrue(host.lastRequest.newWorkspace);
        assertEquals("then the same", 2, open("caller", "assistant-7", "focus", false).getInt("workspace"));
        assertFalse(host.lastRequest.newWorkspace);
        assertEquals("another chat has its own", 3, open("caller", "assistant-8").getInt("workspace"));
        assertEquals("one it names wins", 1, open("caller", "assistant-7", "workspace", 1).getInt("workspace"));
        host.stack.removeIf(entry -> entry.workspace != 3);
        assertEquals("none of its panes is left", 4, open("caller", "assistant-7").getInt("workspace"));
    }

    @Test public void paneOpen_takesNobodyToWhatAProgramWithoutAPaneOpens() throws JSONException {
        TerminalSession pane = host.addShell("agent");
        open("caller", pane.mHandle);
        assertTrue(host.lastRequest.focus);
        open("caller", "assistant-7");
        assertFalse(host.lastRequest.focus);
        open("caller", "assistant-7", "focus", true);
        assertTrue("it says so", host.lastRequest.focus);
        // The Assistant's own terminal: a shell no pane shows, which speaks for its chat.
        AgentPaneRegistry.getInstance().note("assistant-7", "its-own-shell");
        int workspace = open("caller", "its-own-shell").getInt("workspace");
        assertFalse(host.lastRequest.focus);
        assertEquals("the chat's own", workspace, open("caller", "assistant-7").getInt("workspace"));
        assertFalse(host.lastRequest.newWorkspace);
        // A shell in tmux still names the pane tmux was started in, which has closed.
        open("caller", "0b0f3c52-7d0e-4a53-9f0a-2f6f3a1c9d11");
        assertTrue(host.lastRequest.focus);
        assertFalse(host.lastRequest.newWorkspace);
    }

    @Test public void paneOpen_joinsTheWorkspaceTheAssistantMade() throws JSONException {
        TerminalSession placed = host.addShell("server");
        host.workspaces.add("work");
        host.stack.get(1).workspace = 2;
        AgentPaneRegistry.getInstance().note("assistant-7", placed.mHandle);
        assertEquals(2, open("caller", "assistant-7").getInt("workspace"));
        assertFalse("noted, not opened here: it may not be typed into", AgentPaneRegistry.getInstance().isOwned(placed.mHandle));
    }

    @Test public void paneOpen_makesAWorkspaceItIsGivenANameFor() throws JSONException {
        JSONObject opened = open("workspace", "notes");
        assertEquals(2, opened.getInt("workspace"));
        assertEquals("notes", opened.getString("workspaceName"));
        assertEquals("then it is there", 2, open("workspace", "Notes").getInt("workspace"));
        assertTrue(open("workspace", "new").isNull("workspaceName"));
        assertEquals(3, host.workspaces.size());
    }

    @Test public void keepSaysWhetherAShellStays() throws JSONException {
        open("command", "ls");
        assertTrue("a pane keeps its shell", host.lastRequest.stays);
        open("command", "ls", "keep", false);
        assertFalse(host.lastRequest.stays);
        dispatcher.execute("window.open", new JSONObject().put("command", "ls"));
        assertFalse("a window closes with its command", host.lastRequest.stays);
        dispatcher.execute("window.open", new JSONObject().put("command", "ls").put("keep", true));
        assertTrue(host.lastRequest.stays);
    }

    // --- window.open ---

    @Test public void windowOpen_answersTheStacksIdsAndOwnsItsShell() throws JSONException {
        JSONObject result = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("make").put("test"))
            .put("title", "build").put("cwd", "/data/proj").put("tag", "codex"));
        assertTrue(result.toString(), result.getBoolean("ok"));

        String id = result.getString("id");
        assertEquals("answered as pane.open answers", id, result.getJSONObject("pane").getString("id"));
        assertEquals("the stack's id of its window", host.stack.get(1).id, result.getLong("windowId"));
        assertEquals(id, host.stack.get(1).shell.mHandle);
        assertEquals(Arrays.asList("make", "test"), host.lastRequest.command);
        assertEquals("build", host.lastRequest.title);
        assertEquals("/data/proj", host.lastRequest.cwd);
        assertTrue("focus defaults true", host.lastRequest.focus);
        assertTrue(AgentPaneRegistry.getInstance().isOwned(id));
        assertEquals("codex", AgentPaneRegistry.getInstance().get(id).tag);
    }

    @Test public void windowOpen_acceptsACommandLineAndNoFocus() throws JSONException {
        JSONObject line = dispatcher.execute("window.open", new JSONObject()
            .put("command", "kitten icat out.png"));
        assertTrue(line.toString(), line.getBoolean("ok"));
        assertEquals(Arrays.asList("sh", "-c", "kitten icat out.png"), host.lastRequest.command);
        assertTrue(host.lastRequest.focus);

        JSONObject quiet = dispatcher.execute("window.open", new JSONObject()
            .put("command", new JSONArray().put("sleep").put("1")).put("focus", false));
        assertTrue(quiet.toString(), quiet.getBoolean("ok"));
        assertFalse(host.lastRequest.focus);
    }

    @Test public void windowOpen_refusesABadCommandAndOpensAShellWithoutOne() throws JSONException {
        for (JSONObject arguments : new JSONObject[] {
                new JSONObject().put("command", 42),
                new JSONObject().put("command", new JSONArray().put("ok").put(7))}) {
            JSONObject result = dispatcher.execute("window.open", arguments);
            assertEquals(arguments.toString(), 400, result.getInt("_statusCode"));
            assertEquals(arguments.toString(), "bad_request", result.getString("error"));
        }
        assertEquals(1, host.stack.size());
        assertTrue(dispatcher.execute("window.open", new JSONObject()).getBoolean("ok"));
        assertTrue("a shell, which stays", host.lastRequest.command.isEmpty() && host.lastRequest.stays);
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
