package com.termux.app.terminal;

import android.app.Application;
import android.os.Build;
import android.view.KeyEvent;
import android.widget.LinearLayout;

import com.termux.app.place.PlaceLayout.KeyboardForm;
import com.termux.terminal.TerminalSession;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The dispatcher against a {@link FakeTerminalHost}: which arguments it accepts, which host call
 * each tool routes to, and what it reports back when it cannot act.
 *
 * <p>The tools that need a live pane controller, terminal view or package manager are exercised on
 * their refusal path — those need a real surface and belong in an instrumentation test.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TerminalActionDispatcherTest {

    private final TerminalActionDispatcher dispatcher = TerminalActionDispatcher.getInstance();

    @After
    public void detach() {
        if (attachedHost != null) dispatcher.detach(attachedHost);
        attachedHost = null;
        KeyboardHoldTracker.getInstance().clear();
    }

    private FakeTerminalHost attachedHost;

    // --- Tool table ---

    @Test
    public void handlesCoversEveryRegisteredTerminalTool() {
        String[] handled = {
            "terminal.state", "pane.split_vertical", "pane.split_horizontal", "pane.focus_direction",
            "pane.resize", "pane.kill_focused", "window.new", "window.close", "window.next",
            "window.previous", "session.new", "session.next", "session.previous", "session.close_current",
            "session.browser", "session.clone_current",
            "terminal.toggle_soft_keyboard", "terminal.toggle_toolbar", "terminal.font_size_increase",
            "terminal.font_size_decrease", "terminal.font_size_toggle_compact",
            "terminal.select_url", "terminal.share_transcript",
            "clipboard.paste", "window.select", "window.rename", "session.rename",
            "session.rename_at_index", "terminal.reset",
            "appearance.set_wallpaper", "appearance.toggle_wallpaper", "appearance.surface_editor", "appearance.glass_lab",
            "app.command_palette", "app.open_drawer", "app.open_app_drawer", "app.close_drawer", "terminal.action_sheet",
            "session.activate_by_index", "window.rename_prompt", "session.rename_prompt",
            "terminal.share_selected", "clipboard.copy_selected",
            "app.open_settings", "app.open_look_and_feel", "app.open_apps_bar",
            "workspace.save", "workspace.load", "workspace.list", "workspace.delete",
            "pane.layout", "pane.equalize", "pane.rotate", "pane.move_to_edge",
            "pane.next_layout", "pane.toggle_float",
            "keyboard.cycle_layout", "keyboard.select_layout",
            "keyboard.cycle_form", "keyboard.set_form", "keyboard.show", "keyboard.hide",
            "keyboard.clipboard", "keyboard.toggle_enabled", "voice.dictate", "minimal.toggle",
            "pane.open", "pane.list", "pane.focus", "pane.close", "pane.write", "pane.read", "pane.split",
            "window.move", "window.move_left", "window.move_right", "pane.consume", "pane.expel",
            "window.float", "window.pin", "workspace.layout.toggle"};
        for (String name : handled) {
            assertTrue(name, TerminalActionDispatcher.handles(name));
        }
    }

    @Test
    public void handlesRejectsOtherTools() {
        assertFalse(TerminalActionDispatcher.handles("apps.launch"));
        assertFalse(TerminalActionDispatcher.handles("memory.write"));
        assertFalse(TerminalActionDispatcher.handles("session.kill"));
        assertFalse(TerminalActionDispatcher.handles("appearance.reset_glass_lab_section"));
        assertFalse(TerminalActionDispatcher.handles(""));
        assertFalse(TerminalActionDispatcher.handles(null));
    }

    // --- Nothing attached ---

    @Test
    public void executeWithoutAnAttachedActivityReportsAConflict() throws Exception {
        assertFalse(dispatcher.isAttached());

        JSONObject result = dispatcher.execute("pane.split_vertical", new JSONObject());
        assertFalse(result.getBoolean("ok"));
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("activity_not_running", result.getString("error"));
        assertTrue(result.getString("message").contains("pane.split_vertical"));
    }

    @Test
    public void everyTerminalToolFailsCleanlyWhenDetached() throws Exception {
        String[] tools = {
            "terminal.state", "pane.split_vertical", "pane.split_horizontal", "pane.focus_direction",
            "pane.resize", "pane.kill_focused", "window.new", "window.close", "window.next",
            "window.previous", "session.new", "session.next", "session.previous", "session.close_current",
            "session.browser", "session.clone_current",
            "terminal.toggle_soft_keyboard", "terminal.toggle_toolbar", "terminal.font_size_increase",
            "terminal.font_size_decrease", "terminal.font_size_toggle_compact",
            "terminal.select_url", "terminal.share_transcript",
            "clipboard.paste", "window.select", "window.rename", "session.rename", "terminal.reset",
            "appearance.set_wallpaper", "appearance.toggle_wallpaper", "appearance.surface_editor", "appearance.glass_lab",
            "app.command_palette", "app.open_drawer", "app.open_app_drawer", "app.close_drawer", "terminal.action_sheet",
            "session.activate_by_index", "window.rename_prompt", "session.rename_prompt",
            "terminal.share_selected", "clipboard.copy_selected",
            "app.open_settings", "app.open_look_and_feel", "app.open_apps_bar",
            "workspace.save", "workspace.load", "workspace.list", "workspace.delete",
            "pane.layout", "pane.equalize", "pane.rotate", "pane.move_to_edge",
            "pane.next_layout", "pane.toggle_float",
            "keyboard.cycle_form", "keyboard.set_form", "keyboard.show", "keyboard.hide",
            "keyboard.clipboard", "keyboard.toggle_enabled", "voice.dictate", "minimal.toggle"};
        for (String name : tools) {
            JSONObject result = dispatcher.execute(name, new JSONObject());
            assertFalse(name, result.getBoolean("ok"));
            assertEquals(name, 409, result.getInt("_statusCode"));
        }
    }

    // --- Keyboard type and visibility ---

    @Test
    public void cycleFormWalksTheRingAndReportsWhereItCameFrom() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;

        JSONObject forward = dispatcher.execute("keyboard.cycle_form", new JSONObject());
        assertTrue(forward.getBoolean("ok"));
        assertEquals("floating", forward.getString("form"));
        assertEquals("docked", forward.getString("previousForm"));
        assertEquals(KeyboardForm.FLOATING, host.keyboardForm);

        assertEquals("split",
            dispatcher.execute("keyboard.cycle_form", new JSONObject()).getString("form"));
        assertEquals("docked",
            dispatcher.execute("keyboard.cycle_form", new JSONObject()).getString("form"));
    }

    @Test
    public void cycleFormGoesBackwardOnRequestAndRefusesAnythingElse() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;

        JSONObject backward = dispatcher.execute("keyboard.cycle_form",
            new JSONObject().put("direction", "backward"));
        assertEquals("split", backward.getString("form"));
        assertEquals(KeyboardForm.SPLIT, host.keyboardForm);

        JSONObject bad = dispatcher.execute("keyboard.cycle_form",
            new JSONObject().put("direction", "sideways"));
        assertFalse(bad.getBoolean("ok"));
        assertEquals(400, bad.getInt("_statusCode"));
        // The refused call left the type where it was.
        assertEquals(KeyboardForm.SPLIT, host.keyboardForm);
    }

    @Test
    public void setFormTakesTheThreeTypesAndNothingElse() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;

        for (String form : new String[]{"docked", "floating", "split"}) {
            JSONObject result = dispatcher.execute("keyboard.set_form",
                new JSONObject().put("form", form));
            assertTrue(form, result.getBoolean("ok"));
            assertEquals(form, form, result.getString("form"));
        }

        JSONObject missing = dispatcher.execute("keyboard.set_form", new JSONObject());
        assertEquals(400, missing.getInt("_statusCode"));
        JSONObject unknown = dispatcher.execute("keyboard.set_form",
            new JSONObject().put("form", "tiny"));
        assertEquals(400, unknown.getInt("_statusCode"));
        assertEquals("bad_request", unknown.getString("error"));
    }

    @Test
    public void theFormToolsNeedTheInAppKeyboard() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = false;

        for (String tool : new String[]{"keyboard.cycle_form", "keyboard.show", "keyboard.hide"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertFalse(tool, result.getBoolean("ok"));
            assertEquals(tool, 409, result.getInt("_statusCode"));
        }
        JSONObject set = dispatcher.execute("keyboard.set_form",
            new JSONObject().put("form", "floating"));
        assertEquals(409, set.getInt("_statusCode"));
        assertEquals(KeyboardForm.DOCKED, host.keyboardForm);
    }

    @Test
    public void aFormThatCannotBeStoredIsAnErrorRatherThanASilentNoop() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        host.keyboardFormWritable = false;

        JSONObject result = dispatcher.execute("keyboard.set_form",
            new JSONObject().put("form", "split"));
        assertFalse(result.getBoolean("ok"));
        assertEquals(503, result.getInt("_statusCode"));
    }

    @Test
    public void showAndHideCarryTheirSourceThroughToTheKeyboard() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;

        JSONObject shown = dispatcher.execute("keyboard.show", new JSONObject());
        assertTrue(shown.getBoolean("ok"));
        assertEquals("manual", shown.getString("source"));
        assertTrue(shown.getBoolean("keyboardShown"));
        assertTrue(host.inAppKeyboardShown);
        assertTrue(host.calls.contains("showInAppKeyboard:manual"));

        JSONObject hidden = dispatcher.execute("keyboard.hide",
            new JSONObject().put("source", "focus"));
        assertTrue(hidden.getBoolean("ok"));
        assertEquals("focus", hidden.getString("source"));
        assertFalse(hidden.getBoolean("keyboardShown"));
        assertFalse(host.inAppKeyboardShown);
        assertTrue(host.calls.contains("hideInAppKeyboard:focus"));
    }

    @Test
    public void hideWithHoldRecordsTheCallingSessionAndShowAlwaysReleasesIt() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        TerminalSession session = session();
        host.currentSession = session;

        JSONObject hidden = dispatcher.execute("keyboard.hide", new JSONObject().put("hold", true));
        assertTrue(hidden.getBoolean("ok"));
        assertTrue(hidden.getBoolean("held"));
        assertTrue(KeyboardHoldTracker.getInstance().isHeldBy(session.mHandle));

        JSONObject shown = dispatcher.execute("keyboard.show", new JSONObject());
        assertTrue(shown.getBoolean("ok"));
        assertFalse("show always releases a hold, whoever calls it", shown.getBoolean("held"));
        assertFalse(KeyboardHoldTracker.getInstance().isHeld());
    }

    @Test
    public void aPlainHideWithoutHoldRecordsNoHold() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        host.currentSession = session();

        JSONObject hidden = dispatcher.execute("keyboard.hide", new JSONObject());

        assertTrue(hidden.getBoolean("ok"));
        assertFalse(hidden.getBoolean("held"));
        assertFalse(KeyboardHoldTracker.getInstance().isHeld());
    }

    @Test
    public void aSessionThatWasHoldingTheKeyboardDownShowsItAgainWhenItFinishes() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        TerminalSession session = session();
        host.currentSession = session;
        dispatcher.execute("keyboard.hide", new JSONObject().put("hold", true));
        assertFalse(host.inAppKeyboardShown);

        dispatcher.onSessionFinished(session);

        assertTrue("nobody else was ever going to show it again", host.inAppKeyboardShown);
        assertTrue(host.calls.contains("showInAppKeyboard:focus"));
        assertFalse(KeyboardHoldTracker.getInstance().isHeld());
    }

    @Test
    public void anUnrelatedSessionFinishingLeavesAnotherSessionsHoldAlone() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        TerminalSession holder = session();
        host.currentSession = holder;
        dispatcher.execute("keyboard.hide", new JSONObject().put("hold", true));

        dispatcher.onSessionFinished(session());

        assertFalse("only the holding session's own end restores the keyboard",
            host.inAppKeyboardShown);
        assertTrue(KeyboardHoldTracker.getInstance().isHeldBy(holder.mHandle));
    }

    /**
     * The Display place typed into with the phone's own keyboard has a keyboard to show even
     * where the launcher's own is switched off, so the 409 above is not the answer there.
     */
    @Test
    public void showAndHideAnswerOnTheDisplayPlaceWithoutTheInAppKeyboard() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = false;
        host.displayTakesSystemKeyboard = true;

        JSONObject shown = dispatcher.execute("keyboard.show", new JSONObject());
        assertTrue(shown.getBoolean("ok"));
        assertTrue(shown.getBoolean("keyboardShown"));
        assertTrue(host.calls.contains("showInAppKeyboard:manual"));

        JSONObject hidden = dispatcher.execute("keyboard.hide", new JSONObject());
        assertTrue(hidden.getBoolean("ok"));
        assertFalse(hidden.getBoolean("keyboardShown"));
        assertTrue(host.calls.contains("hideInAppKeyboard:manual"));
    }

    /** The form tools are the in-app keyboard's own and stay refused there. */
    @Test
    public void theFormToolsStayRefusedOnTheDisplayPlace() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = false;
        host.displayTakesSystemKeyboard = true;

        JSONObject cycled = dispatcher.execute("keyboard.cycle_form", new JSONObject());
        assertEquals(409, cycled.getInt("_statusCode"));
        JSONObject set = dispatcher.execute("keyboard.set_form",
            new JSONObject().put("form", "floating"));
        assertEquals(409, set.getInt("_statusCode"));
    }

    @Test
    public void anUnknownSourceIsRefused() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;

        JSONObject result = dispatcher.execute("keyboard.show",
            new JSONObject().put("source", "telepathy"));
        assertFalse(result.getBoolean("ok"));
        assertEquals(400, result.getInt("_statusCode"));
        assertFalse(host.inAppKeyboardShown);
    }

    /**
     * Neither show nor hide is background-safe: putting a keyboard on a screen nobody is looking
     * at is exactly the hidden-UI work the visibility gate exists to refuse.
     */
    @Test
    public void showAndHideRefuseAStoppedActivity() throws Exception {
        FakeTerminalHost host = attach();
        host.inAppKeyboardEnabled = true;
        host.visible = false;

        for (String tool : new String[]{"keyboard.show", "keyboard.hide", "keyboard.cycle_form",
                "keyboard.set_form"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject().put("form", "floating"));
            assertFalse(tool, result.getBoolean("ok"));
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "activity_not_running", result.getString("error"));
        }
        assertFalse(host.inAppKeyboardShown);
    }

    /** The palette marks the row for the type in use, and reads it from here. */
    @Test
    public void theDispatcherReportsTheFormAndFallsBackToDockedWhileDetached() throws Exception {
        assertEquals(KeyboardForm.DOCKED, dispatcher.keyboardForm());

        FakeTerminalHost host = attach();
        host.keyboardForm = KeyboardForm.SPLIT;
        assertEquals(KeyboardForm.SPLIT, dispatcher.keyboardForm());
    }

    @Test
    public void executeOfAnUnknownToolIsNotImplemented() throws Exception {
        JSONObject result = dispatcher.execute("pane.teleport", new JSONObject());
        assertFalse(result.getBoolean("ok"));
        assertEquals(501, result.getInt("_statusCode"));
        assertEquals("not_implemented", result.getString("error"));
    }

    @Test
    public void executeNeverThrowsForMissingArguments() throws Exception {
        // A caller that omits 'direction' must get an envelope, not an exception.
        JSONObject result = dispatcher.execute("pane.focus_direction", new JSONObject());
        assertFalse(result.getBoolean("ok"));
        assertTrue(result.has("_statusCode"));
    }

    @Test
    public void aHostThatIsFinishingCountsAsDetached() throws Exception {
        FakeTerminalHost host = attach();
        host.alive = false;

        assertFalse(dispatcher.isAttached());
        assertEquals(409, dispatcher.execute("app.open_settings", new JSONObject()).getInt("_statusCode"));
        assertFalse(host.called("openSettings"));
    }

    @Test
    public void detachIgnoresAnOlderHostThanTheOneAttached() throws Exception {
        FakeTerminalHost replaced = host();
        FakeTerminalHost current = attach();

        dispatcher.detach(replaced);
        assertTrue(dispatcher.isAttached());
        assertTrue(dispatcher.execute("app.open_settings", new JSONObject()).getBoolean("ok"));
        assertTrue(current.called("openSettings"));
    }

    // --- Stopped (alive, not visible) vs. destroyed: the real lifecycle boundary ---

    /**
     * Regression: a plain {@code onStop()} (the user switched apps; the terminal is still alive,
     * just not on screen) must not block the pane routes an agent drives through launcherctl —
     * only a destroyed/finishing Activity may.
     */
    @Test
    public void aStoppedButAliveHostStillRunsBackgroundSafePaneTools() throws Exception {
        FakeTerminalHost host = attach();
        host.visible = false;

        assertTrue(dispatcher.isAttached());
        JSONObject result = dispatcher.execute("pane.list", new JSONObject());
        assertTrue(result.toString(), result.getBoolean("ok"));
        assertEquals(0, result.getJSONArray("windows").length());
    }

    /**
     * Every other terminal tool touches on-screen chrome directly, so a stopped-but-alive host
     * must still refuse them — attachment surviving {@code onStop()} must not silently widen what
     * an agent can do while the user is elsewhere.
     */
    @Test
    public void aStoppedButAliveHostStillRefusesForegroundOnlyTools() throws Exception {
        FakeTerminalHost host = attach();
        host.visible = false;

        JSONObject result = dispatcher.execute("app.open_settings", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("activity_not_running", result.getString("error"));
        assertFalse(host.called("openSettings"));
        // No hint toast either: nothing to show while nobody is looking.
        assertFalse(host.called("showTerminalActionHint"));
    }

    /**
     * A destroyed/finishing host answers 409 for a background-safe tool exactly as it does for
     * every other one — {@code backgroundSafe} only relaxes the visibility requirement, never the
     * liveness one.
     */
    @Test
    public void aDestroyedHostRefusesBackgroundSafeToolsToo() throws Exception {
        FakeTerminalHost host = attach();
        host.visible = false;
        host.alive = false;

        JSONObject result = dispatcher.execute("pane.list", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("activity_not_running", result.getString("error"));
    }

    /** Round 3: under Terl every window is a hosted float; a tile is reported as no Float. */
    @Test
    public void aPanesRecordTakesTheTilingDesktopsWordOnFloating() throws Exception {
        FakeTerminalHost host = attach();
        com.termux.terminal.TerminalSession shell = new com.termux.terminal.TerminalSession("/bin/sh", "/",
            new String[0], new String[0], 2000, null);
        host.tilingFloats = false;
        assertFalse(TerminalActionDispatcher.paneRecord(host, shell).getBoolean("floating"));
        host.tilingFloats = true;
        assertTrue(TerminalActionDispatcher.paneRecord(host, shell).getBoolean("floating"));
    }

    /** A visible host shows its action hint exactly as before; only the stopped case suppresses it. */
    @Test
    public void aVisibleHostStillShowsItsActionHint() throws Exception {
        FakeTerminalHost host = attach();

        assertTrue(dispatcher.execute("app.open_settings", new JSONObject()).getBoolean("ok"));
        assertTrue(host.called("showTerminalActionHint"));
    }

    // --- Availability context ---

    @Test
    public void actionContextIsAllFalseWithNothingAttached() {
        assertFalse(dispatcher.actionContext().isSplitPanesEnabled());
        assertFalse(dispatcher.actionContext().hasCurrentSession());
        assertFalse(dispatcher.actionContext().hasSelectedText());
    }

    @Test
    public void actionContextReportsWhatTheHostSays() throws IOException {
        FakeTerminalHost host = attach();
        host.splitPanesEnabled = true;
        host.currentSession = session();

        assertTrue(dispatcher.actionContext().isSplitPanesEnabled());
        assertTrue(dispatcher.actionContext().hasCurrentSession());
        // No view, so no stored selection to report.
        assertFalse(dispatcher.actionContext().hasSelectedText());

        host.splitPanesEnabled = false;
        host.currentSession = null;
        assertFalse(dispatcher.actionContext().isSplitPanesEnabled());
        assertFalse(dispatcher.actionContext().hasCurrentSession());
    }

    // --- Plain routing ---

    @Test
    public void voidToolsRouteToTheirHostCall() throws Exception {
        String[][] routes = {
            {"app.open_settings", "openSettings"},
            {"app.open_look_and_feel", "openLookAndFeel"},
            {"app.open_apps_bar", "openAppsBar"},
            {"app.open_app_drawer", "openAppDrawer"},
            {"app.command_palette", "showCommandPalette"},
            {"app.page_switcher", "showPageSwitcher"},
            // The retired sessions drawer's own binding, kept pointed at its replacement.
            {"app.open_drawer", "showSessionBrowser"},
            {"appearance.set_wallpaper", "openWallpaperPicker"},
            {"appearance.surface_editor", "openSurfaceEditor"},
            {"extrakeys.edit", "showExtraKeysRowEditor"},
            {"workspace.picker", "showWorkspacePicker"},
            {"workspace.save_prompt", "promptSaveWorkspace"},
            {"session.browser", "showSessionBrowser"},
            {"session.close_current", "closeCurrentSession"},
            {"terminal.toggle_toolbar", "toggleTerminalToolbar"},
            {"window.new", "createNewWindow"},
            {"window.close", "closeCurrentWindow"},
        };
        for (String[] route : routes) {
            FakeTerminalHost host = attach();
            JSONObject result = dispatcher.execute(route[0], new JSONObject());
            assertTrue(route[0], result.getBoolean("ok"));
            assertTrue(route[0], host.called(route[1]));
            // A tool that worked always says which one it was.
            assertEquals(route[0], route[0], host.lastActionHint);
            detach();
        }
    }

    @Test
    public void aRefusedToolRaisesNoActionHint() throws Exception {
        FakeTerminalHost host = attach();
        host.splitPanesEnabled = false;

        assertFalse(dispatcher.execute("window.new", new JSONObject()).getBoolean("ok"));
        assertNull(host.lastActionHint);
    }

    /** With the tiling desktop on (#418), a tool it takes goes no further; off, nothing changes. */
    @Test
    public void aToolTheTilingDesktopTakesGoesNoFurther() throws Exception {
        FakeTerminalHost host = attach();
        host.tilingTakes = "window.new";

        assertTrue(dispatcher.execute("window.new", new JSONObject()).getBoolean("ok"));
        assertFalse(host.called("createNewWindow"));
        assertTrue(dispatcher.execute("window.next", new JSONObject()).getBoolean("ok"));
        assertEquals(Boolean.TRUE, host.lastSwitchWindowForward);
    }

    /** Float and Pin (#421) succeed only when the desktop changed something; else they say so. */
    @Test
    public void aFloatOrPinThatChangedNothingIsNotDone() throws Exception {
        FakeTerminalHost host = attach();
        host.tilingTakes = "window.float";

        assertTrue(dispatcher.execute("window.float", new JSONObject()).getBoolean("ok"));
        JSONObject pin = dispatcher.execute("window.pin", new JSONObject());
        assertFalse(pin.getBoolean("ok"));
        assertEquals(409, pin.getInt("_statusCode"));
        assertEquals("not_applicable", pin.getString("error"));
        host.tilingTakes = null;
        assertEquals(409, dispatcher.execute("window.float", new JSONObject()).getInt("_statusCode"));
    }

    /**
     * Every tool of the Terl table reaches the desktop through execute(), the one door of a
     * binding, the palette and launcherctl (#439): handles() must let each one in.
     */
    @Test
    public void everyTerlToolReachesTheDesktop() throws Exception {
        FakeTerminalHost host = attach();
        java.util.List<String> tools = new java.util.ArrayList<>(
            com.termux.launcherctl.TerlDefaultBindings.tools());
        tools.add("window.pin");
        for (String tool : tools) {
            host.tilingAlsoTakes.clear();
            host.tilingAlsoTakes.add(tool);
            assertTrue(tool, TerminalActionDispatcher.handles(tool));
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertTrue(tool + " " + result, result.getBoolean("ok"));
        }
    }

    @Test
    public void aTerlToolTheDesktopDeclinesIsRefusedNotUnhandled() throws Exception {
        attach();
        for (String tool : new String[] {"workspace.go.9", "window.send.3", "window.move_up",
                "window.move_down", "window.tab", "bar.search", "edit_mode.open", "window.fullscreen"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertFalse(tool, result.getBoolean("ok"));
            assertEquals(tool, 409, result.getInt("_statusCode"));
        }
    }

    @Test
    public void aWindowMoveOnHomeUnderTerlIsNotV1sMove() throws Exception {
        FakeTerminalHost host = attach();
        host.terlOn = true;
        JSONObject result = dispatcher.execute("window.move_left", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
    }

    @Test
    public void windowNextAndPreviousCarryTheirDirection() throws Exception {
        FakeTerminalHost host = attach();

        assertTrue(dispatcher.execute("window.next", new JSONObject()).getBoolean("ok"));
        assertEquals(Boolean.TRUE, host.lastSwitchWindowForward);
        assertTrue(dispatcher.execute("window.previous", new JSONObject()).getBoolean("ok"));
        assertEquals(Boolean.FALSE, host.lastSwitchWindowForward);
    }

    @Test
    public void sessionPanelReportsWhetherThePanelIsNowOpen() throws Exception {
        FakeTerminalHost host = attach();

        assertTrue(dispatcher.execute("session.panel", new JSONObject()).getBoolean("panelOpen"));
        assertFalse(dispatcher.execute("session.panel", new JSONObject()).getBoolean("panelOpen"));
        assertTrue(host.called("toggleSessionsPanel"));
    }

    @Test
    public void appearanceTogglesReportTheStateTheyLandedIn() throws Exception {
        FakeTerminalHost host = attach();
        host.toggleWallpaperModeResult = false;
        host.toggleCursorTrailResult = true;

        assertFalse(dispatcher.execute("appearance.toggle_wallpaper", new JSONObject())
            .getBoolean("wallpaperEnabled"));
        assertTrue(dispatcher.execute("appearance.toggle_cursor_trail", new JSONObject())
            .getBoolean("cursorTrailEnabled"));
        assertTrue(host.called("toggleWallpaperMode"));
        assertTrue(host.called("toggleCursorTrail"));
    }

    @Test
    public void keyInspectorReportsWhetherItIsNowOpen() throws Exception {
        FakeTerminalHost host = attach();
        host.keyInspectorOpen = true;

        assertTrue(dispatcher.execute("app.key_inspector", new JSONObject())
            .getBoolean("keyInspectorOpen"));
        assertTrue(host.called("toggleKeyInspector"));
    }

    // --- Splits ---

    @Test
    public void splitToolsMapToTheirLayoutOrientation() throws Exception {
        FakeTerminalHost host = attach();

        JSONObject vertical = dispatcher.execute("pane.split_vertical", new JSONObject());
        assertEquals("vertical", vertical.getString("split"));
        assertEquals(Integer.valueOf(LinearLayout.HORIZONTAL), host.lastSplitOrientation);

        JSONObject horizontal = dispatcher.execute("pane.split_horizontal", new JSONObject());
        assertEquals("horizontal", horizontal.getString("split"));
        assertEquals(Integer.valueOf(LinearLayout.VERTICAL), host.lastSplitOrientation);
    }

    @Test
    public void everySplitOnlyToolRefusesWhileSplitsAreOff() throws Exception {
        FakeTerminalHost host = attach();
        host.splitPanesEnabled = false;
        // pane.resize is left out: it validates its direction before the splits check, and has a
        // test of its own for that order.
        String[] tools = {"pane.split_vertical", "pane.split_horizontal",
            "pane.layout", "pane.next_layout", "pane.equalize", "pane.rotate", "pane.move_to_edge",
            "pane.toggle_float", "terminal.toggle_scratchpad", "window.new", "window.close",
            "window.select", "window.rename", "session.rename", "window.rename_prompt",
            "session.rename_prompt", "workspace.picker", "workspace.save_prompt"};

        for (String tool : tools) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertFalse(tool, result.getBoolean("ok"));
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "splits_disabled", result.getString("error"));
        }
        assertTrue(host.calls.isEmpty());
    }

    @Test
    public void focusDirectionMapsEveryDirectionToItsKeyCode() throws Exception {
        FakeTerminalHost host = attach();
        int[][] cases = {
            {KeyEvent.KEYCODE_DPAD_LEFT, 0}, {KeyEvent.KEYCODE_DPAD_RIGHT, 1},
            {KeyEvent.KEYCODE_DPAD_UP, 2}, {KeyEvent.KEYCODE_DPAD_DOWN, 3}};
        String[] names = {"left", "right", "up", "down"};

        for (int i = 0; i < names.length; i++) {
            JSONObject result = dispatcher.execute("pane.focus_direction",
                new JSONObject().put("direction", names[i].toUpperCase()));
            assertTrue(names[i], result.getBoolean("handled"));
            assertEquals(names[i], Integer.valueOf(cases[i][0]), host.lastFocusKeyCode);
        }
    }

    @Test
    public void focusDirectionReportsWhatTheHostDidWithIt() throws Exception {
        FakeTerminalHost host = attach();
        host.focusPaneDirectionResult = false;

        JSONObject result = dispatcher.execute("pane.focus_direction",
            new JSONObject().put("direction", "left"));
        assertTrue(result.getBoolean("ok"));
        assertFalse(result.getBoolean("handled"));
    }

    @Test
    public void aMissingOrUnknownDirectionIsABadRequest() throws Exception {
        attach();
        for (JSONObject arguments : new JSONObject[]{new JSONObject(),
                new JSONObject().put("direction", "sideways")}) {
            for (String tool : new String[]{"pane.focus_direction", "pane.resize"}) {
                JSONObject result = dispatcher.execute(tool, arguments);
                assertFalse(tool, result.getBoolean("ok"));
                assertEquals(tool, 400, result.getInt("_statusCode"));
                assertEquals(tool, "bad_request", result.getString("error"));
            }
        }
    }

    @Test
    public void resizeIsCheckedForSplitsOnlyAfterItsDirection() throws Exception {
        FakeTerminalHost host = attach();
        host.splitPanesEnabled = false;

        // A bad direction outranks the splits check, so the caller hears about the argument first.
        assertEquals("bad_request", dispatcher.execute("pane.resize", new JSONObject())
            .getString("error"));
        assertEquals("splits_disabled", dispatcher.execute("pane.resize",
            new JSONObject().put("direction", "up")).getString("error"));

        host.splitPanesEnabled = true;
        assertTrue(dispatcher.execute("pane.resize", new JSONObject().put("direction", "down"))
            .getBoolean("handled"));
        assertEquals(Integer.valueOf(KeyEvent.KEYCODE_DPAD_DOWN), host.lastResizeKeyCode);
    }

    @Test
    public void killFocusedPaneReportsWhetherItKilledOne() throws Exception {
        FakeTerminalHost host = attach();
        host.killFocusedPaneResult = false;

        JSONObject result = dispatcher.execute("pane.kill_focused", new JSONObject());
        assertTrue(result.getBoolean("ok"));
        assertFalse(result.getBoolean("killed"));
        assertTrue(host.called("killFocusedPane"));
    }

    @Test
    public void paneLayoutAcceptsOnlyTheKnownLayouts() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals(400, dispatcher.execute("pane.layout", new JSONObject()).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("pane.layout",
            new JSONObject().put("layout", "spiral")).getInt("_statusCode"));
        assertFalse(host.called("applyPaneLayout"));

        for (String layout : new String[]{TerminalPaneController.LAYOUT_STACK,
                TerminalPaneController.LAYOUT_GRID, TerminalPaneController.LAYOUT_TALL,
                TerminalPaneController.LAYOUT_FAT, TerminalPaneController.LAYOUT_HORIZONTAL,
                TerminalPaneController.LAYOUT_VERTICAL}) {
            JSONObject result = dispatcher.execute("pane.layout",
                new JSONObject().put("layout", layout));
            assertEquals(layout, layout, result.getString("layout"));
            assertEquals(layout, layout, host.lastLayout);
        }
    }

    @Test
    public void wallGoTakesAPageNameOrADirection() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals(400, dispatcher.execute("wall.go", new JSONObject()).getInt("_statusCode"));
        assertFalse(host.called("goToWallPage"));

        for (String page : new String[]{"widgets", "terminal", "display", "left", "right"}) {
            JSONObject result = dispatcher.execute("wall.go", new JSONObject().put("page", page));
            assertEquals(page, page, result.getString("page"));
            assertEquals(page, page, host.lastWallPage);
        }
    }

    @Test
    public void wallGoToAPageThisInstallHasNotIsABadRequest() throws Exception {
        FakeTerminalHost host = attach();
        host.goToWallPageResult = false;
        JSONObject result = dispatcher.execute("wall.go", new JSONObject().put("page", "display"));
        assertEquals(400, result.getInt("_statusCode"));
        assertTrue(host.called("goToWallPage"));
    }

    @Test
    public void paneLayoutWithoutASessionIsAConflict() throws Exception {
        FakeTerminalHost host = attach();
        host.applyPaneLayoutResult = false;
        host.cyclePaneLayoutResult = false;
        host.equalizePaneLayoutResult = false;
        host.rotatePaneLayoutResult = false;

        for (String tool : new String[]{"pane.next_layout", "pane.equalize", "pane.rotate"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "no_session", result.getString("error"));
        }
        assertEquals(409, dispatcher.execute("pane.layout",
            new JSONObject().put("layout", TerminalPaneController.LAYOUT_GRID)).getInt("_statusCode"));
    }

    @Test
    public void nextLayoutReportsTheLayoutItLandedOn() throws Exception {
        FakeTerminalHost host = attach();
        host.layoutPolicy = TerminalPaneController.LAYOUT_TALL;

        JSONObject result = dispatcher.execute("pane.next_layout", new JSONObject());
        assertEquals(TerminalPaneController.LAYOUT_TALL, result.getString("layout"));
        assertTrue(host.called("cyclePaneLayout"));
    }

    @Test
    public void rotateDefaultsToClockwiseAndRejectsAnythingElse() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals("clockwise",
            dispatcher.execute("pane.rotate", new JSONObject()).getString("direction"));
        assertEquals(Boolean.TRUE, host.lastRotateClockwise);

        assertEquals("counterclockwise", dispatcher.execute("pane.rotate",
            new JSONObject().put("direction", "counterclockwise")).getString("direction"));
        assertEquals(Boolean.FALSE, host.lastRotateClockwise);

        assertEquals(400, dispatcher.execute("pane.rotate",
            new JSONObject().put("direction", "widdershins")).getInt("_statusCode"));
    }

    @Test
    public void moveToEdgeAcceptsOnlyTheFourEdges() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals(400, dispatcher.execute("pane.move_to_edge", new JSONObject()).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("pane.move_to_edge",
            new JSONObject().put("edge", "middle")).getInt("_statusCode"));

        for (String edge : new String[]{TerminalPaneController.EDGE_LEFT,
                TerminalPaneController.EDGE_RIGHT, TerminalPaneController.EDGE_UP,
                TerminalPaneController.EDGE_DOWN}) {
            assertEquals(edge, edge,
                dispatcher.execute("pane.move_to_edge", new JSONObject().put("edge", edge))
                    .getString("edge"));
            assertEquals(edge, edge, host.lastEdge);
        }

        host.moveFocusedPaneToEdgeResult = false;
        JSONObject refused = dispatcher.execute("pane.move_to_edge",
            new JSONObject().put("edge", TerminalPaneController.EDGE_LEFT));
        assertEquals(409, refused.getInt("_statusCode"));
        assertEquals("single_pane", refused.getString("error"));
    }

    @Test
    public void toolsThatNeedAPaneControllerReportNoSessionWithoutOne() throws Exception {
        attach();
        for (String tool : new String[]{"pane.toggle_float", "terminal.toggle_scratchpad"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "no_session", result.getString("error"));
        }
    }

    // --- Windows ---

    @Test
    public void windowSelectNeedsAnIndexThatExists() throws Exception {
        FakeTerminalHost host = attach();
        host.windowCount = 3;

        assertEquals(400, dispatcher.execute("window.select", new JSONObject()).getInt("_statusCode"));

        host.selectWindowResult = false;
        JSONObject missing = dispatcher.execute("window.select", new JSONObject().put("index", 7));
        assertEquals(400, missing.getInt("_statusCode"));
        assertTrue(missing.getString("message").contains("7"));
        assertTrue(missing.getString("message").contains("3"));

        host.selectWindowResult = true;
        assertEquals(1, dispatcher.execute("window.select", new JSONObject().put("index", 1))
            .getInt("index"));
        assertEquals(Integer.valueOf(1), host.lastSelectedWindow);
    }

    @Test
    public void windowMoveTakesLeftRightOrAPlaceCountedFromOne() throws Exception {
        FakeTerminalHost host = attach();
        host.windowCount = 3;
        host.windowIndex = 0;

        assertEquals(400, dispatcher.execute("window.move", new JSONObject()).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("window.move", new JSONObject().put("to", "0"))
            .getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("window.move", new JSONObject().put("to", "up"))
            .getInt("_statusCode"));
        assertEquals(null, host.lastMovedWindow);

        JSONObject last = dispatcher.execute("window.move", new JSONObject().put("to", 3));
        assertEquals(3, last.getInt("to"));
        assertEquals(0, host.lastMovedWindow[0]);
        assertEquals(2, host.lastMovedWindow[1]);

        host.windowIndex = 2;
        dispatcher.execute("window.move_left", new JSONObject());
        assertEquals(2, host.lastMovedWindow[0]);
        assertEquals(1, host.lastMovedWindow[1]);
        dispatcher.execute("window.move", new JSONObject().put("to", "right"));
        assertEquals(2, host.lastMovedWindow[1]);

        host.windowCount = 0;
        host.windowIndex = -1;
        assertEquals(409, dispatcher.execute("window.move_right", new JSONObject())
            .getInt("_statusCode"));
    }

    @Test
    public void paneConsumePullsTheRightNeighbourUnlessTheLeftIsAsked() throws Exception {
        FakeTerminalHost host = attach();
        host.windowCount = 3;
        host.windowIndex = 1;

        JSONObject right = dispatcher.execute("pane.consume", new JSONObject());
        assertEquals("right", right.getString("from"));
        assertEquals(3, right.getInt("consumed"));
        assertEquals(Boolean.FALSE, host.lastConsumedFromLeft);
        dispatcher.execute("pane.consume", new JSONObject().put("from", "left"));
        assertEquals(Boolean.TRUE, host.lastConsumedFromLeft);
        assertEquals(400, dispatcher.execute("pane.consume", new JSONObject().put("from", "up"))
            .getInt("_statusCode"));

        // Nothing to the right of the row's last window, and nothing beside a lone one.
        host.lastConsumedFromLeft = null;
        host.windowIndex = 2;
        assertEquals(409, dispatcher.execute("pane.consume", new JSONObject())
            .getInt("_statusCode"));
        host.windowCount = 1;
        host.windowIndex = 0;
        assertEquals(409, dispatcher.execute("pane.consume", new JSONObject().put("from", "left"))
            .getInt("_statusCode"));
        assertEquals(null, host.lastConsumedFromLeft);
    }

    @Test
    public void paneExpelGoesRightByDefaultAndRefusesALonePane() throws Exception {
        FakeTerminalHost host = attach();
        host.windowCount = 2;
        host.windowIndex = 0;

        assertEquals("right", dispatcher.execute("pane.expel", new JSONObject()).getString("to"));
        assertEquals(Boolean.FALSE, host.lastExpelledToLeft);
        dispatcher.execute("pane.expel", new JSONObject().put("to", "left"));
        assertEquals(Boolean.TRUE, host.lastExpelledToLeft);
        assertEquals(400, dispatcher.execute("pane.expel", new JSONObject().put("to", "2"))
            .getInt("_statusCode"));

        host.expelPaneResult = false;
        assertEquals(409, dispatcher.execute("pane.expel", new JSONObject())
            .getInt("_statusCode"));

        host.expelPaneResult = true;
        host.lastExpelledToLeft = null;
        host.windowCount = 0;
        host.windowIndex = -1;
        assertEquals(409, dispatcher.execute("pane.expel", new JSONObject())
            .getInt("_statusCode"));
        assertEquals(null, host.lastExpelledToLeft);
    }

    @Test
    public void windowRenameTakesAnEmptyNameButNotAnAbsentOne() throws Exception {
        FakeTerminalHost host = attach();
        host.windowName = "build";

        assertEquals(400, dispatcher.execute("window.rename", new JSONObject()).getInt("_statusCode"));

        JSONObject result = dispatcher.execute("window.rename", new JSONObject().put("name", ""));
        // Reported back is what the host stored, not what was asked for.
        assertEquals("build", result.getString("name"));
        assertEquals("", host.lastRenamedWindowName);

        host.windowName = null;
        assertEquals(JSONObject.NULL, dispatcher.execute("window.rename",
            new JSONObject().put("name", "logs")).get("name"));
        assertEquals("logs", host.lastRenamedWindowName);

        host.renameCurrentWindowToResult = false;
        JSONObject refused = dispatcher.execute("window.rename", new JSONObject().put("name", "x"));
        assertEquals(409, refused.getInt("_statusCode"));
        assertEquals("no_window", refused.getString("error"));
    }

    @Test
    public void windowRenamePromptReportsWhenThereIsNoWindow() throws Exception {
        FakeTerminalHost host = attach();
        host.promptCurrentWindowRenameResult = false;

        JSONObject result = dispatcher.execute("window.rename_prompt", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("no_window", result.getString("error"));

        host.promptCurrentWindowRenameResult = true;
        assertTrue(dispatcher.execute("window.rename_prompt", new JSONObject()).getBoolean("ok"));
    }

    // --- Sessions ---

    @Test
    public void sessionRenameTakesAnEmptyNameButNotAnAbsentOne() throws Exception {
        FakeTerminalHost host = attach();
        host.sessionName = "kept";

        assertEquals(400, dispatcher.execute("session.rename", new JSONObject()).getInt("_statusCode"));
        assertEquals("kept", dispatcher.execute("session.rename", new JSONObject().put("name", ""))
            .getString("name"));
        assertEquals("", host.lastRenamedSessionName);

        host.renameCurrentSessionToResult = false;
        JSONObject refused = dispatcher.execute("session.rename", new JSONObject().put("name", "x"));
        assertEquals(409, refused.getInt("_statusCode"));
        assertEquals("no_session", refused.getString("error"));
    }

    @Test
    public void sessionRenameAtIndexNeedsBothAnIndexAndAName() throws Exception {
        FakeTerminalHost host = attach();
        host.browserSessionName = "stored";

        assertEquals(400, dispatcher.execute("session.rename_at_index",
            new JSONObject().put("name", "a")).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("session.rename_at_index",
            new JSONObject().put("index", 0)).getInt("_statusCode"));

        JSONObject result = dispatcher.execute("session.rename_at_index",
            new JSONObject().put("index", 2).put("name", "asked"));
        assertEquals(2, result.getInt("index"));
        assertEquals("stored", result.getString("name"));
        assertEquals(2, host.lastRenamedBrowserIndex);
        assertEquals("asked", host.lastRenamedBrowserName);

        host.renameBrowserSessionResult = false;
        JSONObject missing = dispatcher.execute("session.rename_at_index",
            new JSONObject().put("index", 9).put("name", "x"));
        assertEquals(400, missing.getInt("_statusCode"));
        assertTrue(missing.getString("message").contains("9"));
    }

    @Test
    public void sessionToolsThatNeedTheSessionClientSayWhenItIsMissing() throws Exception {
        attach();
        for (String tool : new String[]{"session.new", "session.next", "session.previous",
                "session.activate_by_index", "pane.rename_prompt", "pane.rename"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 503, result.getInt("_statusCode"));
            assertEquals(tool, "unavailable", result.getString("error"));
        }
    }

    @Test
    public void activateByIndexIsBoundedByTheDrawerList() throws Exception {
        FakeTerminalHost host = attach();
        host.sessionClient = new TermuxTerminalSessionActivityClient(FakeTerminalHost.testContext(), host);
        TerminalSession first = session();
        TerminalSession second = session();
        host.sessions.rows.add(first);
        host.sessions.rows.add(second);

        assertEquals(400, dispatcher.execute("session.activate_by_index", new JSONObject())
            .getInt("_statusCode"));

        JSONObject outOfRange = dispatcher.execute("session.activate_by_index",
            new JSONObject().put("index", 5));
        assertEquals(400, outOfRange.getInt("_statusCode"));
        assertTrue(outOfRange.getString("message").contains("there are 2"));

        JSONObject result = dispatcher.execute("session.activate_by_index",
            new JSONObject().put("index", 1));
        assertEquals(1, result.getInt("index"));
        // The session client took it from there and switched the panes over.
        assertTrue(host.called("activateSessionInPanes"));
        assertTrue(host.called("updateWindowBackgroundForCurrentSession"));
    }

    @Test
    public void sessionNextAndPreviousWalkTheDrawerListThroughTheSessionClient() throws Exception {
        FakeTerminalHost host = attach();
        host.sessionClient = new TermuxTerminalSessionActivityClient(FakeTerminalHost.testContext(), host);
        TerminalSession only = session();
        host.sessions.rows.add(only);

        assertTrue(dispatcher.execute("session.next", new JSONObject()).getBoolean("ok"));
        assertTrue(host.called("activateSessionInPanes"));
        assertTrue(dispatcher.execute("session.previous", new JSONObject()).getBoolean("ok"));
    }

    @Test
    public void paneRenameGoesThroughTheSessionClientAndNeedsAName() throws Exception {
        FakeTerminalHost host = attach();
        host.sessionClient = new TermuxTerminalSessionActivityClient(FakeTerminalHost.testContext(), host);

        assertEquals(400, dispatcher.execute("pane.rename", new JSONObject()).getInt("_statusCode"));

        // No focused shell, so the client refuses and the dispatcher calls that a missing session.
        JSONObject noSession = dispatcher.execute("pane.rename", new JSONObject().put("name", "logs"));
        assertEquals(409, noSession.getInt("_statusCode"));
        assertEquals("no_session", noSession.getString("error"));

        host.currentSession = session();
        JSONObject result = dispatcher.execute("pane.rename", new JSONObject().put("name", "logs"));
        assertEquals("logs", result.getString("name"));
        assertEquals("logs", host.currentSession.mSessionName);

        JSONObject cleared = dispatcher.execute("pane.rename", new JSONObject().put("name", ""));
        assertEquals(JSONObject.NULL, cleared.get("name"));
        assertNull(host.currentSession.mSessionName);
    }

    @Test
    public void sessionCloneAndResetReportARefusalAsNoSession() throws Exception {
        FakeTerminalHost host = attach();
        host.cloneCurrentBrowserSessionResult = false;
        host.resetCurrentSessionResult = false;

        for (String tool : new String[]{"session.clone_current", "terminal.reset"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "no_session", result.getString("error"));
        }

        host.cloneCurrentBrowserSessionResult = true;
        host.resetCurrentSessionResult = true;
        assertTrue(dispatcher.execute("session.clone_current", new JSONObject()).getBoolean("cloned"));
        assertTrue(dispatcher.execute("terminal.reset", new JSONObject()).getBoolean("ok"));
    }

    @Test
    public void sessionRenamePromptReportsWhenThereIsNoSession() throws Exception {
        FakeTerminalHost host = attach();
        host.promptCurrentSessionRenameResult = false;

        JSONObject result = dispatcher.execute("session.rename_prompt", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("no_session", result.getString("error"));
    }

    // --- Workspaces ---

    @Test
    public void workspaceSaveForwardsItsFlagsAndSummarisesWhatItWrote() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals(400, dispatcher.execute("workspace.save", new JSONObject()).getInt("_statusCode"));

        JSONObject result = dispatcher.execute("workspace.save", new JSONObject()
            .put("name", "morning").put("overwrite", true));
        assertEquals("morning", result.getString("name"));
        assertEquals(0, result.getInt("sessions"));
        assertEquals(0, result.getInt("panes"));
        assertEquals(0, result.getInt("commandsCaptured"));
        assertEquals("morning", host.lastSavedWorkspaceName);
        assertTrue(host.lastSaveOverwrite);
    }

    @Test
    public void workspaceToolsAcceptTheArgumentsTheyRetiredAndIgnoreThem() throws Exception {
        FakeTerminalHost host = attach();

        JSONObject saved = dispatcher.execute("workspace.save", new JSONObject()
            .put("name", "old").put("captureCommands", false));
        assertEquals("old", saved.getString("name"));
        assertEquals("old", host.lastSavedWorkspaceName);

        JSONObject loaded = dispatcher.execute("workspace.load", new JSONObject()
            .put("name", "old").put("runCommands", false));
        assertEquals("old", loaded.getString("name"));
        assertEquals(3, loaded.getInt("panes"));
    }

    @Test
    public void workspaceLoadValidatesItsModeAndReportsTheCounts() throws Exception {
        FakeTerminalHost host = attach();

        assertEquals(400, dispatcher.execute("workspace.load", new JSONObject()).getInt("_statusCode"));
        assertEquals(400, dispatcher.execute("workspace.load",
            new JSONObject().put("name", "a").put("mode", "merge")).getInt("_statusCode"));

        JSONObject appended = dispatcher.execute("workspace.load",
            new JSONObject().put("name", "  morning  "));
        assertEquals("morning", appended.getString("name"));
        assertEquals("append", appended.getString("mode"));
        assertEquals(1, appended.getInt("sessions"));
        assertEquals(2, appended.getInt("windows"));
        assertEquals(3, appended.getInt("panes"));
        assertEquals(4, appended.getInt("commandsRun"));
        assertFalse(host.lastLoadReplace);

        JSONObject replaced = dispatcher.execute("workspace.load", new JSONObject()
            .put("name", "morning").put("mode", "replace"));
        assertEquals("replace", replaced.getString("mode"));
        assertTrue(host.lastLoadReplace);
    }

    @Test
    public void workspaceListAndDeleteGoThroughTheHost() throws Exception {
        FakeTerminalHost host = attach();

        JSONObject listed = dispatcher.execute("workspace.list", new JSONObject());
        assertEquals(0, listed.getInt("count"));
        assertEquals(0, listed.getJSONArray("workspaces").length());

        assertEquals(400, dispatcher.execute("workspace.delete", new JSONObject()).getInt("_statusCode"));

        JSONObject deleted = dispatcher.execute("workspace.delete",
            new JSONObject().put("name", " morning "));
        assertTrue(deleted.getBoolean("deleted"));
        // The name is validated (and trimmed) before it reaches the host.
        assertEquals("morning", deleted.getString("name"));
        assertEquals("morning", host.lastDeletedWorkspaceName);

        assertEquals(400, dispatcher.execute("workspace.delete",
            new JSONObject().put("name", "")).getInt("_statusCode"));
    }

    @Test
    public void aWorkspaceFailureKeepsItsOwnCodeAndStatus() throws Exception {
        FakeTerminalHost host = attach();
        host.workspaceFailure = new TerminalWorkspace.WorkspaceException("not_found", "No such thing");

        JSONObject result = dispatcher.execute("workspace.load", new JSONObject().put("name", "a"));
        assertFalse(result.getBoolean("ok"));
        assertEquals(404, result.getInt("_statusCode"));
        assertEquals("not_found", result.getString("error"));
        assertEquals("No such thing", result.getString("message"));

        host.workspaceFailure = new TerminalWorkspace.WorkspaceException("too_many_panes", "Too many");
        assertEquals(409, dispatcher.execute("workspace.load", new JSONObject().put("name", "a"))
            .getInt("_statusCode"));

        host.workspaceFailure = new TerminalWorkspace.WorkspaceException("mystery", "Unknown");
        assertEquals(500, dispatcher.execute("workspace.list", new JSONObject())
            .getInt("_statusCode"));
    }

    // --- Selection, view client and state ---

    @Test
    public void selectionToolsReportAnEmptySelection() throws Exception {
        attach();
        for (String tool : new String[]{"terminal.share_selected", "clipboard.copy_selected"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 409, result.getInt("_statusCode"));
            assertEquals(tool, "no_selection", result.getString("error"));
        }
    }

    @Test
    public void selectionToolsNeedATerminalView() throws Exception {
        FakeTerminalHost host = attach();
        host.currentSession = session();

        for (String tool : new String[]{"terminal.select_all", "terminal.select_at_cursor"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 503, result.getInt("_statusCode"));
            assertEquals(tool, "unavailable", result.getString("error"));
        }
    }

    @Test
    public void viewClientToolsNeedAViewClient() throws Exception {
        attach();
        for (String tool : new String[]{"terminal.toggle_soft_keyboard",
                "terminal.font_size_increase", "terminal.font_size_decrease",
                "terminal.font_size_toggle_compact", "terminal.select_url", "terminal.hints", "terminal.search_scrollback",
                "terminal.share_transcript", "clipboard.paste"}) {
            JSONObject result = dispatcher.execute(tool, new JSONObject());
            assertEquals(tool, 503, result.getInt("_statusCode"));
            assertEquals(tool, "unavailable", result.getString("error"));
        }
    }

    @Test
    public void viewClientToolsNeedASessionOnceTheClientIsThere() throws Exception {
        FakeTerminalHost host = attach();
        host.viewClient = new TermuxTerminalViewClient(FakeTerminalHost.testContext(), host, null);

        JSONObject result = dispatcher.execute("terminal.font_size_increase", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("no_session", result.getString("error"));
    }

    @Test
    public void fontToggleSwitchesTheFocusedPaneToCompactAndBack() throws Exception {
        FakeTerminalHost host = attach();
        host.viewClient = new TermuxTerminalViewClient(FakeTerminalHost.testContext(), host, null);
        host.currentSession = session();
        host.paneFontSize = 34;
        int compact = com.termux.app.terminal.FontCompactPolicy.compactSize(
            host.preferences.getStoredCompactFontSize(), host.preferences.getFontSize(),
            host.preferences.getMinFontSize(), host.preferences.getMaxFontSize());

        assertTrue(dispatcher.execute("terminal.font_size_toggle_compact", new JSONObject())
            .getBoolean("ok"));
        assertEquals(compact, host.paneFontSize);
        assertTrue(host.activePaneCompact());

        assertTrue(dispatcher.execute("terminal.font_size_toggle_compact", new JSONObject())
            .getBoolean("ok"));
        assertEquals(34, host.paneFontSize);

        // A zoom while Compact leaves it: the next tap goes to Compact again.
        dispatcher.execute("terminal.font_size_toggle_compact", new JSONObject());
        dispatcher.execute("terminal.font_size_increase", new JSONObject());
        assertFalse(host.activePaneCompact());
    }

    @Test
    public void fontSizeToolsStepTheFocusedPaneThroughTheViewClient() throws Exception {
        FakeTerminalHost host = attach();
        host.viewClient = new TermuxTerminalViewClient(FakeTerminalHost.testContext(), host, null);
        host.currentSession = session();
        int base = host.preferences.getFontSize();

        assertTrue(dispatcher.execute("terminal.font_size_increase", new JSONObject())
            .getBoolean("ok"));
        assertEquals(host.preferences.stepFontSize(base, true), host.paneFontSize);

        assertTrue(dispatcher.execute("terminal.font_size_decrease", new JSONObject())
            .getBoolean("ok"));
        assertEquals(base, host.paneFontSize);
    }

    @Test
    public void actionSheetReportsWhenThereIsNothingToShowItFor() throws Exception {
        FakeTerminalHost host = attach();
        host.showTerminalActionSheetResult = false;

        JSONObject result = dispatcher.execute("terminal.action_sheet", new JSONObject());
        assertEquals(409, result.getInt("_statusCode"));
        assertEquals("no_session", result.getString("error"));

        host.showTerminalActionSheetResult = true;
        assertTrue(dispatcher.execute("terminal.action_sheet", new JSONObject()).getBoolean("ok"));
        assertNull(host.lastActionSheetAnchor);
    }

    @Test
    public void appLaunchNeedsAQuery() throws Exception {
        attach();
        JSONObject result = dispatcher.execute("app.launch", new JSONObject().put("query", "  "));
        assertEquals(400, result.getInt("_statusCode"));
        assertEquals("bad_request", result.getString("error"));
    }

    @Test
    public void fontInstallNeedsAFamilyId() throws Exception {
        attach();
        JSONObject result = dispatcher.execute("fonts.install", new JSONObject());
        assertEquals(400, result.getInt("_statusCode"));
        assertEquals("bad_request", result.getString("error"));
    }

    @Test
    public void terminalStateDescribesTheHost() throws Exception {
        FakeTerminalHost host = attach();
        host.currentSession = session();
        host.sessions.rows.add(host.currentSession);
        host.windowCount = 4;
        host.windowIndex = 2;
        host.layoutPolicy = TerminalPaneController.LAYOUT_FAT;
        host.sessionName = "work";
        host.wallpaperEnabled = true;
        host.cursorTrailEnabled = true;

        JSONObject state = dispatcher.execute("terminal.state", new JSONObject());
        assertTrue(state.getBoolean("ok"));
        assertTrue(state.getBoolean("splitPanesEnabled"));
        assertEquals(1, state.getInt("drawerSessions"));
        assertTrue(state.getBoolean("hasCurrentSession"));
        assertEquals(0, state.getInt("visiblePanes"));
        assertEquals(0, state.getInt("floatingPanes"));
        assertFalse(state.getBoolean("focusedPaneFloating"));
        assertEquals(4, state.getInt("windows"));
        assertEquals(2, state.getInt("currentWindow"));
        assertEquals(TerminalPaneController.LAYOUT_FAT, state.getString("paneLayout"));
        assertEquals("work", state.getString("windowSessionName"));
        assertTrue(state.getBoolean("wallpaperEnabled"));
        assertTrue(state.getBoolean("cursorTrailEnabled"));
        assertNotNull(state.getJSONObject("performance").getJSONObject("windowFrames"));
        assertEquals(0, state.getJSONObject("performance").getJSONArray("terminalPanes").length());
        assertFalse(host.called("resetTerminalPerformanceMetrics"));
    }

    @Test
    public void terminalStateOmitsALayoutThatIsNotRetainedAndCanResetTheMetrics() throws Exception {
        FakeTerminalHost host = attach();
        host.layoutPolicy = null;
        host.sessionName = null;

        JSONObject state = dispatcher.execute("terminal.state",
            new JSONObject().put("resetPerformance", true));
        assertFalse(state.has("paneLayout"));
        assertFalse(state.has("windowSessionName"));
        assertTrue(host.called("resetTerminalPerformanceMetrics"));
    }

    // --- A pane field's keyboard and its session's end (round 9, Codex #5) ---

    /** A host whose keyboard answers to an owner, as the activity's does: a field raises, its end lowers. */
    private static final class OwnedKeyboardHost extends FakeTerminalHost {
        final com.termux.app.terminal.inappkeyboard.KeyboardOwner owner =
            new com.termux.app.terminal.inappkeyboard.KeyboardOwner();
        boolean hardwareKeyboard;
        TerminalSession paneById;

        OwnedKeyboardHost() throws IOException {
            super(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
            inAppKeyboardEnabled = true;
        }

        @Override public boolean isKeyboardUp() { return owner.up(); }

        @Override public TerminalSession findPaneById(String id) {
            return paneById != null && paneById.mHandle.equals(id) ? paneById : null;
        }

        @Override public boolean showInAppKeyboard(boolean fromFocus) {
            com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event event = fromFocus
                ? com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.FIELD_FOCUSED
                : com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.PULL_UP;
            if (owner.on(event) == com.termux.app.terminal.inappkeyboard.KeyboardOwner.Do.SHOW) {
                owner.showDone(com.termux.app.terminal.inappkeyboard.KeyboardOwner.raiserOf(event), false,
                    hardwareKeyboard && fromFocus
                        ? com.termux.app.terminal.inappkeyboard.KeyboardOwner.Outcome.REFUSED_FOR_HARDWARE
                        : com.termux.app.terminal.inappkeyboard.KeyboardOwner.Outcome.APPLIED);
            }
            inAppKeyboardShown = owner.up();
            return true;
        }

        @Override public boolean fieldLetKeyboardGo() {
            if (owner.on(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.FIELD_LEFT)
                    != com.termux.app.terminal.inappkeyboard.KeyboardOwner.Do.HIDE) return false;
            owner.hideDone(com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard.HideReason.USER_EVENT,
                com.termux.app.terminal.inappkeyboard.KeyboardOwner.Away.NONE,
                com.termux.app.terminal.inappkeyboard.KeyboardOwner.Outcome.APPLIED);
            inAppKeyboardShown = false;
            return true;
        }
    }

    private OwnedKeyboardHost attachOwned(TerminalSession pane) throws IOException {
        OwnedKeyboardHost host = new OwnedKeyboardHost();
        host.currentSession = pane;
        host.sessionViews.put(pane, new com.termux.view.TerminalView(
            org.robolectric.RuntimeEnvironment.getApplication(), null));
        attachedHost = host;
        dispatcher.attach(host);
        return host;
    }

    private void paneFieldFocused(TerminalSession pane) throws Exception {
        // pane.text_field finds panes by id: the fake answers the one pane.
        JSONObject result = dispatcher.execute("pane.text_field",
            new JSONObject().put("id", pane.mHandle).put("focused", true));
        assertTrue(result.toString(), result.getBoolean("ok"));
    }

    @Test
    public void removingSessionEndsItsFieldKeyboard() throws Exception {
        // A field's keyboard goes with its session.
        TerminalSession pane = session();
        OwnedKeyboardHost host = attachOwned(pane);
        host.paneById = pane;
        paneFieldFocused(pane);
        assertEquals(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Raiser.FIELD, host.owner.owner());
        dispatcher.onSessionFinished(pane);
        assertFalse(host.owner.up());
        assertNull(host.owner.owner());
        dispatcher.detach(host);

        // A hardware park for it is forgotten: unplugging brings nothing back.
        pane = session();
        host = attachOwned(pane);
        host.paneById = pane;
        host.hardwareKeyboard = true;
        paneFieldFocused(pane);
        assertEquals(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Away.HARDWARE, host.owner.away());
        dispatcher.onSessionFinished(pane);
        assertNull(host.owner.owner());
        assertEquals(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Do.NOTHING,
            host.owner.on(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Event.HARDWARE_KEYBOARD_GONE));
        dispatcher.detach(host);

        // A keyboard you claimed stays.
        pane = session();
        host = attachOwned(pane);
        host.paneById = pane;
        paneFieldFocused(pane);
        host.showInAppKeyboard(false);
        dispatcher.onSessionFinished(pane);
        assertTrue(host.owner.up());
        assertEquals(com.termux.app.terminal.inappkeyboard.KeyboardOwner.Raiser.USER, host.owner.owner());
    }

    // --- Fixtures ---

    private FakeTerminalHost attach() throws IOException {
        FakeTerminalHost host = host();
        attachedHost = host;
        dispatcher.attach(host);
        return host;
    }

    private static FakeTerminalHost host() throws IOException {
        return new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties());
    }

    private static TerminalSession session() {
        // Inert: nothing is started until the emulator is initialized, which no test here does.
        return new TerminalSession("/bin/sh", "/", new String[0], new String[0], null, null);
    }

}
