package com.termux.app.wall;

import static com.termux.app.wall.LayeredEntranceRule.Trigger.COLD_START;
import static com.termux.app.wall.LayeredEntranceRule.Trigger.NONE;
import static com.termux.app.wall.LayeredEntranceRule.Trigger.UNLOCK;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** When a Layered photo's entrance plays, and that it runs from zero to exactly one (ticket #472). */
public class LayeredEntranceRuleTest {

    private static boolean play(LayeredEntranceRule.Trigger t, boolean front, boolean played,
                                boolean anim, boolean layers, long age) {
        return LayeredEntranceRule.shouldPlay(t, front, played, anim, layers, age);
    }

    @Test
    public void playsOnceOnUnlockAndOnceOnColdStart() {
        assertTrue(play(UNLOCK, true, false, true, true, 0));
        assertTrue(play(COLD_START, true, false, true, true, 300));
        assertFalse("already played for this unlock", play(UNLOCK, true, true, true, true, 10));
        assertFalse("already played for this cold start", play(COLD_START, true, true, true, true, 10));
    }

    @Test
    public void doesNotPlayWithoutATrigger() {
        assertFalse("coming forward from an app is no trigger", play(NONE, true, false, true, true, 0));
    }

    @Test
    public void doesNotPlayWhenTheLauncherIsBehind() {
        assertFalse("unlock landed in another app", play(UNLOCK, false, false, true, true, 0));
    }

    @Test
    public void doesNotPlayLate() {
        assertTrue(play(COLD_START, true, false, true, true, LayeredEntranceRule.MAX_LATE_MS));
        assertFalse(play(COLD_START, true, false, true, true, LayeredEntranceRule.MAX_LATE_MS + 1));
        assertFalse(play(UNLOCK, true, false, true, true, -1));
    }

    @Test
    public void doesNotPlayWithAnimationsOffOrNoLayers() {
        assertFalse(play(UNLOCK, true, false, false, true, 0));
        assertFalse(play(UNLOCK, true, false, true, false, 0));
    }

    @Test
    public void progressRunsFromZeroToExactlyOne() {
        assertEquals(0f, LayeredEntranceRule.progress(0), 0f);
        long end = LayeredEntranceRule.START_DELAY_MS + LayeredEntranceRule.DURATION_MS;
        assertEquals(1f, LayeredEntranceRule.progress(end), 0f);
        assertEquals(1f, LayeredEntranceRule.progress(end + 5000), 0f);
        float last = -1f;
        for (long t = 0; t <= end; t += 20) {
            float p = LayeredEntranceRule.progress(t);
            assertTrue(p >= last);
            last = p;
        }
    }
}
