package com.termux.app.launcher.items.carry;

import com.termux.app.launcher.items.carry.Carry.Effect;
import com.termux.app.launcher.items.carry.Carry.Release;
import com.termux.app.launcher.items.carry.Carry.State;

import org.junit.Test;

import java.util.function.Function;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Every transition of the one carry (one-item-model spec section 5.2), as a table. */
public class CarryTest {

    /** A carry brought to {@code from}, an event, and what must follow. */
    private static final class Row {
        final String name;
        final Function<Carry, Effect> setUp;
        final Function<Carry, Effect> event;
        final Effect effect;
        final State to;

        Row(String name, Function<Carry, Effect> setUp, Function<Carry, Effect> event,
            Effect effect, State to) {
            this.name = name;
            this.setUp = setUp;
            this.event = event;
            this.effect = effect;
            this.to = to;
        }
    }

    private static Effect pressed(Carry c) { return c.down(0, true, false, false); }
    private static Effect pressedEdit(Carry c) { return c.down(0, true, true, false); }
    private static Effect held(Carry c) { pressed(c); return c.longPress(); }
    private static Effect lifted(Carry c) { held(c); return c.move(true, true); }
    private static Effect carrying(Carry c) { lifted(c); return c.move(true, true); }
    private static Effect carryingPin(Carry c) {
        c.down(0, true, false, true);
        c.longPress();
        c.move(true, true);
        return c.move(true, true);
    }
    private static Effect armed(Carry c) { carrying(c); return c.mergeRested(true); }
    private static Effect withSecond(Carry c) { carrying(c); return c.pointerDown(1); }
    private static Effect dropping(Carry c) { carrying(c); return c.release(Release.TAKEN, false); }
    private static Effect flying(Carry c) { carrying(c); return c.release(Release.NOWHERE, false); }

    private static final Row[] ROWS = {
        new Row("down on item", c -> Effect.NONE, c -> c.down(0, true, false, false),
            Effect.NONE, State.PRESSED),
        new Row("down off items", c -> Effect.NONE, c -> c.down(0, false, false, false),
            Effect.NONE, State.IDLE),
        new Row("press then long press", CarryTest::pressed,
            Carry::longPress, Effect.OPEN_MENU, State.HELD),
        new Row("press up is a tap", CarryTest::pressed, c -> c.release(Release.NOWHERE, false),
            Effect.TAP, State.IDLE),
        new Row("press within slop stays", CarryTest::pressed, c -> c.move(false, false),
            Effect.NONE, State.PRESSED),
        new Row("press past slop, edit mode, lifts", CarryTest::pressedEdit,
            c -> c.move(true, false), Effect.LIFT, State.LIFTED),
        new Row("press past slop, no edit mode, lets go", CarryTest::pressed,
            c -> c.move(true, false), Effect.NONE, State.IDLE),
        new Row("held short of lift distance", CarryTest::held, c -> c.move(true, false),
            Effect.NONE, State.HELD),
        new Row("held past lift distance lifts", CarryTest::held, c -> c.move(true, true),
            Effect.LIFT, State.LIFTED),
        new Row("held up keeps menu", CarryTest::held, c -> c.release(Release.NOWHERE, false),
            Effect.NONE, State.IDLE),
        new Row("first frame carries", CarryTest::lifted, c -> c.move(true, true),
            Effect.HOVER, State.CARRYING),
        new Row("carrying move hovers", CarryTest::carrying, c -> c.move(true, true),
            Effect.HOVER, State.CARRYING),
        new Row("edge rest turns", CarryTest::carrying, Carry::edgeRested,
            Effect.TURN, State.CARRYING),
        new Row("merge rest arms", CarryTest::carrying, c -> c.mergeRested(true),
            Effect.ARM_MERGE, State.MERGE_ARMED),
        new Row("merge rest on unmergeable", CarryTest::carrying, c -> c.mergeRested(false),
            Effect.NONE, State.CARRYING),
        new Row("move off merge", CarryTest::armed, Carry::leftMerge,
            Effect.DISARM_MERGE, State.CARRYING),
        new Row("second tap on item picks", CarryTest::withSecond,
            c -> c.pointerUp(1, true, false, true, false), Effect.PICK, State.CARRYING),
        new Row("second tap on picked place unpicks", CarryTest::withSecond,
            c -> c.pointerUp(1, true, true, false, false), Effect.UNPICK, State.CARRYING),
        new Row("second tap on nothing", CarryTest::withSecond,
            c -> c.pointerUp(1, true, false, false, false), Effect.NONE, State.CARRYING),
        new Row("second swipe turns", CarryTest::withSecond,
            c -> c.pointerUp(1, false, false, false, true), Effect.TURN, State.CARRYING),
        new Row("up over a taker drops", CarryTest::carrying, c -> c.release(Release.TAKEN, false),
            Effect.DROP, State.DROPPING),
        new Row("armed up drops", CarryTest::armed, c -> c.release(Release.TAKEN, false),
            Effect.DROP, State.DROPPING),
        new Row("written drop ends", CarryTest::dropping, c -> c.dropped(true),
            Effect.NONE, State.IDLE),
        new Row("drop refused after all flies back", CarryTest::dropping, c -> c.dropped(false),
            Effect.FLY_BACK, State.FLYING_BACK),
        new Row("one dock pin up nowhere unpins", CarryTest::carryingPin,
            c -> c.release(Release.NOWHERE, false), Effect.UNPIN, State.DROPPING),
        new Row("one dock pin up on a refuser flies back", CarryTest::carryingPin,
            c -> c.release(Release.REFUSED, false), Effect.FLY_BACK, State.FLYING_BACK),
        new Row("up nowhere flies back", CarryTest::carrying,
            c -> c.release(Release.NOWHERE, false), Effect.FLY_BACK, State.FLYING_BACK),
        new Row("up refused flies back", CarryTest::carrying,
            c -> c.release(Release.REFUSED, false), Effect.FLY_BACK, State.FLYING_BACK),
        new Row("cancel flies back", CarryTest::carrying, Carry::cancel,
            Effect.FLY_BACK, State.FLYING_BACK),
        new Row("cancel a hold", CarryTest::held, Carry::cancel, Effect.NONE, State.IDLE),
        new Row("lost stream: a new down flies the old carry back", CarryTest::carrying,
            c -> c.down(0, true, false, false), Effect.FLY_BACK, State.PRESSED),
        new Row("landing ends the fly back", CarryTest::flying, c -> { c.landed(); return Effect.NONE; },
            Effect.NONE, State.IDLE),
    };

