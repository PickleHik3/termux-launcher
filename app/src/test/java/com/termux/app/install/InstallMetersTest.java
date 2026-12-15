package com.termux.app.install;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class InstallMetersTest {

    @Test public void aRateIsBytesASecondAndNeverNegative() {
        assertEquals(2_000_000, InstallMeters.ratePerSecond(1_000_000, 3_000_000, 1000));
        assertEquals(1_000_000, InstallMeters.ratePerSecond(0, 2_000_000, 2000));
        assertEquals("a counter that reset", 0, InstallMeters.ratePerSecond(5, 1, 1000));
        assertEquals("no time passed", 0, InstallMeters.ratePerSecond(0, 10, 0));
        assertEquals("unsupported counter", 0, InstallMeters.ratePerSecond(-1, 10, 1000));
    }

    @Test public void cpuIsTheRunsShareOfEveryCoresTime() {
        // 2 seconds of ticks at 100 Hz over one second on 8 cores: a quarter of the phone.
        assertEquals(25, InstallMeters.cpuPercent(0, 200, 1000, 8, 100));
        assertEquals("never past everything", 100, InstallMeters.cpuPercent(0, 5000, 1000, 8, 100));
        assertEquals(0, InstallMeters.cpuPercent(300, 100, 1000, 8, 100));
        assertEquals(0, InstallMeters.cpuPercent(0, 100, 1000, 0, 100));
    }

    @Test public void aStatLineGivesItsGroupAndAllItsTicks() {
        String stat = "4321 (dpkg) R 4300 4300 4300 0 -1 4194560 120 0 0 0 70 30 5 2 20 0 1 0 999 0 0";
        assertArrayEquals(new long[] {4300, 107}, InstallMeters.groupAndTicks(stat));
        String odd = "77 (a) b (c)) S 1 50 50 0 -1 0 0 0 0 0 1 2 3 4 20 0 1 0 0 0 0";
        assertArrayEquals("a name with brackets and spaces", new long[] {50, 10}, InstallMeters.groupAndTicks(odd));
        assertNull(InstallMeters.groupAndTicks("garbage"));
        assertNull(InstallMeters.groupAndTicks(null));
    }

    @Test public void freeMemoryIsMemAvailable() {
        String meminfo = "MemTotal:       11530736 kB\nMemFree:          445604 kB\nMemAvailable:    4624892 kB\n";
        assertEquals(4624892L * 1024, InstallMeters.memAvailableBytes(meminfo));
        assertEquals(-1, InstallMeters.memAvailableBytes("MemTotal: 1 kB\n"));
        assertEquals(-1, InstallMeters.memAvailableBytes(null));
    }

    @Test public void theHistoryKeepsTheLastMinuteOldestFirst() {
        InstallMeters.History history = new InstallMeters.History();
        for (int i = 0; i < InstallMeters.HISTORY + 5; i++) history.add(i);
        float[] out = new float[InstallMeters.HISTORY];
        assertEquals(InstallMeters.HISTORY, history.copyTo(out));
        assertEquals(5f, out[0], 0f);
        assertEquals(InstallMeters.HISTORY + 4f, out[InstallMeters.HISTORY - 1], 0f);
        assertEquals(InstallMeters.HISTORY + 4f, history.max(), 0f);
    }

    @Test public void theGraphsStayForTheSameRunSampledWithinTheirSpan() {
        long span = InstallMeters.HISTORY * InstallSampler.PERIOD_MS;
        assertTrue(InstallUi.Meters.keepsGraphs(100, 100, 5_000, 5_000 + span));
        assertFalse(InstallUi.Meters.keepsGraphs(100, 100, 5_000, 5_001 + span));
        assertFalse(InstallUi.Meters.keepsGraphs(100, 200, 5_000, 5_000));
        assertFalse(InstallUi.Meters.keepsGraphs(100, 100, -1, 5_000));
    }

    @Test public void aClearedHistoryHoldsNothing() {
        InstallMeters.History history = new InstallMeters.History();
        history.add(3);
        history.add(5);
        history.clear();
        assertEquals(0, history.count());
        assertEquals(0f, history.max(), 0f);
        history.add(7);
        float[] out = new float[InstallMeters.HISTORY];
        assertEquals(1, history.copyTo(out));
        assertEquals(7f, out[0], 0f);
    }
}
