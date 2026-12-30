package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
import org.robolectric.util.ReflectionHelpers;

/**
 * The launcherctl ownership gate on pane.write, pane.read and pane.close: an agent reaches only
 * the shells it opened, never the user's own, and the answers for a missing 'text' and a shell
 * with no process stay put. Needs no pane tree: the routes find a pane by id and ask the registry.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherPaneOwnershipTest {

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

    private String openOwned() throws JSONException {
        return dispatcher.execute("pane.open", new JSONObject()).getString("id");
    }

    @Test public void writeReadClose_onlyReachOwnedPanes() throws JSONException {
        JSONObject refusedWrite = dispatcher.execute("pane.write", new JSONObject()
            .put("id", usersShell.mHandle).put("text", "rm -rf /"));
        assertEquals(403, refusedWrite.getInt("_statusCode"));
        assertEquals("not_owned", refusedWrite.getString("error"));
        assertEquals("not_owned", dispatcher.execute("pane.read",
            new JSONObject().put("id", usersShell.mHandle)).getString("error"));
        assertEquals("not_owned", dispatcher.execute("pane.close",
            new JSONObject().put("id", usersShell.mHandle)).getString("error"));
        assertTrue("the refused close left the user's shell in the stack", host.stackHolds(usersShell));
        assertFalse("the refused close never asked the user's shell to finish",
            (Boolean) ReflectionHelpers.getField(usersShell, "mFinishRequested"));

        String owned = openOwned();
        TerminalSession ownedShell = host.findPaneById(owned);
        assertNotNull(ownedShell);
        // The fake shell has no process behind it: a write must say so instead of vanishing.
        ReflectionHelpers.setField(ownedShell, "mShellPid", -1);
        JSONObject write = dispatcher.execute("pane.write", new JSONObject()
            .put("id", owned).put("text", "ls").put("enter", true));
        assertEquals("pane_not_running", write.getString("error"));
        assertEquals(409, write.getInt("_statusCode"));
        JSONObject missingText = dispatcher.execute("pane.write", new JSONObject().put("id", owned));
        assertEquals("bad_request", missingText.getString("error"));
        assertEquals(400, missingText.getInt("_statusCode"));

        JSONObject read = dispatcher.execute("pane.read", new JSONObject().put("id", owned).put("lines", 5));
        assertTrue(read.toString(), read.getBoolean("ok"));
        assertEquals("", read.getString("text"));

        JSONObject close = dispatcher.execute("pane.close", new JSONObject().put("id", owned));
        assertTrue(close.toString(), close.getBoolean("ok"));
        assertFalse(AgentPaneRegistry.getInstance().isOwned(owned));
    }

    @Test public void setSize_sizesAnyPaneAndSaysWhyItCannot() throws JSONException {
        assertEquals(404, dispatcher.execute("pane.set_size",
            new JSONObject().put("id", "nope").put("size", 0.5)).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("pane.set_size",
            new JSONObject().put("size", 0.5)).getInt("_statusCode"));
        String id = usersShell.mHandle;
        assertEquals("no size, columns or rows", 400, dispatcher.execute("pane.set_size",
            new JSONObject().put("id", id)).getInt("_statusCode"));
        assertEquals("a share outside the range", 400, dispatcher.execute("pane.set_size",
            new JSONObject().put("id", id).put("size", 7)).getInt("_statusCode"));
        assertEquals("columns that are not a count", 400, dispatcher.execute("pane.set_size",
            new JSONObject().put("id", id).put("columns", -3)).getInt("_statusCode"));
        assertTrue(host.calls.isEmpty());

        JSONObject done = dispatcher.execute("pane.set_size", new JSONObject().put("id", id).put("columns", "30"));
        assertTrue(done.toString(), done.getBoolean("ok"));
        assertEquals(id, done.getJSONObject("pane").getString("id"));
        assertEquals(java.util.Collections.singletonList("size 1 0.0 30 0"), host.calls);
        host.sized = TrmxPanes.Sized.ALONE;
        assertEquals("no_split", dispatcher.execute("pane.set_size",
            new JSONObject().put("id", id).put("size", 0.5)).getString("error"));
        host.sized = TrmxPanes.Sized.NOT_TILED;
        assertEquals("pane_not_tiled", dispatcher.execute("pane.set_size",
            new JSONObject().put("id", id).put("size", 0.5)).getString("error"));
    }

    @Test public void anUnknownIdIs404AndAMissingIdIs400BeforeOwnershipIsAsked() throws JSONException {
        for (String tool : new String[] {"pane.write", "pane.read", "pane.close"}) {
            assertEquals(tool, 404, dispatcher.execute(tool,
                new JSONObject().put("id", "nope").put("text", "x")).getInt("_statusCode"));
            assertEquals(tool, 400, dispatcher.execute(tool, new JSONObject()).getInt("_statusCode"));
        }
    }

    /**
     * The full pane API with the host stopped (alive, not visible), as it is once the user
     * switches away from the launcher: open, list, focus, write, read and close keep working, and
     * ownership still gates write, read and close exactly as it does while visible.
     */
    @Test public void fullPaneLifecycleWorksWithTheHostStoppedAndOwnershipStillApplies() throws JSONException {
        host.visible = false;

        JSONObject opened = dispatcher.execute("pane.open", new JSONObject()
            .put("command", new JSONArray().put("make")).put("tag", "claude"));
        assertTrue(opened.toString(), opened.getBoolean("ok"));
        String id = opened.getJSONObject("pane").getString("id");

        // Ownership is unaffected by visibility: the user's own shell is still off-limits.
        JSONObject refused = dispatcher.execute("pane.write", new JSONObject()
            .put("id", usersShell.mHandle).put("text", "rm -rf /"));
        assertEquals("not_owned", refused.getString("error"));

        JSONObject list = dispatcher.execute("pane.list", new JSONObject());
        assertTrue(list.toString(), list.getBoolean("ok"));
        assertEquals(id, list.getString("activePane"));

        JSONObject focus = dispatcher.execute("pane.focus", new JSONObject().put("id", usersShell.mHandle));
        assertTrue(focus.toString(), focus.getBoolean("ok"));
        assertEquals(usersShell, host.currentSession());

        JSONObject write = dispatcher.execute("pane.write", new JSONObject()
            .put("id", id).put("text", "ls").put("enter", true));
        assertTrue(write.toString(), write.getBoolean("ok"));

        JSONObject read = dispatcher.execute("pane.read", new JSONObject().put("id", id));
        assertTrue(read.toString(), read.getBoolean("ok"));

        JSONObject close = dispatcher.execute("pane.close", new JSONObject().put("id", id));
        assertTrue(close.toString(), close.getBoolean("ok"));
        assertFalse(AgentPaneRegistry.getInstance().isOwned(id));

        // No hint toast for any of the above: the host was never visible.
        assertFalse(host.called("showTerminalActionHint"));
    }

    @Test public void aDestroyedHostRefusesEveryPaneRoute() throws JSONException {
        host.visible = false;
        host.alive = false;
        for (String tool : new String[] {"pane.open", "pane.list", "pane.focus", "pane.write",
                "pane.read", "pane.close", "window.open", "window.focus", "window.close_by_id"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject().put("id", "whatever"));
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "activity_not_running", result.getString("error"));
        }
    }
}
