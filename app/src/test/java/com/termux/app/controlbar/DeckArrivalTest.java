package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.view.animation.LinearInterpolator;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.List;

/** Which pins an arrival animates, and from where. */
@RunWith(RobolectricTestRunner.class)
public class DeckArrivalTest {

    private final DeckArrival arrival = new DeckArrival();

    @Test public void anExpectationNotMetInTimeAnimatesNothingLater() {
        arrival.expect("b", 0L);
        List<String> before = Arrays.asList("a");
        List<String> after = Arrays.asList("a", "b");
        assertEquals(-1, arrival.arrived(before, after, 2, DeckArrival.EXPECT_MS + 1));
        // Nor the next time the same pins come.
        assertEquals(-1, arrival.arrived(before, after, 2, DeckArrival.EXPECT_MS + 2));
    }

    @Test public void anAppAlreadyPinnedDoesNotArriveAgain() {
        arrival.expect("a", 0L);
        assertEquals(-1, arrival.arrived(Arrays.asList("a"), Arrays.asList("a"), 1, 10L));
    }

    @Test public void aPinPushedOntoTheNextPageStandsThereAtOnce() {
        List<String> before = Arrays.asList("a", "b");
        List<String> after = Arrays.asList("new", "a", "b");
        float[] oldXY = {0f, 10f, 50f, 10f};
        float[] newXY = {0f, 10f, 50f, 10f, 400f, 10f};
        arrival.begin(0, before, oldXY, new int[] {0, 0}, after, newXY, new int[] {0, 0, 1}, 3, true);
        LinearInterpolator linear = new LinearInterpolator();
        assertEquals("a glides one slot along", -50f, arrival.offset(1, false, 0L, linear), 1e-3f);
        assertEquals("b changed page", 0f, arrival.offset(2, false, 0L, linear), 1e-3f);
    }

    @Test public void withReducedMotionTheNewPinFadesInAndTheOthersStandAtOnce() {
        List<String> before = Arrays.asList("a");
        List<String> after = Arrays.asList("a", "new");
        arrival.begin(1, before, new float[] {100f, 10f}, new int[] {0}, after,
            new float[] {50f, 10f, 150f, 10f}, new int[] {0, 0}, 2, false);
        assertEquals(0f, arrival.offset(0, false, 0L, new LinearInterpolator()), 1e-3f);
        assertEquals(1f, arrival.scale(0L), 1e-3f);
        assertEquals(0f, arrival.alpha(0L), 1e-3f);
    }
}
