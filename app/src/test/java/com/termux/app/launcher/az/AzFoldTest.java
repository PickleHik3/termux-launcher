package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The fold: when it applies, which letters stand, where the dots go, how the fan opens. */
public class AzFoldTest {

    @Test
    public void aTrackWithRoomKeepsEveryLetter() {
        // 27 letters of 12 px each need 324 px.
        assertEquals(1, AzFold.group(330f, 27, 12f));
        assertEquals(1, AzFold.group(2000f, 27, 12f));
    }

    @Test
    public void aShortTrackFoldsToTheLeastGroupThatKeepsLettersReadable() {
        // 120 px for 27 letters is 4.4 px a slot; a letter and its dot want 18 px: 5 letters a group.
        int group = AzFold.group(120f, 27, 12f);
        assertEquals(5, group);
        // The standing letters (and the dots between) then have the room they ask for.
        float slot = 120f / 27f;
        assertTrue(group * slot >= AzFold.STANDING_ROOM * 12f - 0.01f);
    }

    @Test
    public void theGroupNeverPassesTheLettersNorDropsBelowTwoOnceFolded() {
        assertEquals(27, AzFold.group(1f, 27, 12f));
        assertEquals(2, AzFold.group(300f, 27, 12f));
        assertEquals(1, AzFold.group(300f, 1, 12f));
        assertEquals(1, AzFold.group(300f, 27, 0f));
    }

    @Test
    public void everyLetterStandsWhenNothingIsFolded() {
        for (int i = 0; i < 27; i++) assertTrue(AzFold.standsAtRest(i, 1));
        assertTrue(Float.isNaN(AzFold.dotAfter(0, 1, 27)));
    }

    @Test
    public void everyGroupthLetterStandsAndADotSitsInTheMiddleOfTheHiddenRun() {
        assertTrue(AzFold.standsAtRest(0, 4));
        assertFalse(AzFold.standsAtRest(1, 4));
        assertTrue(AzFold.standsAtRest(4, 4));
        // Standing 0, hidden 1..3: the dot is on letter 2. Standing 4, hidden 5..7: on 6.
        assertEquals(2f, AzFold.dotAfter(0, 4, 27), 0.001f);
        assertEquals(6f, AzFold.dotAfter(4, 4, 27), 0.001f);
        // A hidden letter has no dot of its own.
        assertTrue(Float.isNaN(AzFold.dotAfter(1, 4, 27)));
    }

    @Test
    public void theLastRunIsCutShortAtTheLastLetter() {
        // 27 letters in fours: 24 stands, 25 and 26 hidden: the dot is on 25.5.
        assertEquals(25.5f, AzFold.dotAfter(24, 4, 27), 0.001f);
        // 25 letters: the last standing letter, 24, has nothing hidden after it.
        assertTrue(Float.isNaN(AzFold.dotAfter(24, 4, 25)));
    }

    @Test
    public void theFanIsWholeNearTheThumbAndLetsGoPastIt() {
        assertEquals(1f, AzFold.reveal(0f), 0.001f);
        assertEquals(1f, AzFold.reveal(-AzFold.FAN_RADIUS), 0.001f);
        assertEquals(0f, AzFold.reveal(AzFold.FAN_RADIUS + AzFold.FAN_FALLOFF), 0.001f);
        float mid = AzFold.reveal(AzFold.FAN_RADIUS + AzFold.FAN_FALLOFF / 2f);
        assertEquals(0.5f, mid, 0.001f);
    }

    @Test
    public void fannedLettersStandAFullPitchApartAndNeverCross() {
        float slot = 4f;
        float pitch = 10f;
        // Inside the radius two neighbours end a full pitch apart.
        float a = 1 * slot + AzFold.shiftPx(1f, slot, pitch);
        float b = 2 * slot + AzFold.shiftPx(2f, slot, pitch);
        assertEquals(pitch, b - a, 0.001f);
        // Before the thumb the shift is the other way.
        assertEquals(-AzFold.shiftPx(1f, slot, pitch), AzFold.shiftPx(-1f, slot, pitch), 0.001f);
        // Past the fall-off nothing moves, and order is kept the whole way out.
        assertEquals(0f, AzFold.shiftPx(20f, slot, pitch), 0.001f);
        float last = Float.NEGATIVE_INFINITY;
        for (float offset = -20f; offset <= 20f; offset += 0.25f) {
            float at = offset * slot + AzFold.shiftPx(offset, slot, pitch);
            assertTrue("order at " + offset, at > last);
            last = at;
        }
    }

    @Test
    public void aTrackWithRoomHasNoShift() {
        assertEquals(0f, AzFold.shiftPx(1f, 12f, 10f), 0.001f);
    }
}
