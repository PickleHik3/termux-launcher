package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.termux.app.controlbar.StatusPopoverPage.Label;
import com.termux.app.controlbar.StatusPopoverPage.Missing;
import com.termux.app.controlbar.StatusPopoverPage.Word;
import com.termux.app.statusbar.HardwareStats;
import com.termux.app.statusbar.StatusStatNeedsPolicy;
import com.termux.app.statusbar.SystemStatsController;
import com.termux.app.statusbar.WeatherController;

import org.junit.Test;

import java.lang.reflect.Constructor;
import java.util.Collections;

/** Each tab of the status popover: its readings, its line, and a reason for every dash (#494). */
public class StatusPopoverPageTest {

    private static final String HOUR = "2026-12-01T15:00";

    private static StatusPopoverPage page(ReadingKind tab, ReadingDetails d) {
        return StatusPopoverPage.of(tab, d, false, HOUR, 10_000L);
    }

    private static SystemStatsController.Stats stats() {
        SystemStatsController.Stats s = new SystemStatsController.Stats();
        s.cpuPercent = 23;
        s.cores = 8;
        s.memTotalKb = 8L * 1024 * 1024;
        s.memUsedKb = 6L * 1024 * 1024;
        s.memAvailKb = 2L * 1024 * 1024;
        s.gpuAccess = StatusStatNeedsPolicy.Access.ABSENT;
        s.hardware = new HardwareStats(HardwareStats.UNKNOWN, -1, -1, 38.4f, Float.NaN, Float.NaN,
            Collections.singletonList(new HardwareStats.Cluster(0, 7, 1800, 3000)));
        return s;
    }

    @Test public void theTappedGlyphsTabOpensElseTheShownReadingsElseTheFirst() {
        assertEquals(ReadingKind.RAM, StatusPopoverPage.openingTab(ReadingKind.RAM, ReadingKind.BATTERY, false));
        assertEquals(ReadingKind.BATTERY, StatusPopoverPage.openingTab(null, ReadingKind.BATTERY, false));
        assertEquals(ReadingKind.CPU, StatusPopoverPage.openingTab(null, ReadingKind.MEDIA, false));
        assertEquals(ReadingKind.CPU, StatusPopoverPage.openingTab(ReadingKind.MEDIA, ReadingKind.MEDIA, false));
    }

    @Test public void whatIsPlayingOpensItsOwnTabOnlyWhileItPlays() {
        assertEquals(ReadingKind.MEDIA, StatusPopoverPage.openingTab(ReadingKind.MEDIA, ReadingKind.BATTERY, true));
        assertEquals(ReadingKind.MEDIA, StatusPopoverPage.openingTab(null, ReadingKind.MEDIA, true));
        assertEquals(ReadingKind.BATTERY, StatusPopoverPage.openingTab(ReadingKind.MEDIA, ReadingKind.BATTERY, false));
        assertEquals(ReadingKind.RAM, StatusPopoverPage.openingTab(ReadingKind.RAM, ReadingKind.MEDIA, true));
    }

    @Test public void theMediaTabStandsLastAndOnlyWhileSomethingPlays() {
        assertEquals(true, StatusPopoverPage.hasTab(ReadingKind.MEDIA, true));
        assertEquals(false, StatusPopoverPage.hasTab(ReadingKind.MEDIA, false));
        for (ReadingKind tab : StatusPopoverPage.TABS) {
            assertEquals(true, StatusPopoverPage.hasTab(tab, false));
            assertEquals(false, tab == StatusPopoverPage.MEDIA_TAB);
        }
    }

    @Test public void whenPlaybackEndsOnTheMediaTabThePopoverFallsBackToTheFirst() {
        assertEquals(ReadingKind.CPU, StatusPopoverPage.settledTab(ReadingKind.MEDIA, false));
        assertEquals(ReadingKind.MEDIA, StatusPopoverPage.settledTab(ReadingKind.MEDIA, true));
        assertEquals(ReadingKind.WEATHER, StatusPopoverPage.settledTab(ReadingKind.WEATHER, false));
    }

    @Test public void theTabsAreTheFourGlyphs() {
        assertEquals(4, StatusPopoverPage.TABS.length);
        for (ReadingKind tab : StatusPopoverPage.TABS) assertEquals(true, tab.isGlyph());
    }

