package com.termux.app.place;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The landing lays the place out once: the second pass on the same inputs is skipped. */
public class PlaceLayoutPassGateTest {

    private static final PlaceLayout LAYOUT = LayoutFixtures.HOME;

    @Test
    public void aSecondPassOnTheSameInputsInOneSettleIsRedundant() {
        PlaceLayoutPassGate gate = new PlaceLayoutPassGate();
        gate.begin();
        assertFalse("nothing has run yet", gate.redundant(LAYOUT, 3, 7L));
        gate.ran(LAYOUT, 3, 7L);
        assertTrue(gate.redundant(LAYOUT, 3, 7L));
    }

    @Test
    public void anyInputThatMovedRunsThePass() {
        PlaceLayoutPassGate gate = new PlaceLayoutPassGate();
        gate.begin();
        gate.ran(LAYOUT, 3, 7L);
        assertFalse(gate.redundant(LAYOUT, 4, 7L));
        assertFalse(gate.redundant(LAYOUT, 3, 8L));
        assertFalse(gate.redundant(LayoutFixtures.FLOATING_KEYBOARD.window, 3, 7L));
    }

    @Test
    public void aPassOutsideASettleIsNeverRedundantAndNothingCarriesToTheNextSettle() {
        PlaceLayoutPassGate gate = new PlaceLayoutPassGate();
        gate.ran(LAYOUT, 3, 7L);
        assertFalse("no settle is open", gate.redundant(LAYOUT, 3, 7L));
        gate.begin();
        gate.ran(LAYOUT, 3, 7L);
        gate.end();
        gate.begin();
        assertFalse("a new settle starts with no pass behind it",
            gate.redundant(LAYOUT, 3, 7L));
    }
}
