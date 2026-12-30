package com.termux.launcherctl;

import org.json.JSONObject;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class LauncherCtlApiServerPaneRoutesTest {

    @Test
    public void paneRoutes_mapToTheirActions() {
        assertEquals("pane.list", PaneRoutes.toolFor("GET", "/v1/panes"));
        assertEquals("pane.open", PaneRoutes.toolFor("POST", "/v1/panes"));
        assertNull(PaneRoutes.toolFor("DELETE", "/v1/panes"));
        assertEquals("pane.focus", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/focus"));
        assertEquals("pane.close", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/close"));
        assertEquals("pane.write", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/write"));
        assertEquals("pane.read", PaneRoutes.toolFor("GET", "/v1/panes/abc-1/text"));
        assertEquals("agent.status", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/agent"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/panes/abc-1/agent"));
        assertEquals("agent.session", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/agent-session"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/panes/abc-1/agent-session"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/panes/abc-1/write"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/panes/abc-1/kill"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/panes//focus"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/panes/abc-1"));
        assertEquals("abc-1", PaneRoutes.idFrom("/v1/panes/abc-1/text"));
        assertNull(PaneRoutes.idFrom("/v1/panes"));
        assertEquals("pane.set_size", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/resize"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/panes/abc-1/resize"));
        assertEquals("pane.text_field", PaneRoutes.toolFor("POST", "/v1/panes/abc-1/text-field"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/panes/abc-1/text-field"));
        assertEquals("POST:/v1/panes/*/text-field",
            PaneRoutes.rateLimitKey("POST", "/v1/panes/abc-1/text-field"));
    }

    /** GET /v1/panes/{id} is the pane itself; wait has no dispatcher tool, the server holds it. */
    @Test
    public void paneInfoAndWaitRoutes() {
        assertEquals("pane.info", PaneRoutes.toolFor("GET", "/v1/panes/abc-1"));
        assertNull(PaneRoutes.toolFor("DELETE", "/v1/panes/abc-1"));
        assertEquals("abc-1", PaneRoutes.idFrom("/v1/panes/abc-1"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/windows/3"));

        assertTrue(PaneRoutes.isWait("POST", "/v1/panes/abc-1/wait"));
        assertFalse(PaneRoutes.isWait("GET", "/v1/panes/abc-1/wait"));
        assertFalse(PaneRoutes.isWait("POST", "/v1/panes//wait"));
        assertFalse(PaneRoutes.isWait("POST", "/v1/windows/3/wait"));
        assertFalse(PaneRoutes.isWait("POST", "/v1/panes/abc-1/text"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/panes/abc-1/wait"));
        assertEquals("abc-1", PaneRoutes.idFrom("/v1/panes/abc-1/wait"));
    }

    /** Pane info buckets like the list, a wait like a read; each across every id. */
    @Test
    public void paneInfoAndWait_haveTheirOwnRateLimiters() throws Exception {
        LauncherCtlApiServer server = LauncherCtlApiServer.getInstance();
        Method init = LauncherCtlApiServer.class.getDeclaredMethod("initializeRateLimiters");
        init.setAccessible(true);
        init.invoke(server);
        Field field = LauncherCtlApiServer.class.getDeclaredField("rateLimiters");
        field.setAccessible(true);
        Map<?, ?> limiters = (Map<?, ?>) field.get(server);
        assertEquals("GET:/v1/panes/*", PaneRoutes.rateLimitKey("GET", "/v1/panes/abc"));
        assertEquals("POST:/v1/panes/*/wait", PaneRoutes.rateLimitKey("POST", "/v1/panes/abc/wait"));
        assertEquals("GET:/v1/panes/*/text", PaneRoutes.rateLimitKey("GET", "/v1/panes/a/text"));
        assertEquals("POST:/v1/windows/*", PaneRoutes.rateLimitKey("POST", "/v1/windows/3"));
        for (String key : new String[]{"GET:/v1/panes/*", "POST:/v1/panes/*/wait"}) {
            assertTrue(key, limiters.containsKey(key));
        }
    }

    @Test
    public void workspaceRoutes_mapToTheirActionsByNumberOrName() {
        assertEquals("workspace.stack", PaneRoutes.toolFor("GET", "/v1/workspaces"));
        assertEquals("workspace.focus", PaneRoutes.toolFor("POST", "/v1/workspaces/2/focus"));
        assertEquals("workspace.name", PaneRoutes.toolFor("POST", "/v1/workspaces/my%20notes/name"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/workspaces"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/workspaces/2/close"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/workspaces/2/focus/x"));
        assertEquals("my notes/2 é", PaneRoutes.idFrom("/v1/workspaces/my%20notes%2F2%20%C3%A9/focus"));
        assertEquals("not an escape", "50%", PaneRoutes.idFrom("/v1/workspaces/50%/focus"));
        assertEquals("POST:/v1/workspaces/*/focus", PaneRoutes.rateLimitKey("POST", "/v1/workspaces/my%20notes/focus"));
        assertTrue(PaneRoutes.handles("/v1/workspaces/2/focus") && PaneRoutes.handles("/v1/panes"));
        assertFalse(PaneRoutes.handles("/v1/panesx") || PaneRoutes.handles("/v1/apps"));
    }

    @Test
    public void whatIsAskedForAsTextIsAnsweredAsText() throws Exception {
        Map<String, String> none = java.util.Collections.emptyMap();
        Map<String, String> text = java.util.Collections.singletonMap("format", "text");
        JSONObject opened = new JSONObject().put("ok", true).put("id", "p-1").put("windowId", 7);
        assertEquals("p-1\n", PaneRoutes.textAnswer("POST", "/v1/panes", none, "{\"focus\":false,\"print\":\"id\"}", opened));
        assertEquals("p-1\n", PaneRoutes.textAnswer("POST", "/v1/windows", none, "{\"print\":\"id\"}", opened));
        assertNull(PaneRoutes.textAnswer("POST", "/v1/panes", none, "{\"print\":true}", opened));
        assertNull(PaneRoutes.textAnswer("POST", "/v1/panes", none, null, opened));
        assertNull("focus prints JSON", PaneRoutes.textAnswer("POST", "/v1/panes/p-1/focus", none, "{\"print\":\"id\"}", opened));
        assertNull("a refusal is JSON", PaneRoutes.textAnswer("POST", "/v1/panes", none, "{\"print\":\"id\"}",
            new JSONObject().put("ok", false).put("error", "pane_open_failed")));

        JSONObject read = new JSONObject().put("ok", true).put("text", "a\nb");
        assertEquals("a\nb\n", PaneRoutes.textAnswer("GET", "/v1/panes/p-1/text", text, null, read));
        assertNull(PaneRoutes.textAnswer("GET", "/v1/panes/p-1/text", none, null, read));

        JSONObject all = new JSONObject().put("ok", true).put("workspaces", new org.json.JSONArray()
            .put(new JSONObject().put("number", 1).put("name", JSONObject.NULL).put("current", true).put("windows", 1).put("panes", 2))
            .put(new JSONObject().put("number", 2).put("name", "my\tnotes").put("current", false).put("windows", 3).put("panes", 3)));
        assertEquals("1\t\t1\t2\tcurrent\n2\tmy notes\t3\t3\n", PaneRoutes.textAnswer("GET", "/v1/workspaces", text, null, all));
    }

    /** The launcher's routes refuse in a few words; only the model routes carry OpenAI's and tai's fields. */
    @Test
    public void aRefusalSaysItsCodeAndMessageAndWhatTheRouteAdds() throws Exception {
        JSONObject refusal = PaneRoutes.refusal(new JSONObject().put("ok", false).put("error", "ambiguous")
            .put("message", "Several apps match").put("candidates", new org.json.JSONArray().put("a"))
            .put("error_code", "ambiguous").put("tai", new JSONObject()).put("_statusCode", 409));
        assertFalse(refusal.getBoolean("ok"));
        assertEquals("ambiguous", refusal.getString("code"));
        assertEquals("Several apps match", refusal.getString("message"));
        assertEquals("ambiguous", refusal.getJSONObject("error").getString("code"));
        assertEquals("Several apps match", refusal.getJSONObject("error").getString("message"));
        assertEquals("a", refusal.getJSONArray("candidates").getString(0));
        assertFalse(refusal.has("tai") || refusal.has("error_code"));
        JSONObject nested = PaneRoutes.refusal(new JSONObject().put("error",
            new JSONObject().put("code", "bad").put("message", "why")));
        assertEquals("bad", nested.getString("code"));
        assertEquals("why", nested.getString("message"));
    }

    @Test
    public void windowRoutes_mapToTheirActions() {
        assertEquals("window.focus", PaneRoutes.toolFor("POST", "/v1/windows/3/focus"));
        assertEquals("window.close_by_id", PaneRoutes.toolFor("POST", "/v1/windows/3/close"));
        assertNull(PaneRoutes.toolFor("GET", "/v1/windows/3/focus"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/windows/3/kill"));
        assertNull(PaneRoutes.toolFor("POST", "/v1/windows//focus"));
        assertEquals("window.open", PaneRoutes.toolFor("POST", "/v1/windows"));
        assertEquals("the windows are listed with their panes", "pane.list", PaneRoutes.toolFor("GET", "/v1/windows"));
        assertEquals("3", PaneRoutes.idFrom("/v1/windows/3/close"));
    }

    /** Resize buckets like focus, window focus/close like pane focus/close; one bucket per action. */
    @Test
    public void resizeAndWindowRoutes_haveTheirOwnRateLimiters() throws Exception {
        LauncherCtlApiServer server = LauncherCtlApiServer.getInstance();
        Method init = LauncherCtlApiServer.class.getDeclaredMethod("initializeRateLimiters");
        init.setAccessible(true);
        init.invoke(server);
        Field field = LauncherCtlApiServer.class.getDeclaredField("rateLimiters");
        field.setAccessible(true);
        Map<?, ?> limiters = (Map<?, ?>) field.get(server);
        assertEquals("POST:/v1/panes/*/resize", PaneRoutes.rateLimitKey("POST", "/v1/panes/abc/resize"));
        assertEquals("POST:/v1/windows/*/focus", PaneRoutes.rateLimitKey("POST", "/v1/windows/7/focus"));
        assertEquals("POST:/v1/windows/*/close", PaneRoutes.rateLimitKey("POST", "/v1/windows/7/close"));
        for (String key : new String[]{"POST:/v1/panes/*/resize", "POST:/v1/windows/*/focus",
                "POST:/v1/windows/*/close"}) {
            assertTrue(key, limiters.containsKey(key));
        }
    }

    @Test
    public void keyboardRoutes_mapToTheirActions() {
        assertEquals("keyboard.show", LauncherCtlApiServer.keyboardToolFor("POST", "/v1/keyboard/show"));
        assertEquals("keyboard.hide", LauncherCtlApiServer.keyboardToolFor("POST", "/v1/keyboard/hide"));
        assertNull(LauncherCtlApiServer.keyboardToolFor("GET", "/v1/keyboard/show"));
        assertNull(LauncherCtlApiServer.keyboardToolFor("POST", "/v1/keyboard/toggle"));
        assertNull(LauncherCtlApiServer.keyboardToolFor("POST", "/v1/keyboard/"));
    }

    @Test
    public void signalRoutes_mapToTheirActions() {
        assertEquals("shell.notify", LauncherCtlApiServer.signalToolFor("POST", "/v1/notify"));
        assertEquals("shell.progress", LauncherCtlApiServer.signalToolFor("POST", "/v1/progress"));
        assertEquals("clipboard.write", LauncherCtlApiServer.signalToolFor("POST", "/v1/clipboard"));
        assertEquals("clipboard.read", LauncherCtlApiServer.signalToolFor("GET", "/v1/clipboard"));
        assertNull(LauncherCtlApiServer.signalToolFor("GET", "/v1/notify"));
        assertNull(LauncherCtlApiServer.signalToolFor("DELETE", "/v1/clipboard"));
        assertNull(LauncherCtlApiServer.signalToolFor("POST", "/v1/notify/"));
        assertNull(LauncherCtlApiServer.signalToolFor("POST", "/v1/panes"));
    }

    /** Each signal route has its own bucket, so a chatty progress loop cannot starve a notification. */
    @Test
    public void signalRoutes_haveTheirOwnRateLimiters() throws Exception {
        LauncherCtlApiServer server = LauncherCtlApiServer.getInstance();
        Method init = LauncherCtlApiServer.class.getDeclaredMethod("initializeRateLimiters");
        init.setAccessible(true);
        init.invoke(server);
        Field field = LauncherCtlApiServer.class.getDeclaredField("rateLimiters");
        field.setAccessible(true);
        Map<?, ?> limiters = (Map<?, ?>) field.get(server);
        for (String key : new String[]{"POST:/v1/notify", "POST:/v1/progress", "POST:/v1/clipboard", "GET:/v1/clipboard"}) {
            assertTrue(key, limiters.containsKey(key));
            assertEquals(key, key, PaneRoutes.rateLimitKey(key.substring(0, key.indexOf(':')), key.substring(key.indexOf(':') + 1)));
        }
    }

    @Test
    public void rateLimitKey_sharesOneBucketPerPaneAction() {
        assertEquals("POST:/v1/panes/*/write", PaneRoutes.rateLimitKey("POST", "/v1/panes/abc/write"));
        assertEquals("GET:/v1/panes/*/text", PaneRoutes.rateLimitKey("GET", "/v1/panes/xyz/text"));
        assertEquals("POST:/v1/panes/*/agent", PaneRoutes.rateLimitKey("POST", "/v1/panes/abc/agent"));
        assertEquals("GET:/v1/panes", PaneRoutes.rateLimitKey("GET", "/v1/panes"));
        assertEquals("POST:/v1/apps/launch", PaneRoutes.rateLimitKey("POST", "/v1/apps/launch"));
        assertEquals("POST:/v1/windows", PaneRoutes.rateLimitKey("POST", "/v1/windows"));
    }

    /** {@code POST /v1/windows} shares the rate-limiter machinery every other protected route does. */
    @Test
    public void windowsRoute_hasItsOwnRateLimiterRegistered() throws Exception {
        LauncherCtlApiServer server = LauncherCtlApiServer.getInstance();
        Method init = LauncherCtlApiServer.class.getDeclaredMethod("initializeRateLimiters");
        init.setAccessible(true);
        init.invoke(server);
        Field field = LauncherCtlApiServer.class.getDeclaredField("rateLimiters");
        field.setAccessible(true);
        Map<?, ?> limiters = (Map<?, ?>) field.get(server);
        assertTrue(limiters.containsKey("POST:/v1/windows"));
        for (String key : new String[]{"POST:/v1/panes", "GET:/v1/panes", "GET:/v1/windows", "GET:/v1/apps", "GET:/v1/workspaces",
                "POST:/v1/workspaces/*/focus", "POST:/v1/workspaces/*/name"}) {
            assertTrue(key, limiters.containsKey(key));
        }
    }

    @Test
    public void queryParameters_decodeAndTolerateJunk() {
        Map<String, String> parameters = LauncherCtlApiServer.queryParameters("lines=40&x=a%20b&flag&&=v");
        assertEquals("40", parameters.get("lines"));
        assertEquals("a b", parameters.get("x"));
        assertEquals("", parameters.get("flag"));
        assertEquals(0, LauncherCtlApiServer.queryParameters(null).size());
        assertEquals(0, LauncherCtlApiServer.queryParameters("").size());
    }
}
