package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * window.select, window.rename, session.rename and session.rename_at_index under Trmx: there is no
 * row of windows or sessions to act on, so each answers the same constant refusal after checking
 * its arguments (a missing 'index' or 'name' is still a 400).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherRenameRefusalsTest {

    private final TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
    private FakeTerminalHost host;

    @Before public void attach() throws java.io.IOException {
        host = new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
        host.windowCount = 3;
        dispatcher.attach(host);
    }

    @After public void detach() {
        dispatcher.detach(host);
    }

    @Test public void windowSelectNeedsAnIndexAndThenFindsNoWindow() throws Exception {
        assertEquals(400, dispatcher.execute("window.select", new JSONObject()).getInt("_statusCode"));
        JSONObject missing = dispatcher.execute("window.select", new JSONObject().put("index", 7));
        assertEquals(400, missing.getInt("_statusCode"));
        assertTrue(missing.getString("message").contains("No window at index 7"));
        assertTrue(missing.getString("message").contains("3"));
    }

    @Test public void windowRenameTakesAnEmptyNameButNotAnAbsentOne() throws Exception {
        assertEquals(400, dispatcher.execute("window.rename", new JSONObject()).getInt("_statusCode"));
        for (String name : new String[] {"", "logs"}) {
            JSONObject refused = dispatcher.execute("window.rename", new JSONObject().put("name", name));
            assertEquals(409, refused.getInt("_statusCode"));
            assertEquals("no_window", refused.getString("error"));
        }
    }

    @Test public void sessionRenameTakesAnEmptyNameButNotAnAbsentOne() throws Exception {
        assertEquals(400, dispatcher.execute("session.rename", new JSONObject()).getInt("_statusCode"));
        for (String name : new String[] {"", "x"}) {
            JSONObject refused = dispatcher.execute("session.rename", new JSONObject().put("name", name));
            assertEquals(409, refused.getInt("_statusCode"));
            assertEquals("no_session", refused.getString("error"));
        }
    }

    @Test public void sessionRenameAtIndexNeedsBothAnIndexAndAName() throws Exception {
        assertEquals(400, dispatcher.execute("session.rename_at_index",
            new JSONObject().put("name", "a")).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("session.rename_at_index",
            new JSONObject().put("index", 0)).getInt("_statusCode"));
        JSONObject missing = dispatcher.execute("session.rename_at_index",
            new JSONObject().put("index", 9).put("name", "x"));
        assertEquals(400, missing.getInt("_statusCode"));
        assertTrue(missing.getString("message").contains("No session at index 9"));
    }

    @Test public void compatibilityModeRefusesTheRenames() throws Exception {
        host.splitPanesEnabled = false;
        for (String tool : new String[] {"window.select", "window.rename", "session.rename"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject().put("index", 0).put("name", "x"));
            assertEquals(tool, "splits_disabled", result.getString("error"));
        }
    }
}
