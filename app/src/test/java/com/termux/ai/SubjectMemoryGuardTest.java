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
    public void aReadingBelowTheFloorBreachesOnceAndEndsTheThread() throws Exception {
        FakeProbe probe = new FakeProbe(GB);
        AtomicInteger breaches = new AtomicInteger();
        try (SubjectMemoryGuard guard = new SubjectMemoryGuard(probe, FLOOR, 2L, breaches::incrementAndGet)) {
            guard.start();
            assertTrue(guard.breached());
            assertEquals(GB, guard.lowestAvailableBytes());
            assertFalse(guard.isRunning());
            Thread.sleep(30L);
            assertEquals(1, breaches.get());
            assertEquals(1, probe.reads.get());
        }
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
            waitFor(guard::breached);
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
