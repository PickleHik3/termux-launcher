package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.StackAxis;
import org.junit.Test;

/** Where a thumb switcher step lands: neighbouring place or window, edges stop, no wrap. */
public class ThumbStepsTest {

    /** Home, Workspace 1, 2 and the waiting one; each place's focused window. */
    private static final ThumbSteps.Focus FOCUS = place -> place == 2 ? 1 : place == 3 ? -1 : 0;

    @Test
    public void upIsThePlaceAboveAndDownThePlaceBelow() {
        ThumbSteps.Target up = ThumbSteps.of(JoystickSteps.Dir.UP, 1, 4, 0, 2, FOCUS);
        assertEquals(0, up.place);
        assertTrue(up.moved);
        assertTrue(up.placeChanged);
        ThumbSteps.Target down = ThumbSteps.of(JoystickSteps.Dir.DOWN, 1, 4, 0, 2, FOCUS);
        assertEquals(2, down.place);
        assertEquals("lands on that place's focused window", 1, down.window);
    }

    @Test
    public void placeEdgesStop() {
        ThumbSteps.Target top = ThumbSteps.of(JoystickSteps.Dir.UP, 0, 4, 0, 2, FOCUS);
        assertEquals(0, top.place);
        assertFalse(top.moved);
        ThumbSteps.Target end = ThumbSteps.of(JoystickSteps.Dir.DOWN, 3, 4, -1, 0, FOCUS);
        assertEquals(3, end.place);
        assertFalse(end.moved);
    }

    @Test
    public void leftAndRightArePreviousAndNextWindowInThePlace() {
        ThumbSteps.Target right = ThumbSteps.of(JoystickSteps.Dir.RIGHT, 1, 4, 0, 3, FOCUS);
        assertEquals(1, right.place);
        assertEquals(1, right.window);
        assertTrue(right.moved);
        assertFalse(right.placeChanged);
        assertEquals(0, ThumbSteps.of(JoystickSteps.Dir.LEFT, 1, 4, 1, 3, FOCUS).window);
    }

    @Test
    public void windowEdgesStopAndNothingWraps() {
        assertFalse(ThumbSteps.of(JoystickSteps.Dir.LEFT, 1, 4, 0, 3, FOCUS).moved);
        assertFalse(ThumbSteps.of(JoystickSteps.Dir.RIGHT, 1, 4, 2, 3, FOCUS).moved);
        assertFalse("an empty place has no window to step to",
            ThumbSteps.of(JoystickSteps.Dir.RIGHT, 3, 4, -1, 0, FOCUS).moved);
    }

    @Test
    public void fromNoWindowRightEntersFirstAndLeftEntersLast() {
        assertEquals(0, ThumbSteps.window(-1, 3, 1));
        assertEquals(2, ThumbSteps.window(-1, 3, -1));
        assertEquals(-1, ThumbSteps.window(-1, 0, 1));
    }

    @Test
    public void noneMovesNothing() {
        assertFalse(ThumbSteps.of(JoystickSteps.Dir.NONE, 1, 4, 0, 3, FOCUS).moved);
    }

    @Test
    public void besideLeftAndRightWalkWindowsThenPlaces() {
        StackAxis beside = StackAxis.BESIDE;
        ThumbSteps.Target within = ThumbSteps.of(JoystickSteps.Dir.RIGHT, 1, 4, 0, 2, FOCUS, beside);
        assertEquals(1, within.window);
        assertFalse(within.placeChanged);
        ThumbSteps.Target next = ThumbSteps.of(JoystickSteps.Dir.RIGHT, 1, 4, 1, 2, FOCUS, beside);
        assertTrue(next.placeChanged);
        assertEquals(2, next.place);
        ThumbSteps.Target previous = ThumbSteps.of(JoystickSteps.Dir.LEFT, 1, 4, 0, 2, FOCUS, beside);
        assertTrue(previous.placeChanged);
        assertEquals(0, previous.place);
        assertFalse("up does nothing", ThumbSteps.of(JoystickSteps.Dir.UP, 1, 4, 0, 2, FOCUS, beside).moved);
        assertFalse("nothing before Home", ThumbSteps.of(JoystickSteps.Dir.LEFT, 0, 4, 0, 0, FOCUS, beside).moved);
    }

    @Test
    public void belowIsUnchangedByTheAxisOverload() {
        ThumbSteps.Target down = ThumbSteps.of(JoystickSteps.Dir.DOWN, 1, 4, 0, 2, FOCUS, StackAxis.BELOW);
        assertEquals(2, down.place);
    }
}
