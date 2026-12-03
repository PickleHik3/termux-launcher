package com.termux.app.controlbar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The handle's long press: fires once, not after the finger moved past the slop, never with a tap or a drag. */
public class HandleLongPressTest {

    private static final float SLOP = 8f;

    @Test
    public void aStillFingerFiresOnceWhenTheTimeIsUp() {
        HandleLongPress press = new HandleLongPress();
        press.arm();
        press.moved(2f, 3f, SLOP);
        assertTrue(press.fire());
        assertTrue(press.fired());
        assertFalse("once", press.fire());
    }

    @Test
    public void aFingerPastTheSlopNeverFires() {
        HandleLongPress press = new HandleLongPress();
        press.arm();
        press.moved(0f, -SLOP - 1f, SLOP);
        assertFalse(press.fire());
        assertFalse(press.fired());
        // Coming back inside does not bring it back.
        press.moved(0f, 0f, SLOP);
        assertFalse(press.fire());
    }

    @Test
    public void aSidewaysDragPastTheSlopNeverFires() {
        HandleLongPress press = new HandleLongPress();
        press.arm();
        press.moved(SLOP + 1f, 0f, SLOP);
        assertFalse(press.fire());
    }

    @Test
    public void aTapReleasedBeforeTheTimeNeverFires() {
        HandleLongPress press = new HandleLongPress();
        press.arm();
        press.cancel();
        assertFalse(press.fire());
        assertFalse(press.fired());
    }

    @Test
    public void aFiredPressStaysFiredUntilTheNextDown() {
        HandleLongPress press = new HandleLongPress();
        press.arm();
        assertTrue(press.fire());
        press.moved(100f, 100f, SLOP);
        press.cancel();
        assertTrue("its release is no tap and no drag", press.fired());
        press.arm();
        assertFalse("a new press starts unfired", press.fired());
    }

    @Test
    public void aTimerWithNoPressArmedDoesNothing() {
        assertFalse(new HandleLongPress().fire());
    }
}
