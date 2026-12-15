package com.termux.ai;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SubjectMemoryGuardTest {
    private static final long GB = 1024L * 1024L * 1024L;
    private static final long FLOOR = SubjectMemoryGuard.FLOOR_BYTES;

    /** A probe whose reading the test sets; counts how often it is read. */
    private static final class FakeProbe implements SubjectMemoryGuard.Probe {
        volatile long available;
        volatile boolean low;
        final AtomicInteger reads = new AtomicInteger();

        FakeProbe(long available) {
            this.available = available;
        }

        @Override
        public long availableBytes() {
            reads.incrementAndGet();
            return available;
        }

        @Override
        public boolean lowMemory() {
            return low;
        }
    }

    private static void waitFor(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(2L);
        assertTrue("condition not met in time", condition.getAsBoolean());
    }

    @Test
    public void floorIsOnePointFiveGigabytes() {
        assertEquals(1536L * 1024L * 1024L, FLOOR);
        assertEquals(250L, SubjectMemoryGuard.POLL_MS);
    }

    @Test
    public void shouldStopBelowTheFloorOrWhenTheSystemSaysLow() {
        assertTrue(SubjectMemoryGuard.shouldStop(FLOOR - 1L, false, FLOOR));
        assertFalse(SubjectMemoryGuard.shouldStop(FLOOR, false, FLOOR));
        assertFalse(SubjectMemoryGuard.shouldStop(3L * GB, false, FLOOR));
        assertTrue(SubjectMemoryGuard.shouldStop(3L * GB, true, FLOOR));
        assertTrue(SubjectMemoryGuard.shouldStop(0L, false, FLOOR));
    }

    @Test
    public void anUnreadableReadingNeverStopsARun() {
        assertFalse(SubjectMemoryGuard.shouldStop(-1L, false, FLOOR));
        assertTrue(SubjectMemoryGuard.shouldStop(-1L, true, FLOOR));
    }

    @Test
    public void aReadingBelowTheSoftFloorAsksForTheCancelOnceAndKeepsWatching() throws Exception {
        FakeProbe probe = new FakeProbe(GB);
        AtomicInteger breaches = new AtomicInteger();
        SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, breaches::incrementAndGet);
        guard.start();
        assertTrue(guard.breached());
        assertEquals(GB, guard.lowestAvailableBytes());
        assertTrue(guard.isRunning());
        Thread.sleep(30L);
        assertEquals(1, breaches.get());
        assertFalse(guard.killed());
        guard.close();
        assertFalse(guard.isRunning());
    }

    private static final long HARD = SubjectMemoryGuard.HARD_FLOOR_BYTES;
    private static final long GRACE = SubjectMemoryGuard.GRACE_MS;

    @Test
    public void theHardStopConstantsAreOneGigabyteAndTwoSeconds() {
        assertEquals(GB, HARD);
        assertEquals(2000L, GRACE);
    }

    @Test
    public void aMeasurementFloorIsClampedBetween256MbAndTheDefault() {
        assertEquals(256L, SubjectMemoryGuard.clampFloorMb(0L));
        assertEquals(256L, SubjectMemoryGuard.clampFloorMb(255L));
        assertEquals(256L, SubjectMemoryGuard.clampFloorMb(256L));
        assertEquals(1000L, SubjectMemoryGuard.clampFloorMb(1000L));
        assertEquals(1536L, SubjectMemoryGuard.clampFloorMb(1536L));
        assertEquals(1536L, SubjectMemoryGuard.clampFloorMb(8000L));
        assertEquals(256L, SubjectMemoryGuard.clampFloorMb(-50L));
    }

    @Test
    public void floorTextParsesToAClampedNumberOrNoneOrInvalid() {
        assertEquals(SubjectMemoryGuard.NO_FLOOR, SubjectMemoryGuard.floorMbOf(null));
        assertEquals(SubjectMemoryGuard.NO_FLOOR, SubjectMemoryGuard.floorMbOf("  "));
        assertEquals(1000L, SubjectMemoryGuard.floorMbOf(" 1000 "));
        assertEquals(256L, SubjectMemoryGuard.floorMbOf("10"));
        assertEquals(1536L, SubjectMemoryGuard.floorMbOf("99999"));
        assertEquals(SubjectMemoryGuard.INVALID_FLOOR, SubjectMemoryGuard.floorMbOf("lots"));
        assertEquals(SubjectMemoryGuard.INVALID_FLOOR, SubjectMemoryGuard.floorMbOf("1.5"));
    }

    @Test
    public void floorsAreTheDefaultsWithoutAnOptionAndHalfForTheHardFloorWithOne() {
        SubjectMemoryGuard.Floors none = SubjectMemoryGuard.floorsFor(SubjectMemoryGuard.NO_FLOOR, FLOOR, HARD);
        assertEquals(1536L * 1024L * 1024L, none.softBytes);
        assertEquals(1024L * 1024L * 1024L, none.hardBytes);
        assertEquals(true, none.lowMemoryCancels);
        SubjectMemoryGuard.Floors custom = SubjectMemoryGuard.floorsFor(1000L, FLOOR, HARD);
        assertEquals(1000L * 1024L * 1024L, custom.softBytes);
        assertEquals(500L * 1024L * 1024L, custom.hardBytes);
        assertEquals(false, custom.lowMemoryCancels);
        assertEquals(256L * 1024L * 1024L, SubjectMemoryGuard.floorsFor(1L, FLOOR, HARD).softBytes);
    }

    @Test
    public void theLowMemoryFlagAloneCancelsOnlyWithoutACustomFloor() {
        long plenty = 3L * GB;
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(plenty, true, -1L, false, FLOOR, HARD, GRACE, true));
        assertEquals(SubjectMemoryGuard.Action.NONE,
            SubjectMemoryGuard.decide(plenty, true, -1L, false, FLOOR, HARD, GRACE, false));
        // The numeric floors and the grace-period hard stop stay in force at the lowered floors.
        long soft = 1000L * 1024L * 1024L;
        long hard = soft / 2L;
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(soft - 1L, true, -1L, false, soft, hard, GRACE, false));
        assertEquals(SubjectMemoryGuard.Action.KILL,
            SubjectMemoryGuard.decide(hard - 1L, true, -1L, false, soft, hard, GRACE, false));
        assertEquals(SubjectMemoryGuard.Action.KILL,
            SubjectMemoryGuard.decide(soft - 1L, true, GRACE, false, soft, hard, GRACE, false));
    }

    @Test
    public void decideCancelsOnASoftBreachAndKillsUnderTheHardFloor() {
        SubjectMemoryGuard.Action none = SubjectMemoryGuard.Action.NONE;
        assertEquals(none, SubjectMemoryGuard.decide(2L * GB, false, -1L, false, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(FLOOR - 1L, false, -1L, false, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(2L * GB, true, -1L, false, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(HARD, false, -1L, false, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.KILL,
            SubjectMemoryGuard.decide(HARD - 1L, false, -1L, false, FLOOR, HARD, GRACE));
    }

    @Test
    public void decideKillsOnceASoftBreachHasStoodForTheGrace() {
        assertEquals(SubjectMemoryGuard.Action.CANCEL,
            SubjectMemoryGuard.decide(GB + 1L, false, GRACE - 1L, false, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.KILL,
            SubjectMemoryGuard.decide(GB + 1L, false, GRACE, false, FLOOR, HARD, GRACE));
        // Memory that recovered above the floor is not killed for an old breach... but the run is
        // still going and the cancel has not landed, so the grace decides, not the reading.
        assertEquals(SubjectMemoryGuard.Action.KILL,
            SubjectMemoryGuard.decide(3L * GB, false, GRACE + 500L, false, FLOOR, HARD, GRACE));
    }

    @Test
    public void decideDoesNothingOnceTheRunHasEnded() {
        assertEquals(SubjectMemoryGuard.Action.NONE,
            SubjectMemoryGuard.decide(10L, true, GRACE * 5, true, FLOOR, HARD, GRACE));
        assertEquals(SubjectMemoryGuard.Action.NONE,
            SubjectMemoryGuard.decide(10L, false, -1L, true, FLOOR, HARD, GRACE));
    }

    @Test
    public void anUnknownReadingIsNeverKilledForUnlessTheGraceRanOut() {
        assertEquals(SubjectMemoryGuard.Action.NONE,
            SubjectMemoryGuard.decide(-1L, false, -1L, false, FLOOR, HARD, GRACE));
    }

    @Test
    public void killerIsANoOpOutsideTheRuntimeProcess() {
        AtomicInteger ended = new AtomicInteger();
        SubjectMemoryGuard.killerFor(false, ended::incrementAndGet).kill();
        assertEquals(0, ended.get());
        SubjectMemoryGuard.killerFor(true, ended::incrementAndGet).kill();
        assertEquals(1, ended.get());
    }

    @Test
    public void aReadingUnderTheHardFloorKillsAtOnceAndEndsTheThread() throws Exception {
        FakeProbe probe = new FakeProbe(HARD - 1L);
        AtomicInteger breaches = new AtomicInteger();
        AtomicInteger kills = new AtomicInteger();
        SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, HARD, GRACE, 2L,
            breaches::incrementAndGet, kills::incrementAndGet);
        guard.start();
        assertTrue(guard.killed());
        assertEquals(1, kills.get());
        assertEquals(1, breaches.get());
        assertFalse(guard.isRunning());
        guard.close();
        assertEquals(1, kills.get());
    }

    @Test
    public void aSoftBreachThatOutlivesTheGraceKillsOnce() throws Exception {
        FakeProbe probe = new FakeProbe(GB + 1L);
        AtomicInteger kills = new AtomicInteger();
        SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, HARD, 30L, 2L, () -> { },
            kills::incrementAndGet);
        guard.start();
        assertTrue(guard.breached());
        assertEquals(0, kills.get());
        waitFor(guard::killed);
        Thread.sleep(30L);
        assertEquals(1, kills.get());
        guard.close();
    }

    @Test
    public void aRunThatEndsBeforeTheGraceIsNeverKilled() throws Exception {
        FakeProbe probe = new FakeProbe(GB + 1L);
        AtomicInteger kills = new AtomicInteger();
        SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, HARD, 100L, 2L, () -> { },
            kills::incrementAndGet);
        guard.start();
        guard.close();
        Thread.sleep(150L);
        assertEquals(0, kills.get());
        assertFalse(guard.killed());
    }

    @Test
    public void aBreachAfterStartIsCaughtByThePoll() throws Exception {
        FakeProbe probe = new FakeProbe(4L * GB);
        AtomicInteger breaches = new AtomicInteger();
        try (SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, breaches::incrementAndGet)) {
            guard.start();
            assertFalse(guard.breached());
            probe.available = 2L * GB;
            probe.available = GB;
            // The guard raises its flag just before it calls back: wait for the call itself.
            waitFor(() -> breaches.get() == 1);
            assertTrue(guard.breached());
            assertEquals(1, breaches.get());
            assertEquals(GB, guard.lowestAvailableBytes());
        }
    }

    @Test
    public void theSystemLowMemoryFlagBreaches() throws Exception {
        FakeProbe probe = new FakeProbe(4L * GB);
        probe.low = true;
        AtomicInteger breaches = new AtomicInteger();
        try (SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, breaches::incrementAndGet)) {
            guard.start();
            assertTrue(guard.breached());
            assertEquals(4L * GB, guard.lowestAvailableBytes());
        }
        assertEquals(1, breaches.get());
    }

    @Test
    public void closeStopsThePollingThreadAndNoReadFollows() throws Exception {
        FakeProbe probe = new FakeProbe(4L * GB);
        SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, () -> { });
        guard.start();
        assertTrue(guard.isRunning());
        waitFor(() -> probe.reads.get() >= 3);
        guard.close();
        assertFalse(guard.isRunning());
        int reads = probe.reads.get();
        Thread.sleep(40L);
        assertEquals(reads, probe.reads.get());
        assertFalse(guard.breached());
        guard.close();
    }

    @Test
    public void closeBeforeStartIsHarmlessAndLowestKeepsTheSmallestReading() throws Exception {
        SubjectMemoryGuard never = new SubjectMemoryGuard(new FakeProbe(GB), FLOOR, 2L, () -> { });
        never.close();
        assertEquals(-1L, never.lowestAvailableBytes());

        FakeProbe probe = new FakeProbe(5L * GB);
        try (SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, () -> { })) {
            guard.start();
            probe.available = 3L * GB;
            waitFor(() -> guard.lowestAvailableBytes() == 3L * GB);
            probe.available = 4L * GB;
            int reads = probe.reads.get();
            waitFor(() -> probe.reads.get() > reads + 2);
            assertEquals(3L * GB, guard.lowestAvailableBytes());
        }
    }
}
