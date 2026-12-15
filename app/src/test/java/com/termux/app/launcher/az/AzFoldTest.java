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

    /**
     * The developer's review 2026-12-12: at 40 to 60% the gap before # was wider than the others and
     * the row touched the item's ends. Folded, the gaps of one kind are equal from end to end (a
     * glyph and its dot take STANDING_ROOM for every one a plain neighbour takes), and the end
     * glyphs stand farther in than half a pitch when there is room.
     */
    @Test
    public void foldedGlyphsShareTheTrackEvenly() {
        for (int cells = 3; cells <= 9; cells++) {
            AzFold.Plan plan = plan(cells);
            if (!plan.folded()) continue;
            float track = cells * 40f;
            float dotted = Float.NaN;
            float first = Float.NaN;
            float last = Float.NaN;
            int previous = -1;
            for (int i = 0; i < COUNT; i++) {
                if (!plan.stands(i)) continue;
                if (Float.isNaN(first)) first = plan.along(i);
                last = plan.along(i);
                if (previous >= 0 && i - previous > 1) {
                    float gap = plan.along(i) - plan.along(previous);
                    if (Float.isNaN(dotted)) dotted = gap;
                    assertEquals("gap before glyph " + i + " at " + cells, dotted, gap, 0.01f);
                }
                previous = i;
            }
            assertEquals("the two ends at " + cells, first, track - last, 0.01f);
            assertTrue("inset at " + cells, first > PITCH / 2f);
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
    public void theMapIsMonotoneAndItsInverseRoundTrips() {
        for (int cells = 3; cells <= 10; cells++) {
            AzFold.Plan plan = plan(cells);
            float last = Float.NEGATIVE_INFINITY;
            for (float u = -1f; u <= COUNT; u += 0.125f) {
                float pos = plan.posOf(u);
                assertTrue("increasing at " + u + " in " + cells, pos > last);
                last = pos;
                assertEquals("round trip at " + u, u, plan.indexOf(pos), 0.001f);
            }
            for (int i = 0; i < COUNT; i++) {
                if (plan.stands(i)) assertEquals(plan.along(i), plan.posOf(i), 0.001f);
            }
        }
    }

    @Test
    public void hiddenLettersSitEvenlyBetweenTheStandingOnesAroundThem() {
        AzFold.Plan plan = plan(3);
        int a = 1;
        int b = a + 1;
        while (!plan.stands(b)) b++;
        float step = (plan.along(b) - plan.along(a)) / (b - a);
        for (int i = a; i <= b; i++) assertEquals(plan.along(a) + step * (i - a), plan.posOf(i), 0.001f);
    }

    @Test
    public void atFullWidthTheMapIsTheEvenTrack() {
        float track = 10 * 40f;
        AzFold.Plan plan = AzFold.plan(track, COUNT, 1, PITCH);
        assertFalse(plan.folded());
        for (int i = 0; i < COUNT; i++) {
            assertEquals(AzLetterTrack.centerPx(i, track, COUNT), plan.posOf(i), 0.01f);
        }
        for (float p = 0f; p < track; p += 3.7f) {
            assertEquals(AzLetterTrack.indexAt(p, track, COUNT), plan.pickIndex(p));
            assertEquals(p, plan.evenAlong(p), 0.01f);
        }
    }

    @Test
    public void aTouchAtAStandingLettersDrawnCentrePicksThatLetter() {
        for (int cells = 3; cells <= 9; cells++) {
            AzFold.Plan plan = plan(cells);
            for (int i = 0; i < COUNT; i++) {
                if (!plan.stands(i)) continue;
                assertEquals("glyph " + i + " at " + cells + " cells", i, plan.pickIndex(plan.along(i)));
            }
            // The star, A and the # each, at three cells.
            assertEquals(0, plan.pickIndex(plan.along(0)));
            assertEquals(1, plan.pickIndex(plan.along(1)));
            assertEquals(COUNT - 1, plan.pickIndex(plan.along(COUNT - 1)));
        }
    }

    @Test
    public void theFanKeepsGlyphsInOrderAndApartAtEveryFingerSlot() {
        // The whole strip and strips missing letters (the absent ones are not drawn).
        for (int count : new int[] {COUNT, 22, 18, 14}) {
            for (int cells = 3; cells <= 7; cells++) {
                float track = cells * 40f;
                AzFold.Plan plan = AzFold.plan(track, count, 1, PITCH);
                for (float finger = 0f; finger <= track; finger += 0.5f) {
                    float t = plan.indexOf(finger);
                    float last = Float.NEGATIVE_INFINITY;
                    for (int i = 0; i < count; i++) {
                        float at = plan.fannedPosOf(i, t, PITCH, 1f);
                        assertTrue("order at " + i + ", finger " + finger + ", " + cells + " cells, " + count, at > last);
                        last = at;
                    }
                    // The glyph drawn nearest the finger is the one it holds (away from a range's edge).
                    int held = plan.pickIndex(finger);
                    if (Math.abs(t - Math.round(t)) < 0.45f) {
                        int nearest = 0;
                        float best = Float.MAX_VALUE;
                        for (int i = 0; i < count; i++) {
                            float d = Math.abs(plan.fannedPosOf(i, t, PITCH, 1f) - finger);
                            if (d < best) {
                                best = d;
                                nearest = i;
                            }
                        }
                        assertEquals("nearest drawn glyph, finger " + finger + ", " + cells + " cells, " + count, held, nearest);
                    }
                    // Every glyph shown whole (standing, or a letter the fan reveals) stands nearly a
                    // pitch from the next one shown whole, from the ☆ to the #.
                    float lastShown = Float.NaN;
                    for (int i = 0; i < count; i++) {
                        float at = plan.fannedPosOf(i, t, PITCH, 1f);
                        boolean whole = (i == held || plan.shown(i, t, PITCH, 1f) >= 1f)
                            && AzFold.edgeFade(at, track, PITCH) >= 1f;
                        if (!whole) continue;
                        if (!Float.isNaN(lastShown)) {
                            assertTrue("apart before " + i + ", finger " + finger + ", " + cells + " cells: "
                                + (at - lastShown), at - lastShown >= 0.8f * PITCH);
                        }
                        lastShown = at;
                    }
                }
            }
    
        }
    }

    @Test
    public void aGlyphPushedPastTheItemsEndFadesOut() {
        float track = 120f;
        // Whole at an end glyph's resting place, half a pitch in.
        assertEquals(1f, AzFold.edgeFade(PITCH * 0.5f, track, PITCH), 0.001f);
        assertEquals(1f, AzFold.edgeFade(track - PITCH * 0.5f, track, PITCH), 0.001f);
        assertEquals(1f, AzFold.edgeFade(track / 2f, track, PITCH), 0.001f);
        assertEquals(0.5f, AzFold.edgeFade(PITCH * 0.375f, track, PITCH), 0.001f);
        // Gone before its body reaches the end, so nothing fades over what is beside the item
        // (pong 2026-12-11: faded letters crossed the Dock's corner).
        assertEquals(0f, AzFold.edgeFade(PITCH * 0.25f, track, PITCH), 0.001f);
        assertEquals(0f, AzFold.edgeFade(0f, track, PITCH), 0.001f);
        assertEquals(0f, AzFold.edgeFade(track, track, PITCH), 0.001f);
        assertEquals(0f, AzFold.edgeFade(track + PITCH, track, PITCH), 0.001f);
    }

    /**
     * A dot stands for the letters between two standing ones, so it shows no more than the fainter
     * of them: pushed off the end with its outer letter, never left behind it (pong 2026-12-11, a
     * dot after the last letter once the # had gone).
     */
    @Test
    public void aDotFadesWithTheFainterOfItsTwoLetters() {
        int count = 28;
        for (int cells = 3; cells <= 7; cells++) {
            float track = cells * 36f;
            AzFold.Plan plan = AzFold.plan(track, count, 1, PITCH);
            if (!plan.folded()) continue;
            for (float finger = 0f; finger <= count - 1; finger += 0.25f) {
                for (int i = 0; i < count; i++) {
                    float dot = plan.dotAlong(i);
                    if (Float.isNaN(dot)) continue;
                    int next = i + 1;
                    while (next < count && !plan.stands(next)) next++;
                    float fade = plan.dotFade(i, finger, PITCH, 1f);
                    float left = AzFold.edgeFade(plan.fannedPosOf(i, finger, PITCH, 1f), track, PITCH);
                    float right = AzFold.edgeFade(plan.fannedPosOf(next, finger, PITCH, 1f), track, PITCH);
                    float own = AzFold.edgeFade(plan.fannedAt(dot, finger, PITCH, 1f), track, PITCH);
                    assertEquals(cells + " cells, finger " + finger + ", dot " + i,
                        Math.min(own, Math.min(left, right)), fade, 0.001f);
                }
            }
        }
    }

    /**
     * Every glyph drawn at all, fading ones included, stands clear of the next one drawn: a
     * letter fading in never touches its neighbour (pong 2026-12-12: at A, a fading E was drawn
     * into F).
     */
    @Test
    public void aFadingLetterNeverTouchesTheNextOneDrawn() {
        for (int cells = 3; cells <= 7; cells++) {
            float track = cells * 40f;
            AzFold.Plan plan = AzFold.plan(track, COUNT, 1, PITCH);
            if (!plan.folded()) continue;
            for (float finger = 0f; finger <= track; finger += 0.5f) {
                float t = plan.indexOf(finger);
                int held = plan.pickIndex(finger);
                float last = Float.NaN;
                for (int i = 0; i < COUNT; i++) {
                    float at = plan.fannedPosOf(i, t, PITCH, 1f);
                    boolean drawn = (i == held || plan.shown(i, t, PITCH, 1f) > 0.02f)
                        && AzFold.edgeFade(at, track, PITCH) > 0.02f;
                    if (!drawn) continue;
                    if (!Float.isNaN(last)) {
                        assertTrue("clear before " + i + ", finger " + finger + ", " + cells + " cells: "
                            + (at - last) / PITCH, at - last >= AzFold.UNPARTED * PITCH - 0.01f);
                    }
                    last = at;
                }
            }
        }
    }

    /**
     * A dot stands for the hidden letters after its standing one, so it is never drawn while any
     * of them shows (pong 2026-12-12: a faint dot between C and D with the thumb on A).
     */
    @Test
    public void aDotGivesWayToTheLettersItStandsFor() {
        for (int cells = 3; cells <= 7; cells++) {
            AzFold.Plan plan = plan(cells);
            if (!plan.folded()) continue;
            for (float finger = 0f; finger <= COUNT - 1; finger += 0.25f) {
                for (int i = 0; i < COUNT; i++) {
                    if (Float.isNaN(plan.dotAlong(i))) continue;
                    float dot = plan.dotShown(i, finger, PITCH, 1f);
                    assertTrue(dot <= plan.dotFade(i, finger, PITCH, 1f) + 0.001f);
                    for (int j = i + 1; j < COUNT && !plan.stands(j); j++) {
                        assertTrue(cells + " cells, finger " + finger + ", dot " + i + " beside " + j,
                            dot <= 1f - plan.shown(j, finger, PITCH, 1f) + 0.001f);
                    }
                }
            }
            // At rest nothing is fanned: every dot stands whole away from the ends.
            for (int i = 0; i < COUNT; i++) {
                if (!Float.isNaN(plan.dotAlong(i))) assertEquals(1f, plan.dotShown(i, 0f, PITCH, 0f), 0.001f);
            }
        }
    }

    @Test
    public void theLensKeepsOrderAndMagnifiesOnlyNearTheFinger() {
        for (float gain = 1f; gain <= AzFold.MAX_FAN_GAIN; gain += 0.25f) {
            float last = Float.NEGATIVE_INFINITY;
            for (float x = -100f; x <= 100f; x += 0.25f) {
                float at = AzFold.lens(x, gain, 10f);
                assertTrue("order at gain " + gain + ", " + x, at > last);
                last = at;
            }
            assertEquals(gain * 5f, AzFold.lens(5f, gain, 10f), 0.001f);
            // Past the lens a glyph only moves out by what the lens added: no squeeze.
            assertEquals(AzFold.lens(60f, gain, 10f) - AzFold.lens(50f, gain, 10f), 10f, 0.001f);
        }
    }

    @Test
    public void aClosedFanDrawsEveryGlyphAtItsRestingPlace() {
        AzFold.Plan plan = plan(4);
        for (int i = 0; i < COUNT; i++) {
            assertEquals(plan.posOf(i), plan.fannedPosOf(i, 7.3f, PITCH, 0f), 0.001f);
        }
    }
}