    @Test
    public void everyTransition() {
        for (Row row : ROWS) {
            Carry carry = new Carry();
            row.setUp.apply(carry);
            Effect effect = row.event.apply(carry);
            assertEquals(row.name, row.effect, effect);
            assertEquals(row.name, row.to, carry.state());
        }
    }

    @Test
    public void aSecondFingerCountsWhereverItLands() {
        // The surface passes any finger of the window's stream: the carry never asks where.
        Carry carry = new Carry();
        carrying(carry);
        assertEquals(Effect.NONE, carry.pointerDown(5));
        assertEquals(5, carry.secondFinger());
        assertEquals(Effect.PICK, carry.pointerUp(5, true, false, true, false));
        assertEquals(-1, carry.secondFinger());
    }

    @Test
    public void aSecondFingerBeforeTheLiftIsNotTaken() {
        Carry carry = new Carry();
        held(carry);
        carry.pointerDown(1);
        assertEquals(-1, carry.secondFinger());
        assertEquals(Effect.NONE, carry.pointerUp(1, true, false, true, false));
    }

    @Test
    public void onlyTheFirstExtraFingerIsTheSecond() {
        Carry carry = new Carry();
        carrying(carry);
        carry.pointerDown(1);
        carry.pointerDown(2);
        assertEquals(1, carry.secondFinger());
        assertEquals(Effect.NONE, carry.pointerUp(2, true, false, true, false));
    }

    @Test
    public void theRestOfTheStreamIsSwallowedAfterTheCarrierLifts() {
        Carry carry = new Carry();
        withSecond(carry);
        assertEquals(Effect.DROP, carry.release(Release.TAKEN, true));
        assertTrue(carry.swallowing());
        // The second finger lifting later does nothing.
        assertEquals(Effect.NONE, carry.pointerUp(1, true, false, true, false));
        carry.streamEnded();
        assertFalse(carry.swallowing());
    }

    @Test
    public void aPressLiftedWithOtherFingersDownIsNoTap() {
        Carry carry = new Carry();
        pressed(carry);
        assertEquals(Effect.NONE, carry.release(Release.NOWHERE, true));
        assertTrue(carry.swallowing());
    }

    @Test
    public void aNewStreamEndsASwallow() {
        Carry carry = new Carry();
        withSecond(carry);
        carry.release(Release.TAKEN, true);
        carry.dropped(true);
        carry.down(0, false, false, false);
        assertFalse(carry.swallowing());
    }

    @Test
    public void liftedReportsEveryStateTheItemIsOffItsPlace() {
        Carry carry = new Carry();
        lifted(carry);
        assertTrue(carry.lifted());
        carry.move(true, true);
        assertTrue(carry.lifted());
        carry.mergeRested(true);
        assertTrue(carry.lifted());
        carry.release(Release.TAKEN, false);
        assertFalse(carry.lifted());
    }

    @Test
    public void endedKeepsASwallowGoingToTheStreamsEnd() {
        Carry carry = new Carry();
        withSecond(carry);
        carry.release(Release.NOWHERE, true);
        carry.ended();
        assertEquals(State.IDLE, carry.state());
        assertTrue(carry.swallowing());
        assertEquals(-1, carry.carrier());
    }

    @Test
    public void aFailedLiftEndsThePress() {
        Carry carry = new Carry();
        lifted(carry);
        carry.liftFailed();
        assertEquals(State.IDLE, carry.state());
    }
}
