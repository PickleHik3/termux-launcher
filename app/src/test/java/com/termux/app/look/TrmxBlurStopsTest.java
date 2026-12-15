package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.WallpaperBlurCache;
import com.termux.shared.termux.settings.preferences.FrostStops;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class TrmxBlurStopsTest {

    @Test
    public void thereAreEightStopsOnFrostsCurve() {
        assertEquals(8, TrmxBlurStops.COUNT);
        int[] expected = {0, 5, 7, 12, 17, 25, 31, 36};
        for (int stop = 0; stop < TrmxBlurStops.COUNT; stop++) {
            assertEquals(expected[stop], TrmxBlurStops.blurDpOf(stop));
            assertEquals(FrostStops.blurDpFor(stop), TrmxBlurStops.blurDpOf(stop));
        }
    }

    @Test
    public void everyStopIsADistinctRadiusAndTheCacheHoldsThemAll() {
        Set<Integer> radii = new HashSet<>();
        for (int dp = TrmxProperty.BLUR.min; dp <= TrmxProperty.BLUR.max; dp++) {
            radii.add(TrmxBlurStops.snap(dp));
        }
        assertEquals(TrmxBlurStops.COUNT, radii.size());
        // The blur cache is sized to the stops: every Blur a surface wears stays resident.
        assertEquals(TrmxBlurStops.COUNT, WallpaperBlurCache.MAX_CACHED_WALLPAPER_BLUR_RADII);
    }

    @Test
    public void grainFollowsTheStop() {
        assertEquals(0, TrmxBlurStops.grainPercent(0));
        for (int stop = 0; stop < TrmxBlurStops.COUNT; stop++) {
            int blur = TrmxBlurStops.blurDpOf(stop);
            assertEquals(FrostStops.grainPercentFor(stop), TrmxBlurStops.grainPercent(blur));
        }
        // A blur between stops wears its stop's grain.
        assertEquals(TrmxBlurStops.grainPercent(12), TrmxBlurStops.grainPercent(13));
        assertTrue(TrmxBlurStops.grainPercent(36) > TrmxBlurStops.grainPercent(5));
    }

    @Test
    public void storedBlurMovesToTheNearestStopAndNeverMoreThanOneStopAway() {
        for (int dp = TrmxProperty.BLUR.min; dp <= TrmxProperty.BLUR.max; dp++) {
            int stop = TrmxBlurStops.stopOf(dp);
            int snapped = TrmxBlurStops.snap(dp);
            assertEquals(TrmxBlurStops.blurDpOf(stop), snapped);
            // No other stop is nearer.
            for (int other = 0; other < TrmxBlurStops.COUNT; other++) {
                assertTrue(dp + " -> " + snapped,
                    Math.abs(snapped - dp) <= Math.abs(TrmxBlurStops.blurDpOf(other) - dp));
            }
            // The stored blur lies within one stop of where it lands.
            int below = TrmxBlurStops.blurDpOf(Math.max(0, stop - 1));
            int above = stop == TrmxBlurStops.COUNT - 1 ? TrmxProperty.BLUR.max
                : TrmxBlurStops.blurDpOf(stop + 1);
            assertTrue(dp + " lies between " + below + " and " + above, dp >= below && dp <= above);
        }
        // A stop stays where it is.
        for (int stop = 0; stop < TrmxBlurStops.COUNT; stop++) {
            int dp = TrmxBlurStops.blurDpOf(stop);
            assertEquals(dp, TrmxBlurStops.snap(dp));
        }
    }

    @Test
    public void theValueReadsNOfEight() {
        assertEquals(1, TrmxBlurStops.number(0));
        assertEquals(4, TrmxBlurStops.number(12));
        assertEquals(8, TrmxBlurStops.number(48));
    }

    @Test
    public void ticksStandWhereTheStopsSitOnTheCurve() {
        float[] ticks = TrmxBlurStops.tickFractions();
        assertEquals(8, ticks.length);
        float[] expected = {0f, .1f, .2f, .4f, .55f, .75f, .9f, 1f};
        for (int i = 0; i < ticks.length; i++) assertEquals(expected[i], ticks[i], 1e-6f);
    }

    @Test
    public void theSliderTrackRunsOverTheCurve() {
        assertEquals(100, TrmxBlurStops.TRACK_MAX);
        assertEquals(40, TrmxBlurStops.progressOf(12));
        assertEquals(0, TrmxBlurStops.progressOf(0));
        assertEquals(100, TrmxBlurStops.progressOf(48));
    }

    @Test
    public void aDragSnapsToTheNearestTick() {
        assertEquals(12, TrmxBlurStops.dragged(44));
        assertEquals(17, TrmxBlurStops.dragged(50));
        assertEquals(0, TrmxBlurStops.dragged(4));
        assertEquals(36, TrmxBlurStops.dragged(100));
    }

    @Test
    public void aKeyPressMovesOneStopEitherWay() {
        // From 4 of 8 (12 dp, track 40) a nudge right goes to 5 of 8 whatever the increment.
        assertEquals(17, TrmxBlurStops.stepped(12, 41));
        assertEquals(17, TrmxBlurStops.stepped(12, 45));
        assertEquals(7, TrmxBlurStops.stepped(12, 35));
        assertEquals(0, TrmxBlurStops.stepped(0, 0));
        assertEquals(36, TrmxBlurStops.stepped(36, 100));
    }
}
