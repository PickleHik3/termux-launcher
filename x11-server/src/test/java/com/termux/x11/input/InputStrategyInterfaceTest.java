package com.termux.x11.input;

import static org.junit.Assert.assertEquals;

import android.view.MotionEvent;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** A button a hold pressed comes up when its touch ends, however it ends. */
@RunWith(RobolectricTestRunner.class)
public class InputStrategyInterfaceTest {

    private final List<String> wire = new ArrayList<>();
    private InputEventSender sender;

    @Before
    public void setUp() {
        sender = new InputEventSender(null, (InputStub) Proxy.newProxyInstance(InputStub.class.getClassLoader(),
            new Class<?>[]{InputStub.class}, (proxy, m, args) -> {
                if (m.getName().equals("sendMouseEvent")) wire.add(args[2] + ((boolean) args[3] ? " down" : " up"));
                return null;
            }));
    }

    @Test
    public void theTrackpadsHeldButtonComesUpAtALiftAndAtACancel() {
        endsWithTheTouch(new InputStrategyInterface.TrackpadInputStrategy(sender));
    }

    @Test
    public void theSimulatedMousesHeldButtonComesUpAtALiftAndAtACancel() {
        endsWithTheTouch(new InputStrategyInterface.SimulatedTouchInputStrategy(new RenderData(), sender,
            RuntimeEnvironment.getApplication()));
    }

    private void endsWithTheTouch(InputStrategyInterface strategy) {
        for (int end : new int[]{MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL}) {
            wire.clear();
            send(strategy, MotionEvent.ACTION_DOWN);
            strategy.onPressAndHold(InputStub.BUTTON_LEFT, false);
            send(strategy, MotionEvent.ACTION_MOVE);
            assertEquals(List.of("1 down"), wire);
            send(strategy, end);
            assertEquals(List.of("1 down", "1 up"), wire);
            send(strategy, end);
            assertEquals("it comes up once", List.of("1 down", "1 up"), wire);
        }
    }

    private static void send(InputStrategyInterface strategy, int action) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, 10f, 10f, 0);
        strategy.onMotionEvent(event);
        event.recycle();
    }
}
