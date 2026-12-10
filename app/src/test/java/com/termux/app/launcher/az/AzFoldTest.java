package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The fold: when it applies, which letters stand, where the dots go, how the fan opens. */
public class AzFoldTest {

    private static final int COUNT = 28; // the star, A-Z and the #
    private static final float PITCH = 12f * AzFold.PITCH_EM;

    private static AzFold.Plan plan(int cells) {
        return AzFold.plan(cells * 40f, COUNT, 1, PITCH);
    }

    @Test
    public void aTrackWithRoomKeepsEveryLetter() {
        AzFold.Plan plan = AzFold.plan(2000f, COUNT, 1, PITCH);
        assertFalse(plan.folded());
        for (int i = 0; i < COUNT; i++) assertTrue(plan.stands(i));
        assertTrue(Float.isNaN(plan.dotAlong(0)));
    }

    @Test
    public void theStarTheFirstLetterAndTheLastGlyphAlwaysStandWhateverTheWidth() {
        for (int cells = 3; cells <= 10; cells++) {
            AzFold.Plan plan = plan(cells);
            assertTrue("star at " + cells, plan.stands(0));
            assertTrue("A at " + cells, plan.stands(1));
            assertTrue("# at " + cells, plan.stands(COUNT - 1));
        }
        // The same without a star, as the editor's board draws it.
        AzFold.Plan board = AzFold.plan(120f, 26, 0, PITCH);
        assertTrue(board.stands(0));
        assertTrue(board.stands(25));
    }

    @Test
    public void noDotFollowsTheLastShownGlyph() {
        for (int cells = 3; cells <= 10; cells++) {
            assertTrue("at " + cells, Float.isNaN(plan(cells).dotAlong(COUNT - 1)));
        }
    }

    @Test
    public void standingGlyphsKeepTheirPitchAndHalfAPitchFromTheItemsEdges() {
        for (int cells = 3; cells <= 10; cells++) {
            AzFold.Plan plan = plan(cells);
            float track = cells * 40f;
            float previous = Float.NaN;
            for (int i = 0; i < COUNT; i++) {
                if (!plan.stands(i)) continue;
                float at = plan.along(i);
                assertTrue("star off the edge at " + cells, at >= PITCH / 2f - 0.01f);
                assertTrue("# off the edge at " + cells, at <= track - PITCH / 2f + 0.01f);
                if (!Float.isNaN(previous)) assertTrue("pitch at " + cells + " letter " + i, at - previous >= PITCH - 0.01f);
                previous = at;
            }
        }
    }

    @Test
    public void sevenCellsFoldInsteadOfCrowdingTheLetters() {
        // 280 px for 28 glyphs is 10 px a slot: under the letters' pitch, so it folds.
        assertTrue(plan(7).folded());
        // Ten cells give every letter its pitch.
        assertFalse(plan(10).folded());
    }

    @Test
    public void aDotSitsBetweenTwoStandingGlyphsAndOnlyWhereLettersAreHidden() {
        AzFold.Plan plan = plan(3);
        int previous = -1;
        for (int i = 0; i < COUNT; i++) {
            if (!plan.stands(i)) continue;
            if (previous >= 0) {
                boolean hidden = i - previous > 1;
                assertEquals("dot after " + previous, hidden, !Float.isNaN(plan.dotAlong(previous)));
                if (hidden) {
                    assertTrue(plan.dotAlong(previous) > plan.along(previous));
                    assertTrue(plan.dotAlong(previous) < plan.along(i));
                }
            }
            previous = i;
        }
    }

    @Test
    public void aTrackTooShortForAnyFoldStillShowsTheEnds() {
        AzFold.Plan plan = AzFold.plan(20f, COUNT, 1, PITCH);
        assertTrue(plan.stands(0));
        assertTrue(plan.stands(COUNT - 1));
        assertTrue(plan.along(COUNT - 1) <= 20f);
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
