package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.view.KeyEvent;

import com.termux.app.TermuxActivity;
import com.termux.launcherctl.LauncherToolRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;
import org.robolectric.util.ReflectionHelpers;

/** A real keyboard's combinations where no terminal has the keys, by the activity's own door. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class KeysWithNoTerminalTest {

    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
    private static final int ALT = KeyEvent.META_ALT_ON | KeyEvent.META_ALT_LEFT_ON;

    private TermuxActivity activity;
    private FakeTerminalHost host;

    @Before
    public void noTerminalInFront() throws Exception {
        Context context = FakeTerminalHost.testContext();
        ((ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE))
            .setPrimaryClip(ClipData.newPlainText("", "maps"));
        host = new FakeTerminalHost(context, FakeTerminalHost.testProperties());
        host.noneHasKeys = true;
        host.sessionClient = new TermuxTerminalSessionActivityClient(context, host);
        host.viewClient = new TermuxTerminalViewClient(context, host, host.sessionClient);
        TerminalActionDispatcher.getInstance().attach(host);
        activity = Robolectric.buildActivity(TermuxActivity.class).get();
        ReflectionHelpers.setField(activity, "mTermuxTerminalViewClient", host.viewClient);
    }

    @After
    public void forget() {
        TerminalActionDispatcher.getInstance().detach(host);
        TerminalKeyBindingResolver.resetForTesting();
    }

    private static void bind(String lines) {
        TerminalKeyBindingResolver.installConfigForTesting(
            TerminalBindingConfig.parse(lines, LauncherToolRegistry.getInstance(), true));
    }

    /** Whether the press was taken; device 1 is a keyboard plugged in. */
    private boolean press(int keyCode, int meta) {
        boolean down = activity.dispatchKeyEvent(new KeyEvent(1L, 1L, KeyEvent.ACTION_DOWN, keyCode, 0, meta, 1, 0));
        activity.dispatchKeyEvent(new KeyEvent(1L, 2L, KeyEvent.ACTION_UP, keyCode, 0, meta, 1, 0));
        return down;
    }

    @Test
    public void ctrlShiftVPastesWhereTypingGoes() {
        assertTrue(press(KeyEvent.KEYCODE_V, CTRL | SHIFT));
        assertEquals("maps", host.offered.toString());
    }

    @Test
    public void aCombinationOfTheUsersOwnRunsThereToo() {
        bind("map ctrl+f11 clipboard.paste\n");
        assertTrue(press(KeyEvent.KEYCODE_F11, CTRL));
        assertEquals("maps", host.offered.toString());
    }

    @Test
    public void theSecondKeyOfACombinationIsNotTyped() {
        bind("map ctrl+alt+f11>p clipboard.paste\n");
        assertTrue(press(KeyEvent.KEYCODE_F11, CTRL | ALT));
        assertTrue(press(KeyEvent.KEYCODE_P, 0));
        assertEquals("maps", host.offered.toString());
    }

    @Test
    public void aKeyNothingIsBoundToIsLeftToTyping() {
        assertFalse(press(KeyEvent.KEYCODE_F12, CTRL));
        assertFalse(host.viewClient.consumeStrokeWithNoTerminal(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A)));
        assertEquals("", host.offered.toString());
    }
}
