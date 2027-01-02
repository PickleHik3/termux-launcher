package com.termux.app.terminal;

import android.app.Application;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.terminal.inappkeyboard.InAppKeyboardHost;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.io.IOException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The view client against a {@link FakeTerminalHost}: what it reads out of properties, what it
 * latches from the volume keys, and what it does to the font size, with no activity in sight.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class TermuxTerminalViewClientTest {

    @Test
    public void modifiersAreUnlatchedWithoutAnExtraKeysRowOrAHeldVolumeKey() throws IOException {
        FakeTerminalHost host = host("volume-keys=virtual");
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.readControlKey());
        assertFalse(client.readAltKey());
        assertFalse(client.readShiftKey());
        assertFalse(client.readFnKey());
    }

    @Test
    public void volumeKeysLatchCtrlAndFnWhileTheyActAsVirtualKeys() throws IOException {
        FakeTerminalHost host = host("volume-keys=virtual");
        TermuxTerminalViewClient client = client(host);

        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN), null));
        assertTrue(client.readControlKey());
        assertFalse(client.readFnKey());

        // Volume up latches the Fn key, which only the code point route reads: under it a
        // character is the Fn layer's, consumed rather than written.
        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_UP,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP), null));
        assertTrue(client.onCodePoint('k', false, null));
        // Alt and shift have no virtual key, so they stay unlatched.
        assertFalse(client.readAltKey());
        assertFalse(client.readShiftKey());

        assertTrue(client.onKeyUp(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_VOLUME_DOWN)));
        assertFalse(client.readControlKey());
    }

    @Test
    public void volumeKeysAreLeftAloneWhenTheyControlVolume() throws IOException {
        FakeTerminalHost host = host("volume-keys=volume");
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.onKeyDown(KeyEvent.KEYCODE_VOLUME_DOWN,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN), null));
        assertFalse(client.readControlKey());
    }

    @Test
    public void backButtonMappingFollowsTheBackKeyProperty() throws IOException {
        assertFalse(client(host("back-key=back")).shouldBackButtonBeMappedToEscape());
        FakeTerminalHost host = host("back-key=escape");
        host.currentSession = new TerminalSession("/bin/sh", "/", new String[0], new String[0], null, null);
        assertTrue(client(host).shouldBackButtonBeMappedToEscape());
    }

    @Test
    public void passingCtrlSpaceToAndroidIsOffByDefaultAndFollowsTheSetting() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        assertFalse(client.shouldPassCtrlSpaceToAndroid());

        host.preferences().setPassCtrlSpaceToAndroidEnabled(true);
        assertTrue(client.shouldPassCtrlSpaceToAndroid());
        // Independent of the ctrl-space-workaround property.
        assertFalse(client.shouldUseCtrlSpaceWorkaround());
    }

    @Test
    public void charBasedInputAndCtrlSpaceWorkaroundFollowTheirProperties() throws IOException {
        TermuxTerminalViewClient off = client(host());
        assertFalse(off.shouldEnforceCharBasedInput());
        assertFalse(off.shouldUseCtrlSpaceWorkaround());

        TermuxTerminalViewClient on = client(host(
            "enforce-char-based-input=true", "ctrl-space-workaround=true"));
        assertTrue(on.shouldEnforceCharBasedInput());
        assertTrue(on.shouldUseCtrlSpaceWorkaround());
    }

    @Test
    public void aModalSurfaceThatClaimsAStrokeEndsTheKeyPass() throws IOException {
        FakeTerminalHost host = host();
        host.overlaysConsume = true;
        TermuxTerminalViewClient client = client(host);

        assertTrue(client.onKeyDown(KeyEvent.KEYCODE_A,
            new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A), null));
        assertTrue(client.onKeyUp(KeyEvent.KEYCODE_A,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_A)));
        assertTrue(client.onCodePoint('a', false, null));
    }

    @Test
    public void terminalIsSelectedWhenThereIsNoToolbarPagerToSelectIn() throws IOException {
        FakeTerminalHost host = host();
        host.hasToolbar = false;
        assertTrue(client(host).isTerminalViewSelected());
    }

    @Test
    public void aSizeSetInSettingsReachesEveryPaneNotJustTheFocusedOne() throws IOException {
        FakeTerminalHost host = host();

        client(host).applyGlobalFontSize();

        assertTrue(host.called("refreshPaneFontSizes"));
    }

    @Test
    public void pinchesInsideTheDeadZoneAreLeftToTheView() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        int size = host.preferences.getFontSize();

        assertEquals(1.05f, client.onScale(1.05f), 0.0001f);
        assertEquals(0.95f, client.onScale(0.95f), 0.0001f);
        assertEquals(0, host.paneFontSize);
        assertEquals(size, host.preferences.getFontSize());
    }

    @Test
    public void pinchesOutsideTheDeadZoneStepTheFocusedPaneFontSize() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        int expected = host.preferences.stepFontSize(host.preferences.getFontSize(), true);

        assertEquals(1.0f, client.onScale(1.4f), 0.0001f);
        assertEquals(expected, host.paneFontSize);
    }

    @Test
    public void repeatedPinchesClampAtThePreferenceBounds() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);

        for (int i = 0; i < 200; i++) client.onScale(1.4f);
        assertEquals(fixedPoint(host.preferences, true), host.paneFontSize);

        for (int i = 0; i < 400; i++) client.onScale(0.6f);
        assertEquals(fixedPoint(host.preferences, false), host.paneFontSize);
    }

    /** Where {@link TermuxAppSharedPreferences#stepFontSize} stops moving, i.e. the clamp. */
    private static int fixedPoint(@NonNull TermuxAppSharedPreferences preferences, boolean increase) {
        int size = preferences.getFontSize();
        for (int i = 0; i < 500; i++) {
            int next = preferences.stepFontSize(size, increase);
            if (next == size) return size;
            size = next;
        }
        throw new AssertionError("font size never settled");
    }

    // ---- What the Display page may claim ---------------------------------------------------

    private static KeyEvent ctrlAlt(int keyCode) {
        return new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0,
            KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON
                | KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON);
    }

    @Test
    public void aBoundCtrlAltStrokeIsTheLaunchers() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+alt+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());

            assertTrue(client.consumeLauncherChord(ctrlAlt(KeyEvent.KEYCODE_F11)));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    @Test
    public void anUnboundCtrlAltStrokeIsLeftToTheDisplay() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+alt+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());
            KeyEvent stroke = ctrlAlt(KeyEvent.KEYCODE_F12);
            assertEquals("the stroke this test relies on being unbound",
                TerminalKeyBindingResolver.Step.Kind.NONE,
                TerminalKeyBindingResolver.getInstance().advance(stroke,
                    TerminalActionDispatcher.getInstance().actionContext()).kind);

            // The terminal swallows it (its historical contract); a desktop on the Display page
            // gets to see its own Ctrl+Alt+T.
            assertFalse(client.consumeLauncherChord(stroke));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    /**
     * Over an app window (the Display, a Linux window) a stroke the user bound in their own file
     * is the launcher's whatever its shape; elsewhere the gate leaves it to the terminal's own
     * handling, and a stroke nobody bound goes to the app.
     */
    @Test
    public void aStrokeTheUserBoundIsTheLaunchersOverAnAppWindow() throws IOException {
        TerminalKeyBindingResolver.installConfigForTesting(TerminalBindingConfig.parse(
            "map ctrl+f11 send-text x\n",
            com.termux.launcherctl.LauncherToolRegistry.getInstance(), true));
        try {
            TermuxTerminalViewClient client = client(host());
            KeyEvent bound = new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F11, 0,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);
            KeyEvent unbound = new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F12, 0,
                KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);

            assertTrue(client.consumeLauncherChord(bound, true));
            assertFalse("away from an app window the gate asks only the leader",
                client.consumeLauncherChord(bound, false));
            assertFalse(client.consumeLauncherChord(unbound, true));
        } finally {
            TerminalKeyBindingResolver.resetForTesting();
        }
    }

    @Test
    public void aStrokeWithoutBothModifiersIsNeverTheLaunchers() throws IOException {
        TermuxTerminalViewClient client = client(host());

        assertFalse(client.consumeLauncherChord(new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN,
            KeyEvent.KEYCODE_C, 0, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON)));
        assertFalse(client.consumeLauncherChord(new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN,
            KeyEvent.KEYCODE_TAB, 0, KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON)));
    }

    @Test
    public void backsReleaseIsLeftToTheActivityWhenNoTerminalRuns() throws IOException {
        // A focused view with no emulator: Home before the Terminal was ever opened. The release
        // used to finish the activity here, ahead of the Back order that closes the drawer.
        FakeTerminalHost host = host();
        host.focusedView = new TerminalView(FakeTerminalHost.testContext(), null);
        TermuxTerminalViewClient client = client(host);

        assertFalse(client.onKeyUp(KeyEvent.KEYCODE_BACK,
            new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)));
        assertFalse(host.calls.contains("finishActivityIfNotFinishing"));
    }

    // ---- No terminal in front: Home, a Linux window, the Assistant's page -----------------------

    /** The shell used last, finished or not, with its view: out of sight, yet the way keys come by. */
    private FakeTerminalHost outOfSight() throws Exception {
        FakeTerminalHost host = host();
        host.currentSession = shellWithEmulator();
        host.focusedView = paneWithEmulator();
        host.noneHasKeys = true;
        return host;
    }

    private static boolean press(TermuxTerminalViewClient client, FakeTerminalHost host, int keyCode, int meta) {
        boolean down = client.onKeyDown(keyCode,
            new KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, 0, meta), host.currentSession);
        boolean up = client.onKeyUp(keyCode, new KeyEvent(0L, 0L, KeyEvent.ACTION_UP, keyCode, 0, meta));
        assertEquals("both halves of " + KeyEvent.keyCodeToString(keyCode), down, up);
        return down;
    }

    @Test
    public void noKeyReachesATerminalOutOfSight() throws Exception {
        FakeTerminalHost host = outOfSight();
        TermuxTerminalViewClient client = client(host);
        int ctrl = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        assertTrue(press(client, host, KeyEvent.KEYCODE_ENTER, 0));
        assertTrue(press(client, host, KeyEvent.KEYCODE_DEL, 0));
        assertTrue(press(client, host, KeyEvent.KEYCODE_DPAD_UP, 0));
        assertTrue(press(client, host, KeyEvent.KEYCODE_C, ctrl));
        assertTrue(client.onCodePoint('a', false, host.currentSession));
        assertTrue(client.onCodePoint('c', true, host.currentSession));

        host.noneHasKeys = false;
        for (int key : new int[] {KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_DPAD_UP})
            assertFalse("in front it is the terminal's", press(client, host, key, 0));
        assertFalse(press(client, host, KeyEvent.KEYCODE_C, ctrl));
        assertFalse(client.onCodePoint('a', false, host.currentSession));
    }

    @Test
    public void aLetterTypedThereIsOfferedToSearchAndTheLastTerminalsTypingIsNot() throws Exception {
        FakeTerminalHost host = outOfSight();
        press(client(host), host, KeyEvent.KEYCODE_A, 0);
        press(client(host), host, KeyEvent.KEYCODE_ENTER, 0);
        press(client(host), host, KeyEvent.KEYCODE_B, KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON);
        assertEquals("a", host.offered.toString());
    }

    @Test
    public void thePhonesOwnKeysGoOnFromThere() throws Exception {
        FakeTerminalHost host = outOfSight();
        TermuxTerminalViewClient client = client(host);
        assertFalse(press(client, host, KeyEvent.KEYCODE_BACK, 0));
        assertFalse(press(client, host, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0));
        assertFalse(press(client, host, KeyEvent.KEYCODE_LANGUAGE_SWITCH, 0));
    }

    @Test
    public void backIsEscapeOnlyForATerminalThatHasTheKeys() throws Exception {
        FakeTerminalHost host = host("back-key=escape");
        host.currentSession = shellWithEmulator();
        assertTrue(client(host).shouldBackButtonBeMappedToEscape());
        host.noneHasKeys = true;
        assertFalse(client(host).shouldBackButtonBeMappedToEscape());
    }

    @Test
    public void pasteThereTypesTheClipboardsFirstLineIntoSearch() throws Exception {
        FakeTerminalHost host = outOfSight();
        android.content.Context context = FakeTerminalHost.testContext();
        ((android.content.ClipboardManager) context.getSystemService(android.content.Context.CLIPBOARD_SERVICE))
            .setPrimaryClip(android.content.ClipData.newPlainText("", "  maps \uD83D\uDE00\nrm -rf x"));
        new TermuxTerminalSessionActivityClient(context, host).pasteWhereTypingGoes();
        assertEquals("maps \uD83D\uDE00", host.offered.toString());

        host.offered.setLength(0);
        host.takesPastes = true;
        new TermuxTerminalSessionActivityClient(context, host).pasteWhereTypingGoes();
        assertEquals("a field that takes the whole clipboard gets no letters", "", host.offered.toString());

        host.noneHasKeys = false;
        new TermuxTerminalSessionActivityClient(context, host).pasteWhereTypingGoes();
        assertEquals("in front it is the terminal's", "", host.offered.toString());
    }

    // ---- The blinking cursor --------------------------------------------------------------------

    @Test
    public void theBlinkGoesWithTheFocusToAnotherPane() throws Exception {
        FakeTerminalHost host = host("terminal-cursor-blink-rate=600");
        TerminalView first = paneWithEmulator(), second = paneWithEmulator();
        host.focusedView = first;
        TermuxTerminalViewClient client = client(host);
        client.setTerminalCursorBlinkerState(true);
        assertTrue(first.mEmulator.isCursorBlinkingEnabled());

        host.focusedView = second;
        client.onFocusedPaneChanged();

        assertTrue("the pane typed in blinks", second.mEmulator.isCursorBlinkingEnabled());
        assertFalse("the one left does not", first.mEmulator.isCursorBlinkingEnabled());
    }

    @Test
    public void anAnimationMovesWithTheBlinkOff() throws Exception {
        FakeTerminalHost host = host("terminal-cursor-animation=comet");
        host.focusedView = paneWithEmulator();
        client(host).setTerminalCursorBlinkerState(true);
        assertTrue(host.focusedView.hasCursorBlinker());
    }

    @Test
    public void outOfSightNothingBlinksWhateverHappensToThePanes() throws Exception {
        FakeTerminalHost host = host("terminal-cursor-blink-rate=600");
        host.focusedView = paneWithEmulator();
        host.visible = false;
        client(host).onFocusedPaneChanged();
        assertFalse(host.focusedView.hasCursorBlinker());
    }

    private static TerminalView paneWithEmulator() {
        TerminalView pane = new TerminalView(FakeTerminalHost.testContext(), null);
        pane.setTerminalViewClient(new com.termux.shared.termux.terminal.TermuxTerminalViewClientBase());
        pane.mEmulator = shellWithEmulator().getEmulator();
        return pane;
    }

    // ---- Android's keyboard waits for the place that stays --------------------------------------

    /** Motion pass of 01-02: Home to a Workspace and straight back had Android's keyboard come up over Home and go. */
    @Test
    public void androidsKeyboardWaitsWhileThePlacesMove() throws Exception {
        for (boolean backToHome : new boolean[] {true, false}) {
            FakeTerminalHost host = host();
            TermuxTerminalViewClient client = client(host);
            android.app.Activity activity = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
            TerminalView pane = paneWithEmulator();
            android.widget.EditText home = new android.widget.EditText(activity);
            android.widget.LinearLayout root = new android.widget.LinearLayout(activity);
            root.addView(pane, 100, 100);
            root.addView(home, 100, 100);
            activity.setContentView(root);
            pane.setFocusableInTouchMode(true);
            pane.requestFocus();
            host.focusedView = pane;
            ReflectionHelpers.callInstanceMethod(client, "onTerminalFocusChanged",
                ReflectionHelpers.ClassParameter.from(android.view.View.class, pane),
                ReflectionHelpers.ClassParameter.from(boolean.class, true));

            host.placesMove = true;
            idleFor(900);
            assertEquals("on the way", 0, shows(host));
            host.placesMove = false;
            if (backToHome) assertTrue(home.requestFocus());
            idleFor(200);
            assertEquals("back to Home " + backToHome, backToHome ? 0 : 1, shows(host));
        }
    }

    private static void idleFor(long ms) {
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
    }

    private static int shows(@NonNull FakeTerminalHost host) {
        return java.util.Collections.frequency(host.calls, "onSystemImeRequested");
    }

    // ---- A tap on a terminal raises the in-app keyboard ----------------------------------------

    /**
     * The tap-to-keyboard path for a Terminal widget on Home: a tap the view reports raises the
     * launcher's keyboard as yours (the keyboard owner then keeps it up until you lower it).
     */
    @Test
    public void aTapOnAHomeTerminalWidgetRaisesTheInAppKeyboardAsYours() throws Exception {
        FakeTerminalHost host = host();
        host.currentSession = shellWithEmulator();
        host.homeTerminalWidgetFocused = true;
        TermuxTerminalViewClient client = client(host);
        TermuxInAppKeyboard keyboard = keyboard(host);
        client.setInAppKeyboardController(keyboard);
        keyboard.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        // A stale field flag on Home would keep the keyboard's container hidden: the tap clears it.
        keyboard.beginExternalTextInput(false);
        assertTrue(keyboard.isExternalTextInputActive());
        assertFalse(keyboard.isVisible());

        client.onSingleTapUp(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 5f, 5f, 0));

        assertFalse("the field flag is cleared for the widget", keyboard.isExternalTextInputActive());
        assertTrue("the show request ran", keyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, keyboard.owner().owner());
        keyboard.onDestroy();
    }

    /**
     * A keyboard you put away stays down through a tap that moved focus to another pane; the next
     * tap, on the pane now focused, brings it back.
     */
    @Test
    public void aTapThatSwitchesPanesLeavesAPutAwayKeyboardDownAndTheNextTapRaisesIt() throws Exception {
        FakeTerminalHost host = host();
        host.currentSession = shellWithEmulator();
        TermuxTerminalViewClient client = client(host);
        TermuxInAppKeyboard keyboard = keyboard(host);
        client.setInAppKeyboardController(keyboard);
        keyboard.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);
        host.focusMovingTouch = 100L;

        client.onSingleTapUp(MotionEvent.obtain(100L, 120L, MotionEvent.ACTION_UP, 5f, 5f, 0));
        assertFalse("the switching tap only focuses", keyboard.isVisible());
        client.onMouseTrackingTap(MotionEvent.obtain(100L, 120L, MotionEvent.ACTION_UP, 5f, 5f, 0));
        assertFalse("over a program that tracks the mouse too", keyboard.isVisible());

        client.onSingleTapUp(MotionEvent.obtain(300L, 320L, MotionEvent.ACTION_UP, 5f, 5f, 0));
        assertTrue("a tap on the focused pane brings it back", keyboard.isVisible());
        keyboard.onDestroy();
    }

    @Test
    public void aTapWithNoShellOrWithTheKeyboardTurnedOffRaisesNothing() throws Exception {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        TermuxInAppKeyboard keyboard = keyboard(host);
        client.setInAppKeyboardController(keyboard);
        keyboard.hide(TermuxInAppKeyboard.HideReason.USER_EVENT);

        client.onSingleTapUp(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 5f, 5f, 0));
        assertFalse("no shell to reach", keyboard.isVisible());

        host.currentSession = shellWithEmulator();
        host.preferences().setKeyboardTurnedOff(true);
        client.onSingleTapUp(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_UP, 5f, 5f, 0));
        assertFalse("switched off, a tap is only a tap", keyboard.isVisible());
        keyboard.onDestroy();
    }

    @Test
    public void theHoldMenusSwipesItemSaysWhatATapWillDoAndDoesIt() throws IOException {
        FakeTerminalHost host = host();
        TermuxTerminalViewClient client = client(host);
        TerminalView view = new TerminalView(FakeTerminalHost.testContext(), null);
        view.mTermSession = shellWithEmulator();
        assertNull("nothing to choose", client.swipesActionLabel(view));
        client.onSwipesAction(view);
        assertNull("the choice went while the menu stood open", host.swipesToProgram);

        host.swipesToProgram = false;
        assertEquals("Send swipes to program", client.swipesActionLabel(view));
        client.onSwipesAction(view);
        assertEquals(true, host.swipesToProgram);
        assertEquals("Swipe to change window", client.swipesActionLabel(view));
        client.onSwipesAction(view);
        assertEquals(false, host.swipesToProgram);
    }

    private static TerminalSession shellWithEmulator() {
        TerminalSessionClient quiet = (TerminalSessionClient) java.lang.reflect.Proxy.newProxyInstance(
            TerminalSessionClient.class.getClassLoader(), new Class<?>[] {TerminalSessionClient.class},
            (proxy, method, args) -> {
                Class<?> type = method.getReturnType();
                return type == boolean.class ? (Object) false : type == int.class ? (Object) 0
                    : type == float.class ? (Object) 0f : type == long.class ? (Object) 0L : null;
            });
        TerminalSession session = new TerminalSession("/bin/sh", "/", new String[0], new String[0], 2000, quiet);
        ReflectionHelpers.setField(session, "mEmulator",
            new TerminalEmulator(session, false, 20, 5, 8, 16, 10, null));
        return session;
    }

    private static TermuxInAppKeyboard keyboard(@NonNull FakeTerminalHost host) throws IOException {
        android.content.Context context = FakeTerminalHost.testContext();
        host.preferences().setInAppKeyboardEnabled(true);
        TermuxInAppKeyboard keyboard = new TermuxInAppKeyboard(new KeyboardHostStub(context),
            host.preferences());
        keyboard.onCreate(null);
        return keyboard;
    }

    /** The keyboard's own host, with the container and nothing else a tap reads. */
    private static final class KeyboardHostStub implements InAppKeyboardHost {
        final android.widget.FrameLayout container;
        final TerminalView terminalView;

        KeyboardHostStub(android.content.Context context) {
            container = new android.widget.FrameLayout(context);
            terminalView = new TerminalView(context, null);
            container.setVisibility(android.view.View.GONE);
        }

        @Override public android.view.View getKeyboardContainer() { return container; }
        @Override public void attachKeyboardView(android.view.View keyboardView) {
            container.removeAllViews();
            container.addView(keyboardView);
        }
        @Override public void detachKeyboardView() { container.removeAllViews(); }
        @Override public void invalidateKeyboardMeasurement() { }
        @Override public void requestAccessoryGeometrySync() { }
        @Override public void setKeyboardHeightAdjustmentVisible(boolean visible) { }
        @Override public TerminalView getTerminalView() { return terminalView; }
        @Override public TerminalSession getCurrentSession() { return null; }
        @Override public void restoreLegacySoftKeyboardState() { }
        // As runOnUiThread does: the keyboard's layout thread hands its result over and does not run it.
        @Override public void runOnMain(Runnable runnable) {
            if (Looper.myLooper() == Looper.getMainLooper()) runnable.run();
            else new Handler(Looper.getMainLooper()).post(runnable);
        }
        @Override public void paste() { }
        @Override public void copySelection() { }
        @Override public void requestTextLayout() { }
        @Override public void requestNumericLayout() { }
        @Override public void requestGreekMathLayout() { }
        @Override public void requestForwardLayout() { }
        @Override public void requestBackwardLayout() { }
        @Override public void openLauncherSettings() { }
        @Override public void hideKeyboard() { }
        @Override public void setComposePending(boolean pending) { }
        @Override public void toggleCapsLock() { }
        @Override public void debugLog(String message) { }
    }

    private static TermuxTerminalViewClient client(@NonNull FakeTerminalHost host) {
        return new TermuxTerminalViewClient(FakeTerminalHost.testContext(), host, null);
    }

    private static FakeTerminalHost host(String... propertyLines) throws IOException {
        return new FakeTerminalHost(FakeTerminalHost.testContext(), FakeTerminalHost.testProperties(propertyLines));
    }

}
