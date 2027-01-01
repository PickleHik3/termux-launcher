package com.termux.app.touch;

import static org.junit.Assert.assertEquals;

import android.view.MotionEvent;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A touch follows the finger it began with, and ends once, however it ends. */
@RunWith(RobolectricTestRunner.class)
public class OneFingerTest {

    private final List<String> heard = new ArrayList<>();
    private OneFinger finger;
    private Fingers fingers;

    @Before
    public void setUp() {
        finger = new OneFinger();
        fingers = new Fingers(new View(RuntimeEnvironment.getApplication()) {
            @Override public boolean onTouchEvent(MotionEvent event) {
                int action = finger.read(event);
                if (action != OneFinger.NOT_ITS) {
                    heard.add(MotionEvent.actionToString(action).substring(7) + " " + (int) finger.x() + "," + (int) finger.y());
                    assertEquals("nothing moved the view", finger.x(), finger.rawX(), 0f);
                }
                return true;
            }
        });
    }

    @Test
    public void itsLiftEndsTheTouchWhereItStoodWhileAnotherStays() {
        fingers.down(0, 10, 10).move(0, 20, 20).down(1, 500, 500).move(1, 510, 510).up(0).move(1, 600, 600).up(1);
        assertHeard("DOWN 10,10", "MOVE 20,20", "MOVE 20,20", "UP 20,20");
    }

    @Test
    public void anotherFingersLiftChangesNothing() {
        fingers.down(0, 10, 10).down(1, 500, 500).up(1).move(0, 30, 30).up(0);
        assertHeard("DOWN 10,10", "MOVE 30,30", "UP 30,30");
    }

    /** A finger landing in the freed first place stands before the touch's own in the event. */
    @Test
    public void aFingerBeforeItInTheEventIsNotIt() {
        fingers.down(1, 10, 10).down(0, 500, 500).move(1, 20, 20).up(0).up(1);
        assertHeard("DOWN 10,10", "MOVE 20,20", "UP 20,20");
    }

    @Test
    public void aTouchTakenAwayEndsOnce() {
        fingers.down(0, 10, 10).down(1, 500, 500).cancel();
        fingers.down(0, 10, 10).down(1, 500, 500).up(0).cancel();
        assertHeard("DOWN 10,10", "CANCEL 10,10", "DOWN 10,10", "UP 10,10");
    }

    /** A touch that began in another view, whichever of its events comes first, with another finger resting before it. */
    @Test
    public void aTouchTakenOverFollowsTheFingerThatStoodThere() {
        finger.joinNext(12, 12);
        fingers.held(1, 10, 10).down(0, 500, 500).move(1, 20, 20).up(1).move(0, 600, 600).up(0);
        assertHeard("MOVE 20,20", "UP 20,20");
        heard.clear();
        finger.joinNext(12, 12);
        fingers.held(0, 500, 500).held(1, 10, 10).up(1).move(0, 600, 600).up(0);
        assertHeard("UP 10,10");
    }

    @Test
    public void aLostLiftIsACancelWhereItLastStood() {
        fingers.down(0, 10, 10).down(1, 500, 500).lose(0).move(1, 510, 510).up(1);
        assertHeard("DOWN 10,10", "CANCEL 10,10");
    }

    private void assertHeard(String... expected) {
        assertEquals(Arrays.asList(expected), heard);
    }
}