    @Test public void cpuShowsUseTemperatureCoresAndTopSpeedAndItsLastMinute() {
        ReadingDetails d = new ReadingDetails();
        d.onStats(stats(), 4000L);
        d.onStats(stats(), 6000L);
        StatusPopoverPage p = page(ReadingKind.CPU, d);
        assertEquals(Label.CPU_IN_USE, p.first.label);
        assertEquals("23%", p.first.value);
        assertEquals(Label.TEMPERATURE, p.second.label);
        assertEquals("38°C", p.second.value);
        assertEquals("8", p.foot[0].value);
        assertEquals("3.00 GHz", p.foot[1].value);
        assertEquals(2, p.lineCount);
        assertEquals(6000L, p.spanMs);
        assertEquals(true, StatusPopoverPage.hasProcesses(ReadingKind.CPU));
    }

    @Test public void aReadingThePhoneDoesNotExposeIsADashWithItsReason() {
        ReadingDetails d = new ReadingDetails();
        SystemStatsController.Stats s = stats();
        s.hardware = new HardwareStats(HardwareStats.UNKNOWN, -1, -1, Float.NaN, Float.NaN, Float.NaN,
            Collections.<HardwareStats.Cluster>emptyList());
        d.onStats(s, 1000L);
        StatusPopoverPage p = page(ReadingKind.CPU, d);
        assertNull(p.second.value);
        assertEquals(Missing.NOT_EXPOSED, p.second.missing);
        assertEquals(Missing.NOT_EXPOSED, p.foot[1].missing);
    }

    @Test public void beforeAnySampleEveryReadingIsWaitingNotMissing() {
        StatusPopoverPage p = page(ReadingKind.CPU, new ReadingDetails());
        assertEquals(Missing.NOT_YET, p.first.missing);
        assertEquals(Missing.NOT_YET, p.second.missing);
        assertEquals(0, p.lineCount);
    }

    @Test public void memoryShowsUsedLargeItsShareTheAllocationAndItsLastMinute() {
        ReadingDetails d = new ReadingDetails();
        d.onStats(stats(), 1000L);
        StatusPopoverPage p = page(ReadingKind.RAM, d);
        assertEquals(Label.MEMORY_USED, p.first.label);
        assertEquals("6.0 GB", p.first.value);
        assertEquals("75%", p.second.value);
        assertEquals(Label.USED, p.foot[0].label);
        assertEquals("6.0 GB", p.foot[0].value);
        assertEquals("2.0 GB", p.foot[1].value);
        assertEquals("8.0 GB", p.extra.value);
        assertEquals(0.75f, p.share, 0.001f);
        assertEquals(75f, p.line[0], 0f);
        assertEquals(true, StatusPopoverPage.hasProcesses(ReadingKind.RAM));
        assertEquals(false, StatusPopoverPage.hasProcesses(ReadingKind.BATTERY));
    }

