package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.page.PageHost;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;

/** A Linux app's text field raises the launcher's keyboard only while "keyboard pops up" is on. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerTextFieldTest {

    private final Application app = ApplicationProvider.getApplicationContext();
    private ILinuxWindowsCallback callback;
    private LinuxWindowsController controller;
    private com.termux.app.terminal.inappkeyboard.TerminalKeyEventHandler.KeyValueInterceptor keys;
    private boolean followsText = true;
    private int raises;
    private int lowers;

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void attach() throws Exception {
        Binder binder = new Binder();
        ILinuxWindows windows = (ILinuxWindows) Proxy.newProxyInstance(
            ILinuxWindows.class.getClassLoader(), new Class<?>[] {ILinuxWindows.class},
            (proxy, method, args) -> {
                if (method.getName().equals("addCallback")) callback = (ILinuxWindowsCallback) args[0];
                if (method.getName().equals("asBinder")) return binder;
                return zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(
            new ComponentName(app, LinuxWindowsService.class), binder);
        PageHost pages = new PageHost() {
            @Override public void fieldFocusChanged(boolean focused) { if (focused) raises++; }
            @Override public boolean launcherKeyboard() { return true; }
            @Override public boolean lowerKeyboard() { lowers++; return true; }
            @Override public boolean keyboardUp() { return raises > lowers; }
            @Override public boolean fieldsRaiseKeyboard() { return followsText; }
        };
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "iconLookup": return LinuxWindowIcons.Lookup.NONE;
                    case "pageHost": return pages;
                    default: return zero(method.getReturnType());
                }
            });
        controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        assertNotNull(callback);
        callback.onWindowCreated(8L, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        LinuxWindowPageView frame = controller.takeIntoPane(8L);
        keys = frame.typingKeys();
        controller.setPaneFocus(8L);
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aFieldTakingFocusRaisesTheKeyboardWhenTheSettingIsOn() throws Exception {
        callback.onTextInput(8L, true, 0, 0);
        idle();
        assertEquals(1, raises);
        callback.onTextInput(8L, false, 0, 0);
        idle();
        assertEquals("the keyboard the field raised goes down with it", 1, lowers);
    }

    /**
     * The space bar's palette swipe (a tool: key) and the keyboard's own keys go on to the
     * launcher while a Linux window is focused, as over the Display; what is typed goes to the app.
     */
    @Test
    public void theLaunchersKeysPassAFocusedWindowAndTypedKeysDoNot() {
        assertFalse(keys.interceptKeyValue(
            juloo.keyboard2.KeyValue.makeLauncherToolKey("app.command_palette", "p", 0), false, false, false));
        assertFalse(keys.interceptKeyValue(
            juloo.keyboard2.KeyValue.getKeyByName("config"), false, false, false));
        assertTrue(keys.interceptKeyValue(
            juloo.keyboard2.KeyValue.makeCharKey('a'), false, false, false));
    }

    @Test
    public void aFieldTakingFocusRaisesNothingWhenTheSettingIsOff() throws Exception {
        followsText = false;
        callback.onTextInput(8L, true, 0, 0);
        idle();
        assertEquals(0, raises);
        callback.onTextInput(8L, false, 0, 0);
        idle();
        assertEquals(0, lowers);
    }
}
