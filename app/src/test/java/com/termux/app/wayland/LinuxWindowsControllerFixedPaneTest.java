package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.ComponentName;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;

/**
 * A fixed-size Linux window in a tile (a pane of the tiling desktop) is shown at its own size,
 * centred, and scaled down only when it is bigger than the tile; a resizable one fills its tile.
 * Seen on pong with gtk3-demo's Entry Buffer, stretched over a 1036x1240 tile.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerFixedPaneTest {

    private static final int FIXED_FLAGS = ILinuxWindows.WINDOW_CLASS_FIXED << ILinuxWindows.WINDOW_CLASS_SHIFT;
    private static final int TILE_W = 1036;
    private static final int TILE_H = 1240;

    private final Application app = ApplicationProvider.getApplicationContext();
    private LinuxWindowsController controller;
    private ILinuxWindowsCallback callback;

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void attach() {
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
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                if (method.getName().equals("iconLookup")) return LinuxWindowIcons.Lookup.NONE;
                return zero(method.getReturnType());
            });
        controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        assertNotNull("the controller listens to the host", callback);
    }

    private void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Opens window {@code id} with {@code flags} and takes it into a tile laid out at the tile's size. */
    private FrameLayout tileOf(long id, int flags) throws Exception {
        callback.onWindowCreated(id, "Entry Buffer", "gtk3-demo", 1234, flags, 0L);
        idle();
        LinuxWindowPageView frame = controller.takeIntoPane(id, true);
        assertNotNull(frame);
        layOut(frame);
        return frame.slot();
    }

    private void layOut(View frame) {
        frame.measure(View.MeasureSpec.makeMeasureSpec(TILE_W, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(TILE_H, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, TILE_W, TILE_H);
        idle();
    }

    private static FrameLayout.LayoutParams lp(FrameLayout slot) {
        return (FrameLayout.LayoutParams) slot.getChildAt(0).getLayoutParams();
    }

    @Test
    public void aFixedWindowInATileIsCentredAtItsOwnSize() throws Exception {
        FrameLayout slot = tileOf(5L, FIXED_FLAGS);
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", 954, 396);
        idle();
        View v = slot.getChildAt(0);
        assertEquals(954, lp(slot).width);
        assertEquals(396, lp(slot).height);
        assertEquals(Gravity.CENTER, lp(slot).gravity);
        assertEquals(1f, v.getScaleX(), 0f);
        assertEquals(1f, v.getScaleY(), 0f);
    }

    @Test
    public void aFixedWindowBiggerThanItsTileIsScaledDownWhole() throws Exception {
        FrameLayout slot = tileOf(5L, FIXED_FLAGS);
        int w = slot.getWidth() * 2;
        callback.onWindowChanged(5L, "Entry Buffer", "gtk3-demo", w, 100);
        idle();
        View v = slot.getChildAt(0);
        assertEquals(w, lp(slot).width);
        assertEquals(0.5f, v.getScaleX(), 0.001f);
        assertEquals(0.5f, v.getScaleY(), 0.001f);
    }

    /** What must not change: a resizable window fills its tile whatever it drew. */
    @Test
    public void aMainWindowInATileFillsIt() throws Exception {
        FrameLayout slot = tileOf(6L, 0);
        callback.onWindowChanged(6L, "Demo", "gtk3-demo", 954, 396);
        idle();
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, lp(slot).width);
        assertEquals(FrameLayout.LayoutParams.MATCH_PARENT, lp(slot).height);
        assertEquals(1f, slot.getChildAt(0).getScaleX(), 0f);
    }
}
