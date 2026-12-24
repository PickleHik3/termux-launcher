package com.termux.app.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.JoystickSteps.Dir;
import com.termux.app.leader.Leader;
import com.termux.app.setup.GesturePractice.Exercise;
import com.termux.app.setup.GesturePractice.Move;
import com.termux.app.setup.GesturePractice.Place;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** What setup teaches is what the launcher answers to, under each layout, swipe direction and leader. */
public class GesturePracticeTest {

    private static GesturePractice practice(boolean home, boolean follows, Leader leader) {
        return new GesturePractice(home, true, follows, leader, true, true);
    }

    private static GesturePractice at(Exercise exercise, Leader leader) {
        GesturePractice practice = practice(true, true, leader);
        while (practice.exercise() != exercise) assertTrue(practice.next());
        return practice;
    }

    @Test
    public void swipesGoTheWayTheDocksOwnDirectionSays() {
        GesturePractice follows = practice(true, true, Leader.TRMX_KEY);
        assertEquals(Move.SWIPE_UP, follows.move());
        assertFalse(follows.swipe(Dir.DOWN));
        assertTrue(follows.swipe(Dir.UP));
        assertEquals(Place.FIRST, follows.place());
        assertTrue(follows.swipe(Dir.LEFT));
        assertTrue(follows.passed());
        assertTrue("the way back works too", follows.swipe(Dir.RIGHT));
        assertEquals(Place.FIRST, follows.place());
        assertTrue(follows.passed());

        GesturePractice points = practice(true, false, Leader.TRMX_KEY);
        assertEquals(Move.SWIPE_DOWN, points.move());
        assertTrue(points.swipe(Dir.DOWN));
        assertEquals(Move.SWIPE_RIGHT, points.move());
        assertTrue(points.swipe(Dir.RIGHT));
        assertTrue(points.passed());
    }

    @Test
    public void terminalOnlyStartsInAWorkspaceAndNeverMeetsHome() {
        GesturePractice practice = practice(false, true, Leader.TRMX_KEY);
        assertEquals(Place.FIRST, practice.place());
        assertFalse(practice.swipe(Dir.DOWN));
        assertEquals(Move.SWIPE_LEFT, practice.move());
    }

    @Test
    public void whatIsSwitchedOffIsNotTaught() {
        assertEquals(Collections.singletonList(Exercise.OVERVIEW),
            new GesturePractice(true, false, true, Leader.TRMX_KEY, false, true).exercises());
    }

    @Test
    public void ctrlOrAltAloneDoesNotPassTheLeader() {
        GesturePractice trmx = at(Exercise.LEADER, Leader.TRMX_KEY);
        trmx.tapKey("ctrl");
        assertFalse("Ctrl alone is not the Trmx key", trmx.armed());
        trmx.tapKey("alt");
        assertTrue("Ctrl and Alt are", trmx.armed());
        trmx.restart();
        trmx.swipeCtrl();
        trmx.tapKey("alt");
        assertTrue("a tap takes nothing back from the swipe", trmx.armed());
        trmx.restart();
        assertFalse(trmx.pressPaneKey());
        assertTrue(trmx.swipeCtrl());
        assertTrue(trmx.pressPaneKey());
        assertTrue(trmx.split());

        GesturePractice both = at(Exercise.LEADER, Leader.CTRL_ALT);
        both.tapKey("ctrl");
        assertFalse(both.pressPaneKey());
        both.tapKey("alt");
        assertTrue(both.pressPaneKey());
    }

    @Test
    public void aHardwareKeyboardPassesOnlyWithTheWholeStroke() {
        for (Leader leader : Arrays.asList(Leader.TRMX_KEY, Leader.CTRL_ALT)) {
            GesturePractice practice = at(Exercise.LEADER, leader);
            assertFalse(practice.hardware("enter", "enter"));
            assertFalse(practice.hardware("ctrl+enter", "enter"));
            assertTrue(practice.hardware("ctrl+alt+enter", "enter"));
            assertTrue(practice.passed());
        }
        GesturePractice prefix = at(Exercise.LEADER, Leader.of(Leader.CUSTOM_NAME, "ctrl+b"));
        assertFalse(prefix.hardware("enter", "enter"));
        assertTrue(prefix.hardware("ctrl+b", "enter"));
        assertFalse(prefix.passed());
        assertTrue(prefix.hardware("enter", "enter"));
        assertTrue(prefix.passed());
    }

    @Test
    public void showMeAloneFinishesEveryExercise() {
        for (Leader leader : Arrays.asList(Leader.TRMX_KEY, Leader.CTRL_ALT,
                Leader.of(Leader.CUSTOM_NAME, "ctrl+b"))) {
            GesturePractice practice = practice(true, true, leader);
            do {
                for (int i = 0; i < 2; i++) practice.doMove();
                assertTrue(practice.exercise().name(), practice.passed());
            } while (practice.next());
        }
    }
}
