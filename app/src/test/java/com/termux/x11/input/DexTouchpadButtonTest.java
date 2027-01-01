package com.termux.x11.input;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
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
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowInputDevice;
import org.robolectric.shadows.ShadowInputEvent;
import org.robolectric.util.ReflectionHelpers;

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
                if (m.getName().equals("sendStylusEvent")) wire.add("pen " + ((int) args[2] > 0 ? "down" : "up"));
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
    private void hand(View room, int action, int tool, int source, int buttons) {
        MotionEvent.PointerProperties who = new MotionEvent.PointerProperties();
        who.id = 0;
        who.toolType = tool;
        MotionEvent.PointerCoords where = new MotionEvent.PointerCoords();
        where.x = where.y = 20f;
        where.pressure = action == MotionEvent.ACTION_UP ? 0f : 1f;
        MotionEvent event = MotionEvent.obtain(0, 0, action, 1, new MotionEvent.PointerProperties[]{who},
            new MotionEvent.PointerCoords[]{where}, 0, buttons, 1f, 1f, 0, 0, source, 0);
        InputDevice device = ShadowInputDevice.makeInputDeviceNamed("one");
        ReflectionHelpers.setField(device, "mMotionRanges", new ArrayList<>());
        ((ShadowInputEvent) Shadow.extract(event)).setDevice(device);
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

    /** Tool, source and button of each thing that can hold something in the display. */
    private static final int[][] KINDS = {
        {MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_PRIMARY},
        {MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_SECONDARY},
        {MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_MOUSE, 0},
        {MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_PRIMARY},
        {MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_TOUCHSCREEN, 0},
        {MotionEvent.TOOL_TYPE_STYLUS, InputDevice.SOURCE_STYLUS, 0}};

    private FrameLayout room() {
        FrameLayout room = new FrameLayout(activity);
        activity.setContentView(room);
        view.setOnTouchListener((v, event) -> handler.handleTouchEvent(view, view, event));
        handler.setInputMode(TouchInputHandler.InputMode.TOUCH);
        return room;
    }

    private void stand(FrameLayout room) {
        if (view.getParent() == null) room.addView(view, 100, 100);
        int size = View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY);
        room.measure(size, size);
        room.layout(0, 0, 100, 100);
    }

    /**
     * The view leaves its window, which gets it a cancel Android makes up; the launcher makes one up over it; or one is made from
     * the running event, its button still down. A gamepad's stick moves in between, and its own cancel is nobody's lift.
     */
    @Test
    public void whatIsHeldComesUpOnceHoweverItsTouchIsTaken() {
        FrameLayout room = room();
        for (int[] kind : KINDS) for (int end = 0; end < 3; end++) for (boolean stick : new boolean[]{false, true}) {
            String said = "tool " + kind[0] + " source " + kind[1] + " button " + kind[2] + " end " + end + " stick " + stick;
            stand(room);
            wire.clear();
            hand(room, MotionEvent.ACTION_DOWN, kind[0], kind[1], kind[2]);
            hand(room, MotionEvent.ACTION_MOVE, kind[0], kind[1], kind[2]);
            if (stick) {
                hand(view, MotionEvent.ACTION_MOVE, MotionEvent.TOOL_TYPE_UNKNOWN, InputDevice.SOURCE_JOYSTICK, 0);
                hand(view, MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN, InputDevice.SOURCE_JOYSTICK, 0);
            }
            assertEquals(said + " " + wire, 0, ups());
            assertEquals(said + " " + wire, true, !wire.isEmpty());
            if (end == 0) room.removeView(view);
            if (end == 1) hand(room, MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN, InputDevice.SOURCE_UNKNOWN, 0);
            if (end == 2) hand(room, MotionEvent.ACTION_CANCEL, kind[0], kind[1], kind[2]);
            later();
            assertEquals(said + " " + wire, 1, ups());
            hand(room, MotionEvent.ACTION_UP, kind[0], kind[1], 0);
            later();
            assertEquals(said + ", it comes up once " + wire, 1, ups());
        }
    }

    private int ups() {
        int ups = 0;
        for (String each : wire) if (each.endsWith(" up") || each.equals("finger 0 " + TOUCH_END)) ups++;
        return ups;
    }

    /** The launcher takes a finger for itself before its long press is due: none follows. */
    @Test
    public void noLongPressFollowsAFingerThatWasTaken() {
        FrameLayout room = room();
        handler.setInputMode(TouchInputHandler.InputMode.TRACKPAD);
        stand(room);
        for (boolean taken : new boolean[]{false, true}) {
            hand(room, MotionEvent.ACTION_DOWN, MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_TOUCHSCREEN, 0);
            if (taken) hand(room, MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_UNKNOWN, InputDevice.SOURCE_UNKNOWN, 0);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
            assertEquals(wire.toString(), taken ? 0 : 1, wire.size());
            hand(room, MotionEvent.ACTION_CANCEL, MotionEvent.TOOL_TYPE_FINGER, InputDevice.SOURCE_TOUCHSCREEN, 0);
            wire.clear();
        }
    }

    /** A captured mouse gets no cancel when the display leaves its window. */
    @Test
    public void theDisplayLetsGoAsItLeavesItsWindow() {
        FrameLayout room = room();
        stand(room);
        TouchInputHandler own = host.mInputHandler;
        host.mInputHandler = handler;
        handler.handleTouchEvent(view, view, MotionEvent.obtain(0, 0, MotionEvent.ACTION_BUTTON_PRESS, 1,
            new MotionEvent.PointerProperties[]{new MotionEvent.PointerProperties()}, new MotionEvent.PointerCoords[]{new MotionEvent.PointerCoords()},
            0, MotionEvent.BUTTON_PRIMARY, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE_RELATIVE, 0));
        assertEquals(List.of("1 down"), wire);
        room.removeView(view);
        assertEquals(List.of("1 down", "1 up"), wire);
        own.onDestroy();
    }

    /** The launcher is stopped, or the display moves to another pane: a new handler takes over. */
    @Test
    public void aHandlerThatIsReplacedLetsGoFirst() {
        FrameLayout room = room();
        stand(room);
        host.mInputHandler.onDestroy();
        host.mInputHandler = handler;
        hand(room, MotionEvent.ACTION_DOWN, MotionEvent.TOOL_TYPE_MOUSE, InputDevice.SOURCE_MOUSE, MotionEvent.BUTTON_PRIMARY);
        assertEquals(List.of("1 down"), wire);
        host.setLorieView(view);
        assertEquals(List.of("1 down", "1 up"), wire);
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
