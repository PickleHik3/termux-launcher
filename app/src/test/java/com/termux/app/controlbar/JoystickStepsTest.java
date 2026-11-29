package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class JoystickStepsTest {

    private static JoystickSteps pressed() {
        JoystickSteps j = new JoystickSteps(16f, 8f);
        j.down(100f, 100f);
        return j;
    }

    @Test
    public void theDecidedNumbers() {
        assertEquals(16f, JoystickSteps.DEFLECT_DP, 0f);
        assertEquals(8f, JoystickSteps.REARM_DP, 0f);
        assertEquals(400L, JoystickSteps.REPEAT_DELAY_MS);
        assertEquals(300L, JoystickSteps.REPEAT_MS);
    }

    @Test
    public void aDeflectionPastSixteenStepsOnce() {
        JoystickSteps j = pressed();
        assertEquals(JoystickSteps.Dir.NONE, j.move(100f, 85f, 0L));
        assertEquals(JoystickSteps.Dir.UP, j.move(100f, 84f, 0L));
        assertEquals("held: no second step", JoystickSteps.Dir.NONE, j.move(100f, 60f, 10L));
        assertEquals(JoystickSteps.Dir.DOWN, pressed().move(100f, 120f, 0L));
        assertEquals(JoystickSteps.Dir.LEFT, pressed().move(80f, 105f, 0L));
        assertEquals(JoystickSteps.Dir.RIGHT, pressed().move(120f, 95f, 0L));
    }

    @Test
    public void returningWithinEightReArms() {
        JoystickSteps j = pressed();
        j.move(100f, 80f, 0L);
        assertEquals("between eight and sixteen: still held", JoystickSteps.Dir.NONE, j.move(100f, 90f, 5L));
        assertEquals(JoystickSteps.Dir.UP, j.held());
        j.move(100f, 94f, 6L);
        assertEquals(JoystickSteps.Dir.NONE, j.held());
        assertEquals(JoystickSteps.Dir.UP, j.move(100f, 80f, 7L));
    }

    @Test
    public void aHeldDeflectionRepeatsAfter400ThenEvery300() {
        JoystickSteps j = pressed();
        j.move(100f, 80f, 1000L);
        assertEquals(1400L, j.nextRepeatAt());
        assertEquals(JoystickSteps.Dir.NONE, j.repeat(1399L));
        assertEquals(JoystickSteps.Dir.UP, j.repeat(1400L));
        assertEquals(1700L, j.nextRepeatAt());
        assertEquals(JoystickSteps.Dir.NONE, j.repeat(1699L));
        assertEquals(JoystickSteps.Dir.UP, j.repeat(1700L));
        j.move(100f, 100f, 1750L);
        assertEquals("re-armed: nothing repeats", JoystickSteps.Dir.NONE, j.repeat(5000L));
        assertEquals(-1L, j.nextRepeatAt());
    }

    @Test
    public void swingingToAnotherWayStepsAtOnce() {
        JoystickSteps j = pressed();
        j.move(100f, 80f, 0L);
        assertEquals(JoystickSteps.Dir.LEFT, j.move(70f, 90f, 100L));
        assertEquals(500L, j.nextRepeatAt());
    }
}
