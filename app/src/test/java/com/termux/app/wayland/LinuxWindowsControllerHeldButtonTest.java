package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.os.Binder;
import android.os.Build;
import android.os.Looper;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.termux.app.page.PageHost;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Array;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** The button a mouse, or Trackpad's cursor, holds down in a Linux window comes up once, however its touch ends. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class LinuxWindowsControllerHeldButtonTest {
    private static final int SIZE = 400;

    private final Application app = ApplicationProvider.getApplicationContext();
    private final List<String> heard = new ArrayList<>();
    private ILinuxWindowsCallback callback;
    private LinuxWindowPageView pane;
    private FrameLayout room;

    private static Object zero(Class<?> type) {
        return type.isPrimitive() && type != void.class ? Array.get(Array.newInstance(type, 1), 0) : null;
    }

    @Before
    public void openAWindowInAPane() throws Exception {
        Binder binder = new Binder();
        ILinuxWindows windows = (ILinuxWindows) Proxy.newProxyInstance(
            ILinuxWindows.class.getClassLoader(), new Class<?>[] {ILinuxWindows.class},
            (proxy, method, args) -> {
                if (method.getName().equals("addCallback")) callback = (ILinuxWindowsCallback) args[0];
                if (method.getName().equals("asBinder")) return binder;
                if (method.getName().equals("pointer") && (int) args[1] == ILinuxWindows.POINTER_BUTTON_DOWN) heard.add("down " + args[2]);
                if (method.getName().equals("pointer") && (int) args[1] == ILinuxWindows.POINTER_BUTTON_UP) heard.add("up " + args[2]);
                return zero(method.getReturnType());
            });
        binder.attachInterface(windows, ILinuxWindows.DESCRIPTOR);
        shadowOf(app).setComponentNameAndServiceForBindService(new ComponentName(app, LinuxWindowsService.class), binder);
        LinuxWindowsController.Host host = (LinuxWindowsController.Host) Proxy.newProxyInstance(
            LinuxWindowsController.Host.class.getClassLoader(),
            new Class<?>[] {LinuxWindowsController.Host.class}, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "iconLookup": return LinuxWindowIcons.Lookup.NONE;
                    case "pageHost": return new PageHost() { @Override public void fieldFocusChanged(boolean focused) { } };
                    default: return zero(method.getReturnType());
                }
            });
        LinuxWindowsController controller = new LinuxWindowsController(app, host);
        controller.start();
        idle();
        callback.onWindowCreated(8L, "Demo", "gtk3-demo", 1234, 0, 0L);
        idle();
        pane = controller.takeIntoPane(8L);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        room = new FrameLayout(activity);
        activity.setContentView(room);
        stand();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void stand() {
        if (pane.getParent() == null) room.addView(pane, SIZE, SIZE);
        int size = View.MeasureSpec.makeMeasureSpec(SIZE, View.MeasureSpec.EXACTLY);
        room.measure(size, size);
        room.layout(0, 0, SIZE, SIZE);
    }

    private void mouse(View to, int action, int buttons) {
        MotionEvent.PointerProperties who = new MotionEvent.PointerProperties();
        who.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords where = new MotionEvent.PointerCoords();
        where.x = where.y = SIZE / 2f;
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, new MotionEvent.PointerProperties[] {who},
            new MotionEvent.PointerCoords[] {where}, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        to.dispatchTouchEvent(event);
        event.recycle();
    }

    /** Each button, and every way its touch ends: lifted, taken away, the pane gone, and the pane gone with Trackpad letting go after. */
    @Test
    public void aHeldButtonComesUpOnceHoweverItsTouchEnds() {
        int[][] buttons = {{MotionEvent.BUTTON_PRIMARY, ILinuxWindows.BTN_LEFT}, {MotionEvent.BUTTON_SECONDARY, ILinuxWindows.BTN_RIGHT},
            {MotionEvent.BUTTON_TERTIARY, ILinuxWindows.BTN_MIDDLE}};
        for (int seed = 0; seed < 200; seed++) {
            Random random = new Random(seed);
            int[] button = buttons[random.nextInt(3)];
            int end = random.nextInt(4);
            String said = "seed " + seed + ", button " + button[1] + ", " + new String[] {"lifted", "taken", "gone", "gone and let go"}[end];
            heard.clear();
            mouse(room, MotionEvent.ACTION_DOWN, button[0]);
            for (int moves = random.nextInt(4); moves > 0; moves--) mouse(room, MotionEvent.ACTION_MOVE, button[0]);
            assertEquals(said, List.of("down " + button[1]), heard);
            if (end < 2) {
                mouse(room, end == 0 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_CANCEL, 0);
            } else {
                room.removeView(pane);
                if (end == 3) mouse(pane, MotionEvent.ACTION_CANCEL, 0);
            }
            assertEquals(said, List.of("down " + button[1], "up " + button[1]), heard);
            stand();
        }
    }
}
