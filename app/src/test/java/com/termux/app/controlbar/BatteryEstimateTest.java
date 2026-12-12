package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The battery tab's estimate: units, smoothing, the sums and how they read. */
public class BatteryEstimateTest {

    @Test public void milliUnitsAreReadAsMicroUnits() {
        assertEquals(500_000L, BatteryEstimate.microAmps(-500));
        assertEquals(500_000L, BatteryEstimate.microAmps(500_000));
        assertEquals(2_000_000L, BatteryEstimate.microAmpHours(2000, 50));
        assertEquals(2_000_000L, BatteryEstimate.microAmpHours(2_000_000, 50));
        assertEquals(0L, BatteryEstimate.microAmps(Integer.MIN_VALUE));
        assertEquals(0L, BatteryEstimate.microAmpHours(Integer.MIN_VALUE, 50));
    }

    @Test public void aNearlyEmptyBatteryInMicroUnitsIsNotReadAsMilliUnits() {
        // 1% of a 5,000 mAh battery: 50,000 uAh left, which the full battery shows is micro.
        assertEquals(50_000L, BatteryEstimate.microAmpHours(50_000, 1));
        assertEquals(50_000L, BatteryEstimate.microAmpHours(50, 1));
    }

    @Test public void theCurrentIsSmoothedAndResetWhenTheChargerChanges() {
        BatteryEstimate.Flow flow = new BatteryEstimate.Flow();
        flow.offer(-400_000, 2_000_000, 50);
        assertEquals(400_000f, flow.microAmps(), 1f);
        flow.offer(-800_000, 2_000_000, 50);
        assertEquals(400_000f + BatteryEstimate.SMOOTHING * 400_000f, flow.microAmps(), 1f);
        flow.offer(Integer.MIN_VALUE, Integer.MIN_VALUE, 50);
        assertTrue("a missing reading keeps the last", flow.microAmps() > 0f);
        flow.reset();
        assertEquals(0f, flow.microAmps(), 0f);
    }

    @Test public void hoursRunToEmptyOnBatteryAndToFullWhileCharging() {
        // Half of a 4,000 mAh battery at 500 mA: four hours either way.
        assertEquals(4f, BatteryEstimate.hours(50, 2_000_000L, 500_000f, false), 0.001f);
        assertEquals(4f, BatteryEstimate.hours(50, 2_000_000L, 500_000f, true), 0.001f);
        assertEquals(12.5f, BatteryEstimate.percentPerHour(50, 2_000_000L, 500_000f), 0.001f);
    }

    @Test public void anEstimateNoPhoneCouldGiveIsNone() {
        assertTrue(Float.isNaN(BatteryEstimate.hours(50, 2_000_000L, 0f, false)));
        assertTrue(Float.isNaN(BatteryEstimate.hours(0, 2_000_000L, 500_000f, false)));
        assertTrue("a thousand hours is noise", Float.isNaN(BatteryEstimate.hours(50, 2_000_000L, 1_000f, false)));
        assertTrue(Float.isNaN(BatteryEstimate.percentPerHour(50, 0L, 500_000f)));
    }

    @Test public void durationsReadToFiveMinutesThenToTheHour() {
        assertEquals("≈ 5 min", BatteryEstimate.duration(1f / 60f));
        assertEquals("≈ 40 min", BatteryEstimate.duration(41f / 60f));
        assertEquals("58 minutes round up to the hour, not to 60 min",
            "≈ 1 h", BatteryEstimate.duration(58f / 60f));
        assertEquals("≈ 1 h", BatteryEstimate.duration(1f));
        assertEquals("≈ 5 h 40 min", BatteryEstimate.duration(5f + 41f / 60f));
        assertEquals("≈ 12 h", BatteryEstimate.duration(12.4f));
        assertEquals("8.0% / h", BatteryEstimate.rate(8f));
        assertEquals("13% / h", BatteryEstimate.rate(12.5f));
    }
}
