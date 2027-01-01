package com.termux.x11.input;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.view.InputDevice;
import android.view.MotionEvent;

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
