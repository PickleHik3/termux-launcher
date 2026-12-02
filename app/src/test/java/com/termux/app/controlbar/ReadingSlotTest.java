package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.core.app.ApplicationProvider;

import com.termux.app.statusbar.SystemStatsController;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The reading slot picks, remembers and feeds its readings, and runs a source only while it needs it (#428). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class ReadingSlotTest {

    private boolean shown = true;
    private ReadingKind remembered = ReadingKind.CPU;
    private boolean samplerWanted;
    private boolean hardware;
    private boolean faster;
    @Nullable private ReadingGlyphs glyphs;
    private int glyphsTold;
    private int weatherAsks;
    private boolean slotShown;
    @Nullable private ReadingValue slotValue;
    private ReadingSlot slot;

    @Before public void setUp() {
        slot = new ReadingSlot(ApplicationProvider.getApplicationContext(), new ReadingSlot.Host() {
            @Override public boolean shown() { return shown; }
            @NonNull @Override public ReadingKind remembered() { return remembered; }
            @Override public void remember(@NonNull ReadingKind kind) { remembered = kind; }
            @Override public boolean fahrenheit() { return false; }
            @Override public void samplerWanted(boolean wanted, boolean hw, boolean card) {
                samplerWanted = wanted;
                hardware = hw;
                faster = card;
            }
            @Override public void weatherWanted() { weatherAsks++; }
        }, new ReadingSlot.Sink() {
            @Override public void onSlot(boolean on, @Nullable ReadingValue value) {
                slotShown = on;
                slotValue = value;
            }
            @Override public void onAll(@NonNull ReadingSet set) { }
            @Override public void onGlyphs(@NonNull ReadingGlyphs told) {
                glyphs = told;
                glyphsTold++;
            }
        });
    }

    private static SystemStatsController.Stats stats(int cpu, long used, long total) {
        SystemStatsController.Stats stats = new SystemStatsController.Stats();
        stats.cpuPercent = cpu;
        stats.memUsedKb = used;
        stats.memTotalKb = total;
        return stats;
    }

    @Test public void aRememberedCpuStartsTheOneSamplerAndShowsItsNumberFromTheFirstSample() {
        slot.refresh();
        assertTrue(samplerWanted);
        assertFalse("no hardware nodes read for a CPU reading", hardware);
        assertEquals("loading, not the next reading", "--", slotValue.full());
        assertEquals(ReadingKind.CPU, slotValue.kind);
        slot.onStats(stats(38, 1, 4), 1000L);
        assertEquals("38%", slotValue.full());
    }

    @Test public void aTapCyclesToTheNextOfferedReadingAndRemembersIt() {
        slot.refresh();
        slot.onStats(stats(38, 1, 4), 1000L);
        slot.next();
        assertEquals("memory is the next one", ReadingKind.RAM, remembered);
        assertEquals(ReadingKind.RAM, slot.shownKind());
        assertEquals("the cluster already reads memory", "25%", slotValue.full());
    }

    @Test public void aTapFromTheDefaultBatteryOnAFreshSlotReachesTheNextReadingAndStartsItsSource() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        assertTrue("the glyphs run the sampler", samplerWanted);
        slot.next();
        assertEquals(ReadingKind.WEATHER, remembered);
        assertEquals("loading, with its source asked", "--", slotValue.full());
        assertEquals(ReadingKind.WEATHER, slotValue.kind);
        assertTrue(weatherAsks >= 1);
        slot.next();
        assertEquals("media has no session known: offered and loading", ReadingKind.MEDIA, remembered);
    }

    @Test public void aTapFromTheDefaultReachesTheSamplerReadingsToo() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        // weather answers none, media has no session
        slot.next();
        slot.onWeather(new com.termux.app.statusbar.WeatherController.Weather());
        slot.next();
        slot.onTopPaneFeedChanged();
        assertEquals("with weather and media missing the CPU shows", ReadingKind.CPU, slot.shownKind());
        slot.next();
        assertEquals(ReadingKind.RAM, remembered);
        assertTrue(samplerWanted);
        assertFalse("the hardware nodes are read only for the open card", hardware);
    }

    @Test public void aSourceThatStoppedLeavesNoOldNumberBehind() {
        slot.refresh();
        slot.onStats(stats(38, 1, 4), 1000L);
        assertEquals("38%", slotValue.full());
        slot.setInFront(false);
        slot.setInFront(true);
        assertEquals("loading again, not the old 38%", "--", slotValue.full());
    }

    @Test public void aReadingThatNeedsNoSamplerLetsItStop() {
        slot.refresh();
        assertTrue(samplerWanted);
        remembered = ReadingKind.MEDIA;
        slot.refresh();
        assertFalse(samplerWanted);
    }

    @Test public void everyGlyphReadingRunsAllFourSourcesAtTheFasterCadence() {
        for (ReadingKind kind : new ReadingKind[] {ReadingKind.CPU, ReadingKind.RAM,
            ReadingKind.BATTERY, ReadingKind.WEATHER}) {
            setUp();
            samplerWanted = false;
            faster = false;
            weatherAsks = 0;
            glyphs = null;
            remembered = kind;
            slot.refresh();
            assertTrue(kind + " runs the sampler for CPU and RAM", samplerWanted);
            assertFalse(kind + " reads no hardware nodes", hardware);
            assertTrue(kind + " takes the 1.5 s cadence", faster);
            assertEquals(kind + " asks the weather", 1, weatherAsks);
            assertNotNull("the cluster is told", glyphs);
        }
    }

    @Test public void aStandAloneReadingKeepsTheBarsCadence() {
        remembered = ReadingKind.MEDIA;
        slot.refresh();
        assertFalse(samplerWanted);
        assertFalse(faster);
    }

    @Test public void theGlyphsCarryEveryNumberAndAreToldOnlyWhenADrawnStepMoves() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        int told = glyphsTold;
        slot.onStats(stats(40, 1, 4), 1000L);
        assertTrue(glyphsTold > told);
        assertEquals(40, glyphs.cpu());
        assertEquals(25, glyphs.ram());
        told = glyphsTold;
        slot.onStats(stats(40, 1, 4), 2000L);
        assertEquals("the same numbers are not told again", told, glyphsTold);
        slot.onWeather(weather(21.4));
        assertEquals("21°", glyphs.weather());
        assertEquals("the temperature is drawn, so it is told", told + 1, glyphsTold);
    }

    @Test public void aReadingSwitchedOffIsNeitherReadNorReachedByATap() {
        remembered = ReadingKind.CPU;
        slot.refresh();
        slot.setOff(java.util.EnumSet.of(ReadingKind.RAM, ReadingKind.BATTERY));
        slot.next();
        assertEquals("memory and the battery are passed by", ReadingKind.WEATHER, remembered);
        slot.setOff(java.util.EnumSet.of(ReadingKind.CPU, ReadingKind.RAM));
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        assertFalse("with the processor and memory off the sampler stops", samplerWanted);
    }

    @Test public void theClusterIsToldWhichReadingsAreOff() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        slot.setOff(java.util.EnumSet.of(ReadingKind.CPU, ReadingKind.WEATHER));
        assertNotNull(glyphs);
        assertFalse(glyphs.cpuOn());
        assertTrue(glyphs.ramOn());
        assertTrue(glyphs.batteryOn());
        assertEquals("the weather off leaves no temperature", "", glyphs.weather());
    }

    private static com.termux.app.statusbar.WeatherController.Weather weather(double celsius) {
        com.termux.app.statusbar.WeatherController.Weather weather =
            new com.termux.app.statusbar.WeatherController.Weather();
        weather.valid = true;
        weather.currentC = celsius;
        return weather;
    }

    @Test public void theBatteryAloneStillNeedsNoGpu() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        assertFalse(hardware);
    }

    @Test public void turnedOffNothingRunsAndNothingIsShown() {
        slot.refresh();
        shown = false;
        slot.refresh();
        assertFalse(slotShown);
        assertNull(slotValue);
        assertFalse(samplerWanted);
        assertFalse(slot.wantsSampler());
    }

    @Test public void outOfFrontNothingRunsAndComingBackStartsItAgain() {
        slot.refresh();
        slot.setInFront(false);
        assertFalse(samplerWanted);
        slot.setInFront(true);
        assertTrue(samplerWanted);
    }

    @Test public void theCardWantsEverySourceWhileItIsOpen() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        slot.setCardOpen(true);
        assertTrue(samplerWanted);
        assertTrue("the card reads the hardware nodes too", hardware);
        slot.setCardOpen(false);
        assertTrue("the glyphs keep the sampler", samplerWanted);
        assertFalse("and they stop with it", hardware);
    }

    @Test public void releasingTheBarStopsEverything() {
        slot.refresh();
        slot.release();
        assertFalse(samplerWanted);
        assertNotNull(slot.readings());
    }

    @Test public void pollingStopsWhenThePopoverAndTheStatusGroupAreBothOffScreen() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        assertTrue(samplerWanted);
        slot.setOnScreen(false);
        assertFalse("the bar hidden and no popover: no sampling", samplerWanted);
        slot.setCardOpen(true);
        assertTrue("an open popover keeps its readings live", samplerWanted);
        slot.setCardOpen(false);
        assertFalse(samplerWanted);
        slot.setOnScreen(true);
        assertTrue(samplerWanted);
    }

    @Test public void thePopoversLinesFillFromTheSharedSamplesAndClearWhenSamplingStops() {
        remembered = ReadingKind.BATTERY;
        slot.refresh();
        slot.onStats(stats(40, 1, 4), 1000L);
        slot.onStats(stats(50, 1, 4), 3000L);
        assertEquals(2, slot.details().cpu.size());
        assertEquals(50, slot.details().cpu.value(1));
        assertEquals(25, slot.details().ram.value(0));
        slot.setOnScreen(false);
        assertEquals("a later run never joins this one", 0, slot.details().cpu.size());
        assertNull(slot.details().stats);
    }
}
