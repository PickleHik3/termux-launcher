package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * pane.text_field (its gates and the one-turn lower), pane.focus (its 404, 400 and 409 answers) and
 * pane.info.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherPaneFieldAndFocusTest {

    private final TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();
    private PaneRoutesHost host;
    private TerminalSession front;

    @Before public void attach() throws java.io.IOException {
        AgentPaneRegistry.getInstance().clear();
        host = new PaneRoutesHost();
        front = host.addShell("front");
        host.inAppKeyboardEnabled = true;
        host.sessionViews.put(front, new TerminalView(RuntimeEnvironment.getApplication(), null));
        dispatcher.attach(host);
    }

    @After public void detach() {
        dispatcher.detach(host);
        AgentPaneRegistry.getInstance().clear();
    }

    private JSONObject textField(String id, boolean focused) throws JSONException {
        return dispatcher.execute("pane.text_field", new JSONObject().put("id", id).put("focused", focused));
    }

    // --- pane.text_field ---

    @Test public void textField_raisesForTheFocusedVisiblePane_andLowersAfterOneTurn() throws JSONException {
        JSONObject raised = textField(front.mHandle, true);
        assertTrue(raised.toString(), raised.getBoolean("ok"));
        assertEquals("raised", raised.getString("action"));
        assertTrue(host.inAppKeyboardShown);
        assertEquals("lowered", textField(front.mHandle, false).getString("action"));
        assertTrue("one turn later", host.inAppKeyboardShown);
        ShadowLooper.idleMainLooper();
        assertFalse(host.inAppKeyboardShown);
    }

    @Test public void textField_unknownPaneIs404() throws JSONException {
        JSONObject result = textField("nope", true);
        assertEquals(404, result.getInt("_statusCode"));
        assertEquals("pane_not_found", result.getString("error"));
    }

    @Test public void textField_badBodyIs400() throws JSONException {
        JSONObject result = dispatcher.execute("pane.text_field", new JSONObject().put("id", front.mHandle));
        assertEquals(400, result.getInt("_statusCode"));
        JSONObject notBoolean = dispatcher.execute("pane.text_field",
            new JSONObject().put("id", front.mHandle).put("focused", "yes"));
        assertEquals(400, notBoolean.getInt("_statusCode"));
    }

    @Test public void textField_doesNothingForAPaneThatIsNotFocused() throws JSONException {
        TerminalSession other = host.addShell("other");
        host.sessionViews.put(other, new TerminalView(RuntimeEnvironment.getApplication(), null));
        assertSame(front, host.currentSession());
        assertEquals("none", textField(other.mHandle, true).getString("action"));
        assertFalse(host.inAppKeyboardShown);
    }

    @Test public void textField_doesNothingForAPaneThatCannotBeSeen() throws JSONException {
        host.sessionViews.get(front).setPaneHiddenBy(TerminalView.HIDDEN_BY_LINUX_WINDOW, true);
        assertEquals("none", textField(front.mHandle, true).getString("action"));
        assertFalse(host.inAppKeyboardShown);
    }

    @Test public void textField_doesNothingWithAutoKeyboardOff() throws JSONException {
        host.fieldsRaiseKeyboard = false;
        assertEquals("none", textField(front.mHandle, true).getString("action"));
        assertFalse(host.inAppKeyboardShown);
        assertEquals("none", textField(front.mHandle, false).getString("action"));
    }

    @Test public void textField_leavesAKeyboardTheUserOpenedAlone() throws JSONException {
        host.inAppKeyboardShown = true;
        assertEquals("none", textField(front.mHandle, true).getString("action"));
        assertEquals("none", textField(front.mHandle, false).getString("action"));
        ShadowLooper.idleMainLooper();
        assertTrue(host.inAppKeyboardShown);
    }

    @Test public void textField_aSessionEndingForgetsItsField() throws JSONException {
        textField(front.mHandle, true);
        dispatcher.onSessionFinished(front);
        assertEquals("none", textField(front.mHandle, false).getString("action"));
    }

    // --- pane.focus ---

    @Test public void focus_answersChangedTrueForAPaneItBroughtToFront() throws JSONException {
        TerminalSession other = host.addShell("other");
        JSONObject focus = dispatcher.execute("pane.focus", new JSONObject().put("id", other.mHandle));
        assertTrue(focus.toString(), focus.getBoolean("ok"));
        assertTrue(focus.getBoolean("changed"));
        assertSame(other, host.currentSession());
        assertTrue(focus.getJSONObject("pane").getBoolean("focused"));
        assertFalse("the stack focuses its own pane; the old route refuses one", host.called("activateSessionInPanes"));
    }

    @Test public void focus_onTheFocusedPaneIsOkWithChangedFalse() throws JSONException {
        JSONObject focus = dispatcher.execute("pane.focus", new JSONObject().put("id", front.mHandle));
        assertTrue(focus.toString(), focus.getBoolean("ok"));
        assertFalse(focus.getBoolean("changed"));
    }

    @Test public void focus_onAPaneNoWindowShowsIs409() throws JSONException {
        // A Terminal widget's or a scratchpad's shell: found by id, in no window.
        TerminalSession other = PaneRoutesHost.newShell();
        host.shells.put(other.mHandle, other);
        host.focusChanges = false;
        JSONObject focus = dispatcher.execute("pane.focus", new JSONObject().put("id", other.mHandle));
        assertEquals(409, focus.getInt("_statusCode"));
        assertEquals("pane_not_shown", focus.getString("error"));
    }

    @Test public void info_reportsAPaneBehindTheOneInFront() throws JSONException {
        TerminalSession other = host.addShell("other");
        JSONObject info = dispatcher.execute("pane.info", new JSONObject().put("id", other.mHandle));
        assertTrue(info.toString(), info.getBoolean("ok"));
        assertEquals(other.mHandle, info.getJSONObject("pane").getString("id"));
        assertEquals(2, info.getJSONObject("pane").getLong("window"));
        assertFalse(info.getJSONObject("pane").getBoolean("focused"));
    }

    @Test public void focus_unknownIdIs404AndMissingIdIs400() throws JSONException {
        assertEquals(404, dispatcher.execute("pane.focus", new JSONObject().put("id", "nope")).getInt("_statusCode"));
        assertEquals(400 , dispatcher.execute("pane.focus", new JSONObject()).getInt("_statusCode"));
    }
}
