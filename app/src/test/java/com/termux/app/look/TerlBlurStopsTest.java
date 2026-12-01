package com.termux.app.look;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.chrome.WallpaperBlurCache;
import com.termux.shared.termux.settings.preferences.FrostStops;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class TerlBlurStopsTest {

    @Test
    public void thereAreEightStopsOnFrostsCurve() {
        assertEquals(8, TerlBlurStops.COUNT);
        int[] expected = {0, 5, 7, 12, 17, 25, 31, 36};
        for (int stop = 0; stop < TerlBlurStops.COUNT; stop++) {
            assertEquals(expected[stop], TerlBlurStops.blurDpOf(stop));
            assertEquals(FrostStops.blurDpFor(stop), TerlBlurStops.blurDpOf(stop));
        }
    }

    @Test
    public void everyStopIsADistinctRadiusAndTheCacheHoldsThemAll() {
        Set<Integer> radii = new HashSet<>();
        for (int dp = TerlProperty.BLUR.min; dp <= TerlProperty.BLUR.max; dp++) {
            radii.add(TerlBlurStops.snap(dp));
        }
        assertEquals(TerlBlurStops.COUNT, radii.size());
        // The blur cache is sized to the stops: every Blur a surface wears stays resident.
        assertEquals(TerlBlurStops.COUNT, WallpaperBlurCache.MAX_CACHED_WALLPAPER_BLUR_RADII);
    }

    @Test
    public void grainFollowsTheStop() {
        assertEquals(0, TerlBlurStops.grainPercent(0));
        for (int stop = 0; stop < TerlBlurStops.COUNT; stop++) {
            int blur = TerlBlurStops.blurDpOf(stop);
            assertEquals(FrostStops.grainPercentFor(stop), TerlBlurStops.grainPercent(blur));
        }
        // A blur between stops wears its stop's grain.
        assertEquals(TerlBlurStops.grainPercent(12), TerlBlurStops.grainPercent(13));
        assertTrue(TerlBlurStops.grainPercent(36) > TerlBlurStops.grainPercent(5));
    }

    @Test
    public void storedBlurMovesToTheNearestStopAndNeverMoreThanOneStopAway() {
        for (int dp = TerlProperty.BLUR.min; dp <= TerlProperty.BLUR.max; dp++) {
            int stop = TerlBlurStops.stopOf(dp);
            int snapped = TerlBlurStops.snap(dp);
            assertEquals(TerlBlurStops.blurDpOf(stop), snapped);
            // No other stop is nearer.
            for (int other = 0; other < TerlBlurStops.COUNT; other++) {
                assertTrue(dp + " -> " + snapped,
                    Math.abs(snapped - dp) <= Math.abs(TerlBlurStops.blurDpOf(other) - dp));
            }
            // The stored blur lies within one stop of where it lands.
            int below = TerlBlurStops.blurDpOf(Math.max(0, stop - 1));
            int above = stop == TerlBlurStops.COUNT - 1 ? TerlProperty.BLUR.max
                : TerlBlurStops.blurDpOf(stop + 1);
            assertTrue(dp + " lies between " + below + " and " + above, dp >= below && dp <= above);
        }
        // A stop stays where it is.
        for (int stop = 0; stop < TerlBlurStops.COUNT; stop++) {
            int dp = TerlBlurStops.blurDpOf(stop);
            assertEquals(dp, TerlBlurStops.snap(dp));
        }
    }

    @Test
    public void theValueReadsNOfEight() {
        assertEquals(1, TerlBlurStops.number(0));
        assertEquals(4, TerlBlurStops.number(12));
        assertEquals(8, TerlBlurStops.number(48));
    }

    @Test
    public void ticksStandWhereTheStopsSitOnTheCurve() {
        float[] ticks = TerlBlurStops.tickFractions();
        assertEquals(8, ticks.length);
        float[] expected = {0f, .1f, .2f, .4f, .55f, .75f, .9f, 1f};
        for (int i = 0; i < ticks.length; i++) assertEquals(expected[i], ticks[i], 1e-6f);
    }

    @Test
    public void theSliderTrackRunsOverTheCurve() {
        assertEquals(100, TerlBlurStops.TRACK_MAX);
        assertEquals(40, TerlBlurStops.progressOf(12));
        assertEquals(0, TerlBlurStops.progressOf(0));
        assertEquals(100, TerlBlurStops.progressOf(48));
    }

    @Test
    public void aDragSnapsToTheNearestTick() {
        assertEquals(12, TerlBlurStops.dragged(44));
        assertEquals(17, TerlBlurStops.dragged(50));
        assertEquals(0, TerlBlurStops.dragged(4));
        assertEquals(36, TerlBlurStops.dragged(100));
    }

    @Test
    public void aKeyPressMovesOneStopEitherWay() {
        // From 4 of 8 (12 dp, track 40) a nudge right goes to 5 of 8 whatever the increment.
        assertEquals(17, TerlBlurStops.stepped(12, 41));
        assertEquals(17, TerlBlurStops.stepped(12, 45));
        assertEquals(7, TerlBlurStops.stepped(12, 35));
        assertEquals(0, TerlBlurStops.stepped(0, 0));
        assertEquals(36, TerlBlurStops.stepped(36, 100));
    }
}
