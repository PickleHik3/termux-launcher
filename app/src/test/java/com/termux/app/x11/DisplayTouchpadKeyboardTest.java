package com.termux.app.x11;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.termux.app.terminal.inappkeyboard.InAppKeyboardHost;
import com.termux.app.terminal.inappkeyboard.KeyboardOwner;
import com.termux.app.terminal.inappkeyboard.TermuxInAppKeyboard;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.view.TerminalView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Mouse mode is the raiser of its own keyboard (keyboard model, "Mouse mode"): the keyboard its
 * touchpad stands in goes down when mouse mode lets the frame go, and a keyboard you had up before
 * stays.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class DisplayTouchpadKeyboardTest {

    private TermuxInAppKeyboard mKeyboard;
    private DisplayTouchpad mTouchpad;

    @Before
    public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TermuxAppSharedPreferences preferences = new TermuxAppSharedPreferences(activity,
            activity.getSharedPreferences("touchpad-keyboard-" + System.nanoTime(), Context.MODE_PRIVATE),
            null);
        preferences.setInAppKeyboardEnabled(true);
        mKeyboard = new TermuxInAppKeyboard(new KeyboardHost(activity), preferences);
        mKeyboard.onCreate(null);
        // Only the keyboard is read by the raise and the lower.
        DisplayTouchpad.Host host = (DisplayTouchpad.Host) Proxy.newProxyInstance(
            DisplayTouchpad.Host.class.getClassLoader(), new Class<?>[] {DisplayTouchpad.Host.class},
            (proxy, method, args) -> "inAppKeyboard".equals(method.getName()) ? mKeyboard : null);
        mTouchpad = new DisplayTouchpad(host, null, null, null);
    }

    @After
    public void tearDown() {
        mKeyboard.onDestroy();
    }

    @Test
    public void mouseModesKeyboardGoesDownWhenItLetsTheFrameGo() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mTouchpad.raiseDisplayFrameKeyboard();
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.MOUSE_MODE, mKeyboard.owner().owner());
        assertEquals("not remembered across a restart", KeyboardOwner.Memory.DOWN, mKeyboard.owner().memory());

        mTouchpad.lowerDisplayFrameKeyboard();
        assertFalse(mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    @Test
    public void aKeyboardYouHadUpBeforeMouseModeStays() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mKeyboard.show(TermuxInAppKeyboard.ShowReason.TERMINAL_TAP);
        mTouchpad.raiseDisplayFrameKeyboard();
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());

        mTouchpad.lowerDisplayFrameKeyboard();
        assertTrue("yours: mouse mode ending leaves it", mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    @Test
    public void aKeyboardYouClaimedFromMouseModeStays() {
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        mTouchpad.raiseDisplayFrameKeyboard();
        mKeyboard.onOwnerEvent(KeyboardOwner.Event.PULL_UP, TermuxInAppKeyboard.ShowReason.KEYBOARD_ACTION,
            TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);

        mTouchpad.lowerDisplayFrameKeyboard();
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** A touchpad whose host answers the content policy and plain defaults, over no running display. */
    private DisplayTouchpad touchpadDeciding(DisplayFrameContentPolicy policy) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        java.lang.reflect.InvocationHandler defaults = (proxy, method, args) -> {
            switch (method.getName()) {
                case "inAppKeyboard": return mKeyboard;
                case "frameContent": return policy;
                default: break;
            }
            Class<?> type = method.getReturnType();
            if (type == boolean.class) return false;
            if (type == float.class) return 0f;
            if (type == int.class) return 0;
            return null;
        };
        DisplayTouchpad.Host host = (DisplayTouchpad.Host) Proxy.newProxyInstance(
            DisplayTouchpad.Host.class.getClassLoader(), new Class<?>[] {DisplayTouchpad.Host.class}, defaults);
        DisplayServer server = new DisplayServer(activity, (DisplayServer.Host) Proxy.newProxyInstance(
            DisplayServer.Host.class.getClassLoader(), new Class<?>[] {DisplayServer.Host.class}, defaults));
        return new DisplayTouchpad(host, server, null, new DisplayTouchpadSeat());
    }

    /** Emulator 12-26: Mouse mode over a terminal was the display's to take, so Trackpad never came on. */
    @Test
    public void withNoDisplayInFrontTheMouseKeyIsTheWorkspaces() {
        DisplayFrameContentPolicy policy = new DisplayFrameContentPolicy();
        assertFalse(touchpadDeciding(policy).onMouseKey());
        assertFalse(policy.isMouseMode());
    }

    /** Round 9 (Codex) #1: mouse mode's end lowers its keyboard even with the keys in front for a field. */
    @Test
    public void mouseModeExitLowersItsKeyboardAfterTextFocus() {
        DisplayFrameContentPolicy policy = new DisplayFrameContentPolicy();
        DisplayTouchpad touchpad = touchpadDeciding(policy);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        policy.onMouseModeOn();
        touchpad.raiseDisplayFrameKeyboard();
        policy.onFrameRaisedForPad();
        // A text field took focus: the keys come in front of the pad (the field's own show finds
        // the keyboard up, and claims nothing).
        policy.onTextFocus(true);
        mKeyboard.onOwnerEvent(KeyboardOwner.Event.FIELD_FOCUSED, TermuxInAppKeyboard.ShowReason.FOCUS,
            TermuxInAppKeyboard.HideReason.FOCUS);
        assertEquals(KeyboardOwner.Raiser.MOUSE_MODE, mKeyboard.owner().owner());

        touchpad.applyDisplayFrameDecision(policy.onMouseModeOff());
        assertFalse("mouse mode's keyboard goes with it", mKeyboard.isVisible());
        assertNull(mKeyboard.owner().owner());
    }

    /** Round 9 (Codex) #1: the keyboard key in mouse mode makes the keys yours; leaving keeps them. */
    @Test
    public void theKeyboardKeyInMouseModeKeepsTheKeysAfterIt() {
        DisplayFrameContentPolicy policy = new DisplayFrameContentPolicy();
        DisplayTouchpad touchpad = touchpadDeciding(policy);
        mKeyboard.hide(TermuxInAppKeyboard.HideReason.KEYBOARD_ACTION);
        policy.onMouseModeOn();
        touchpad.raiseDisplayFrameKeyboard();
        policy.onFrameRaisedForPad();
        touchpad.applyDisplayFrameDecision(policy.onKeyboardKey());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());

        touchpad.applyDisplayFrameDecision(policy.onMouseModeOff());
        assertTrue(mKeyboard.isVisible());
        assertEquals(KeyboardOwner.Raiser.USER, mKeyboard.owner().owner());
    }

    /** A launcher keyboard on a bare host, shown and hidden at once (no mover). */
    private static final class KeyboardHost implements InAppKeyboardHost {
        final FrameLayout container;
        final TerminalView terminalView;

        KeyboardHost(Activity activity) {
            container = new FrameLayout(activity);
            container.setVisibility(View.GONE);
            terminalView = new TerminalView(activity, null);
        }

        @Override public View getKeyboardContainer() { return container; }
        @Override public void attachKeyboardView(View keyboardView) {
            container.removeAllViews();
            container.addView(keyboardView);
        }
        @Override public void detachKeyboardView() { container.removeAllViews(); }
        @Override public void invalidateKeyboardMeasurement() { }
        @Override public void requestAccessoryGeometrySync() { }
        @Override public void setKeyboardHeightAdjustmentVisible(boolean visible) { }
        @Override public TerminalView getTerminalView() { return terminalView; }
        @Override public com.termux.terminal.TerminalSession getCurrentSession() { return null; }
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
}
