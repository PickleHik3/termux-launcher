package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** What a Linux window gets for being in a tile of the desktop: the screen, the clipboard, its launches. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerTileTest {

    private static final long ID = 8L;

    private final Application app = ApplicationProvider.getApplicationContext();
    private final ClipboardManager clipboard = (ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
    private ILinuxWindowsCallback callback;
    private LinuxWindowsController controller;
    private boolean screenOn;
    /** Android's text, as the host was told it. */
    private final List<String> crossed = new ArrayList<>();
    private final List<Long> goneTo = new ArrayList<>();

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
                if (method.getName().equals("setClipboardText")) crossed.add((String) args[0]);
                if (method.getName().equals("asBinder")) return binder;
                return zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(
            new ComponentName(app, LinuxWindowsService.class), binder);
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "iconLookup": return LinuxWindowIcons.Lookup.NONE;
                    case "pageHost": return com.termux.app.page.PageHost.NONE;
                    case "keepScreenOn": screenOn = (Boolean) args[0]; return null;
                    case "goToWindow": goneTo.add((Long) args[0]); return null;
                    default: return zero(method.getReturnType());
                }
            });
        controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        assertNotNull(callback);
        callback.onWindowCreated(ID, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** The window's frame, on screen as its tile shows it. */
    @NonNull
    private LinuxWindowPageView tile() {
        LinuxWindowPageView frame = controller.takeIntoPane(ID, true);
        assertNotNull(frame);
        frame.onVisibilityAggregated(true);
        return frame;
    }

    private void copy(@NonNull String text) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text));
        idle();
    }

    @Test
    public void aVideoInAShownTileKeepsTheScreenOnUntilTheTileIsHidden() throws Exception {
        LinuxWindowPageView tile = tile();
        callback.onIdleInhibit(ID, true);
        idle();
        assertTrue(screenOn);
        tile.onVisibilityAggregated(false);
        assertFalse("a window nobody sees lets the screen sleep", screenOn);
        tile.onVisibilityAggregated(true);
        assertTrue(screenOn);
        callback.onIdleInhibit(ID, false);
        idle();
        assertFalse(screenOn);
    }

    @Test
    public void androidsTextReachesTheLinuxAppThatHasTheKeysAndNoOther() {
        tile();
        copy("before");
        assertEquals("nothing is read for a window the user is not in", Collections.emptyList(), crossed);
        controller.setPaneFocus(ID);
        assertEquals(Collections.singletonList("before"), crossed);
        copy("while in it");
        assertEquals(Arrays.asList("before", "while in it"), crossed);
        controller.setPaneFocus(0L);
        copy("after");
        assertEquals(Arrays.asList("before", "while in it"), crossed);
    }

    /** The host stops with its last window and forgets its clipboard. */
    @Test
    public void aHostThatStartsAgainIsToldTheSameTextAgain() throws Exception {
        tile();
        copy("kept");
        controller.setPaneFocus(ID);
        callback.onHostState(ILinuxWindows.STATE_STOPPED, "");
        idle();
        callback.onWindowCreated(ID, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        tile();
        controller.setPaneFocus(ID);
        assertEquals(Arrays.asList("kept", "kept"), crossed);
    }

    @Test
    public void askingForAnOpenAppGoesToItsTile() {
        tile();
        assertTrue(controller.showWindow(ID));
        assertEquals(Collections.singletonList(ID), goneTo);
    }
}
