package com.termux.x11.input;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.termux.x11.LorieHost;
import com.termux.x11.LorieView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A touchpad that speaks as a mouse with a finger (Samsung DeX, some keyboards): each button it presses in the display comes
 * up when its touch ends, however it ends.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, instrumentedPackages = {"com.termux.x11"})
public class DexTouchpadButtonTest {
    /** How DeX marks the touch of a tap followed by a drag. */
    private static final int DRAG = 0x4000000;

    /** XI_TouchEnd, as the X server counts its events. */
    private static final int TOUCH_END = 20;

    private final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
    private final LorieHost host = new LorieHost(activity, new LorieHost.Callbacks() { });
    private final List<String> wire = new ArrayList<>();
    private LorieView view;
    private TouchInputHandler handler;

    @Before
    public void setUp() {
        view = new LorieView(activity, null);
        host.setLorieView(view);
        handler = new TouchInputHandler(host, new InputEventSender(null, (InputStub) Proxy.newProxyInstance(
            InputStub.class.getClassLoader(), new Class<?>[]{InputStub.class}, (proxy, m, args) -> {
                if (m.getName().equals("sendMouseEvent") && (int) args[2] != InputStub.BUTTON_UNDEFINED)
                    wire.add(args[2] + ((boolean) args[3] ? " down" : " up"));
                if (m.getName().equals("sendTouchEvent")) wire.add("finger " + args[1] + " " + args[0]);
                return null;
            })));
    }

    @After
    public void tearDown() {
        handler.onDestroy();
        host.release();
    }

    private void send(int action, int buttons, int flags) {
        MotionEvent.PointerProperties who = new MotionEvent.PointerProperties();
        who.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords where = new MotionEvent.PointerCoords();
        where.x = where.y = 20f;
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, new MotionEvent.PointerProperties[]{who},
            new MotionEvent.PointerCoords[]{where}, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, flags);
        handler.handleTouchEvent(view, view, event);
        event.recycle();
    }

    /** The same for a mouse or a finger on the screen, handed over by the window the display stands in. */
    private void hand(ViewGroup room, int action, int tool, int source, int buttons) {
        MotionEvent.PointerProperties who = new MotionEvent.PointerProperties();
        who.id = 0;
        who.toolType = tool;
        MotionEvent.PointerCoords where = new MotionEvent.PointerCoords();
        where.x = where.y = 20f;
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, new MotionEvent.PointerProperties[]{who},
            new MotionEvent.PointerCoords[]{where}, 0, buttons, 1f, 1f, 0, 0, source, 0);
        room.dispatchTouchEvent(event);
        event.recycle();
    }

    private static void later() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void aFingersButtonComesUpAtALiftAndAtACancel() {
        for (int end : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            wire.clear();
            send(MotionEvent.ACTION_DOWN, 0, 0);
            send(MotionEvent.ACTION_MOVE, 0, 0);
            assertEquals(List.of("1 down"), wire);
            send(end, 0, 0);
            assertEquals(List.of("1 down", "1 up"), wire);
        }
    }

    @Test
    public void aDragsButtonComesUpAtALiftAndAtACancel() {
        for (int end : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            wire.clear();
            send(MotionEvent.ACTION_DOWN, 0, DRAG);
            later();
            send(MotionEvent.ACTION_MOVE, 0, DRAG);
            assertEquals(List.of("1 down"), wire);
            send(end, 0, end == MotionEvent.ACTION_UP ? DRAG : 0);
            later();
            assertEquals(List.of("1 down", "1 up"), wire);
        }
    }

    @Test
    public void aPressedButtonComesUpAtACancel() {
        send(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY, 0);
        assertEquals(List.of("3 down"), wire);
        send(MotionEvent.ACTION_CANCEL, 0, 0);
        assertEquals(List.of("3 down", "3 up"), wire);
    }

    /** A view that leaves the window mid-touch gets a cancel Android makes up, which says nothing of the device. */
    @Test
    public void whatIsHeldComesUpWhenTheDisplayLeavesTheWindow() {
        FrameLayout room = new FrameLayout(activity);
        activity.setContentView(room);
        view.setOnTouchListener((v, event) -> handler.handleTouchEvent(view, view, event));
        handler.setInputMode(TouchInputHandler.InputMode.TOUCH);
        int[][] kinds = {
            {MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_PRIMARY},
            {MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_SECONDARY},
            {MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_MOUSE, 0},
            {MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_TOUCHSCREEN, 0}};
        for (int[] kind : kinds) {
            room.addView(view, 100, 100);
            room.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            room.layout(0, 0, 100, 100);
            wire.clear();
            hand(room, MotionEvent.ACTION_DOWN, kind[0], kind[1], kind[2]);
            hand(room, MotionEvent.ACTION_MOVE, kind[0], kind[1], kind[2]);
            String pressed = wire.toString();
            assertEquals(pressed, true, wire.size() > 0 && !pressed.contains("up") && !pressed.contains("finger 0 " + TOUCH_END));
            room.removeView(view);
            later();
            String last = wire.get(wire.size() - 1);
            assertEquals(wire.toString(), true, last.endsWith(" up") || last.equals("finger 0 " + TOUCH_END));
            int said = wire.size();
            hand(room, MotionEvent.ACTION_UP, kind[0], kind[1], 0);
            assertEquals("it comes up once", said, wire.size());
        }
    }

    /** Touches of every kind, each ended at a random step: no button is down once no finger is. */
    @Test
    public void noButtonStaysDownAfterAnyTouch() {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed);
            wire.clear();
            StringBuilder said = new StringBuilder("seed " + seed + ":");
            for (int touch = 0; touch < 6; touch++) {
                int flags = random.nextBoolean() ? DRAG : 0;
                int button = new int[]{0, 0, MotionEvent.BUTTON_PRIMARY, MotionEvent.BUTTON_SECONDARY}[random.nextInt(4)];
                send(MotionEvent.ACTION_DOWN, button, flags);
                if (random.nextBoolean()) later();
                if (button != 0 && random.nextBoolean()) send(MotionEvent.ACTION_BUTTON_PRESS, button, flags);
                for (int moves = random.nextInt(3); moves > 0; moves--) send(MotionEvent.ACTION_MOVE, button, flags);
                boolean taken = random.nextBoolean();
                if (!taken && button != 0 && random.nextBoolean()) send(MotionEvent.ACTION_BUTTON_RELEASE, 0, flags);
                send(taken ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, 0, taken ? 0 : flags);
                later();
                said.append(' ').append(flags == 0 ? "tap" : "drag").append(button).append(taken ? " taken" : " lifted");
                for (int each : new int[]{InputStub.BUTTON_LEFT, InputStub.BUTTON_RIGHT}) {
                    int last = Math.max(wire.lastIndexOf(each + " down"), wire.lastIndexOf(each + " up"));
                    assertEquals(said + " " + wire, true, last < 0 || wire.get(last).endsWith("up"));
                }
            }
        }
    }
}
