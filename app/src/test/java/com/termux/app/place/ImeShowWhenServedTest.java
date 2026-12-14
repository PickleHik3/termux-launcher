package com.termux.app.place;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayDeque;

/**
 * The search's keyboard is shown once Android serves the field, not before: a show asked for
 * while the window still held the keyboard off was refused, and the Layout table's search took up
 * to three taps on pong (2026-12-12).
 */
public class ImeShowWhenServedTest {

    private long now;

    private final class FakeField implements ImeShowWhenServed.Field {
        boolean wanted = true;
        /** The step on which the field becomes served; -1 never. */
        int servedFrom = 0;
        int checks;
        int shows;
        /** How many asks are refused before one is taken. */
        int refused;
        /** The keyboard shows once an ask is taken and this many steps have run after it; -1 never. */
        int showsAfter = 0;
        int stepsSinceTaken = -1;
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();

        @Override public boolean wanted() { return wanted; }
        @Override public boolean served() { int at = checks++; return servedFrom >= 0 && at >= servedFrom; }
        @Override public boolean shown() {
            if (stepsSinceTaken < 0 || showsAfter < 0) return false;
            return stepsSinceTaken++ >= showsAfter;
        }
        @Override public boolean show() {
            shows++;
            if (shows <= refused) return false;
            stepsSinceTaken = 0;
            return true;
        }
        @Override public void later(@NonNull Runnable step, long delayMs) { queue.add(() -> { now += delayMs; step.run(); }); }

        void runAll() {
            while (!queue.isEmpty()) queue.poll().run();
        }
    }

    @Test
    public void aServedFieldIsShownAtOnceAndAskedOnlyOnce() {
        FakeField field = new FakeField();
        field.showsAfter = 3;
        ImeShowWhenServed.start(field, () -> now);
        assertEquals(1, field.shows);
        field.runAll();
        assertEquals("taken: not asked again while it comes up", 1, field.shows);
        assertEquals("no more steps once it shows", 0, field.queue.size());
    }

    /** Review 12-12: an ask refused even once served is made again. */
    @Test
    public void aRefusedAskIsMadeAgain() {
        FakeField field = new FakeField();
        field.refused = 2;
        ImeShowWhenServed.start(field, () -> now);
        field.runAll();
        assertEquals(3, field.shows);
    }

    @Test
    public void aKeyboardAlreadyUpIsLeftAlone() {
        FakeField field = new FakeField();
        field.stepsSinceTaken = 0;
        ImeShowWhenServed.start(field, () -> now);
        assertEquals(0, field.shows);
        assertEquals(0, field.queue.size());
    }

    @Test
    public void aFieldNotYetServedIsShownOnTheStepItIsServedAndOnlyThen() {
        FakeField field = new FakeField();
        field.servedFrom = 3;
        ImeShowWhenServed.start(field, () -> now);
        assertEquals("not shown while refused", 0, field.shows);
        field.runAll();
        assertEquals(1, field.shows);
        assertEquals(4, field.checks);
    }

    @Test
    public void aFieldNeverServedStopsAtTheBackstop() {
        FakeField field = new FakeField();
        field.servedFrom = -1;
        ImeShowWhenServed.start(field, () -> now);
        field.runAll();
        assertEquals(0, field.shows);
        long step = ImeShowWhenServed.STEP_MS;
        long steps = (SystemImeRide.BACKSTOP_MS + step - 1) / step;
        assertEquals("one check now and one a step until the backstop has passed", steps + 1, field.checks);
        assertEquals("then no more", 0, field.queue.size());
    }

    @Test
    public void aFieldThatGaveTheKeyboardBackIsNotShown() {
        FakeField field = new FakeField();
        field.servedFrom = 2;
        ImeShowWhenServed.start(field, () -> now);
        field.wanted = false;
        field.runAll();
        assertEquals(0, field.shows);
        assertEquals("no further checks", 1, field.checks);
    }
}
