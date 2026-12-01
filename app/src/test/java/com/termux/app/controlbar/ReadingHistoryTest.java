package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The popover's short history is a bounded ring, oldest first (#494). */
public class ReadingHistoryTest {

    @Test public void keepsSamplesOldestFirst() {
        ReadingHistory h = new ReadingHistory();
        h.add(10, 1000L);
        h.add(20, 3000L);
        assertEquals(2, h.size());
        assertEquals(10, h.value(0));
        assertEquals(20, h.value(1));
        assertEquals(4000L, h.spanMs(5000L));
    }

    @Test public void staysBoundedAndDropsTheOldest() {
        ReadingHistory h = new ReadingHistory();
        for (int i = 0; i < ReadingHistory.CAPACITY + 5; i++) h.add(i, i * 2000L);
        assertEquals(ReadingHistory.CAPACITY, h.size());
        assertEquals(5, h.value(0));
        assertEquals(ReadingHistory.CAPACITY + 4, h.value(ReadingHistory.CAPACITY - 1));
        float[] out = new float[ReadingHistory.CAPACITY];
        assertEquals(ReadingHistory.CAPACITY, h.copyTo(out));
        assertEquals(5f, out[0], 0f);
    }

    @Test public void aMinuteAtTheTwoSecondCadence() {
        assertEquals(60_000L, ReadingHistory.CAPACITY * 2000L);
    }

    @Test public void leavesUnknownSamplesOut() {
        ReadingHistory h = new ReadingHistory();
        h.add(-1, 1000L);
        assertEquals(0, h.size());
        assertEquals(0L, h.spanMs(9000L));
    }

    @Test public void clearForgetsEverything() {
        ReadingHistory h = new ReadingHistory();
        h.add(1, 1L);
        h.clear();
        assertEquals(0, h.size());
        h.add(7, 2L);
        assertEquals(7, h.value(0));
    }
}