    @Test public void batteryShowsChargeStatusTemperatureAndWhatFeedsIt() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(51, 312, true, false);
        d.batteryPlugged = 2;
        StatusPopoverPage p = page(ReadingKind.BATTERY, d);
        assertEquals("51%", p.first.value);
        assertEquals(Word.CHARGING, p.note.word);
        assertEquals("31°C", p.foot[1].value);
        assertEquals(Word.USB, p.source.word);
        assertEquals(0.51f, p.share, 0.001f);
        assertEquals(true, p.charging);
        assertEquals(Label.UNTIL_FULL, p.extra.label);
        assertEquals(Label.CHARGE_RATE, p.foot[0].label);
    }

    @Test public void onBatteryTheEstimateComesFromTheCurrentAndTheChargeLeft() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(50, 300, false, false);
        assertEquals("no current read yet", Missing.NOT_YET, page(ReadingKind.BATTERY, d).extra.missing);
        // 2,000 mAh left at half: a 4,000 mAh battery, drained at 500 mA.
        d.batteryFlow.offer(-500_000, 2_000_000, 50);
        StatusPopoverPage p = page(ReadingKind.BATTERY, d);
        assertEquals(Label.REMAINING, p.extra.label);
        assertEquals("≈ 4 h", p.extra.value);
        assertEquals(Label.DRAIN_RATE, p.foot[0].label);
        assertEquals("13% / h", p.foot[0].value);
        assertEquals(Word.UNPLUGGED, p.source.word);
    }

    @Test public void whileChargingThePhonesOwnTimeToFullWins() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(80, 300, true, false);
        d.batteryFlow.offer(1_000_000, 3_200_000, 80);
        d.batteryFullInMs = 50L * 60_000L;
        assertEquals("≈ 50 min", page(ReadingKind.BATTERY, d).extra.value);
    }

    @Test public void onAChargerThatHoldsTheBatteryThereIsNoEstimateOrRate() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(80, 300, false, false);
        d.batteryPlugged = 1;
        d.batteryFlow.offer(5_000, 3_200_000, 80);
        StatusPopoverPage p = page(ReadingKind.BATTERY, d);
        assertNull(p.extra.value);
        assertNull(p.foot[0].value);
        assertEquals(Word.CHARGER, p.source.word);
    }

    @Test public void aFullBatteryHasNoEstimate() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(100, 300, false, true);
        d.batteryPlugged = 1;
        StatusPopoverPage p = page(ReadingKind.BATTERY, d);
        assertNull(p.extra.value);
        assertEquals(Word.FULL, p.note.word);
        assertEquals(Word.CHARGER, p.source.word);
    }

    @Test public void aBatteryWithNoTemperatureSaysThePhoneDoesNotGiveIt() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(51, -1, false, false);
        StatusPopoverPage p = page(ReadingKind.BATTERY, d);
        assertEquals(Missing.NOT_EXPOSED, p.foot[1].missing);
        assertEquals(Word.ON_BATTERY, p.note.word);
    }

    @Test public void fahrenheitIsFollowed() {
        ReadingDetails d = new ReadingDetails();
        d.onBattery(51, 300, false, false);
        assertEquals("86°F", StatusPopoverPage.of(ReadingKind.BATTERY, d, true, HOUR, 0L).foot[1].value);
    }

    @Test public void weatherShowsNowFeelsLikeAndTheNextHoursFromThisOne() throws Exception {
        WeatherController.Weather w = new WeatherController.Weather();
        w.valid = true;
        w.currentC = 23.4;
        w.humidityPct = 61;
        w.locationName = "Salmiya";
        w.hourly.add(hourly("2026-12-01T14:00", 30));
        w.hourly.add(hourly("2026-12-01T15:00", 24));
        w.hourly.add(hourly("2026-12-01T16:00", 22));
        ReadingDetails d = new ReadingDetails();
        d.weather = w;
        StatusPopoverPage p = page(ReadingKind.WEATHER, d);
        assertEquals("23°", p.first.value);
        assertEquals(Label.HIGH_LOW, p.second.label);
        assertEquals(Missing.NOT_EXPOSED, p.second.missing);
        assertEquals(Missing.NOT_EXPOSED, p.foot[0].missing);
        assertEquals("61%", p.foot[1].value);
        assertEquals("Salmiya", p.extra.value);
        assertEquals(2, p.hours.length);
        assertEquals("15:00", p.hours[0].time);
        assertEquals("24°", p.hours[0].temperature);
        assertEquals(-1f, p.share, 0f);
    }

    @Test public void weatherShowsTodaysHighAndLowAndWhereNowStandsInThem() {
        WeatherController.Weather w = new WeatherController.Weather();
        w.valid = true;
        w.currentC = 15;
        w.daily.add(new WeatherController.Daily("2026-11-30", 30, 20, 0));
        w.daily.add(new WeatherController.Daily("2026-12-01", 19, 11, 3));
        ReadingDetails d = new ReadingDetails();
        d.weather = w;
        StatusPopoverPage p = page(ReadingKind.WEATHER, d);
        assertEquals("19° / 11°", p.second.value);
        assertEquals(0.5f, p.share, 0.001f);
    }

    @Test public void noWeatherYetIsWaiting() {
        StatusPopoverPage p = page(ReadingKind.WEATHER, new ReadingDetails());
        assertEquals(Missing.NOT_YET, p.first.missing);
        assertEquals(0, p.hours.length);
    }

    @Test public void aHeroValuesUnitIsFoundAfterItsNumber() {
        assertEquals(2, StatusPopoverPage.unitStart("10%"));
        assertEquals(3, StatusPopoverPage.unitStart("5.2 GB"));
        assertEquals(2, StatusPopoverPage.unitStart("17°"));
        assertEquals(2, StatusPopoverPage.unitStart("-4°"));
        assertEquals(0, StatusPopoverPage.unitStart("–"));
        assertEquals(1, StatusPopoverPage.unitStart("8"));
    }

    private static WeatherController.Hourly hourly(String iso, double c) throws Exception {
        Constructor<WeatherController.Hourly> make = WeatherController.Hourly.class.getDeclaredConstructor(
            String.class, double.class, int.class, boolean.class, int.class);
        make.setAccessible(true);
        return make.newInstance(iso, c, 0, true, -1);
    }
}
