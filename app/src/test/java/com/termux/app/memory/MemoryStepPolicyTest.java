package com.termux.app.memory;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MemoryStepPolicyTest {

    private static final long MB = 1024L * 1024L;
    private static final long THRESHOLD = 200L * MB;

    @Test
    public void theLauncherStartsLettingGoAtTwiceTheSystemsThresholdAndGoesDeeperAsMemoryFalls() {
        assertEquals(MemoryStep.NONE, MemoryStepPolicy.stepFor(500 * MB, THRESHOLD, false));
        assertEquals(MemoryStep.FAR, MemoryStepPolicy.stepFor(390 * MB, THRESHOLD, false));
        assertEquals(MemoryStep.NEIGHBOURS, MemoryStepPolicy.stepFor(290 * MB, THRESHOLD, false));
        assertEquals(MemoryStep.FRONT_ONLY, MemoryStepPolicy.stepFor(230 * MB, THRESHOLD, false));
        assertEquals("the system calling memory low is the last step",
            MemoryStep.FRONT_ONLY, MemoryStepPolicy.stepFor(900 * MB, THRESHOLD, true));
        assertEquals("no threshold is no evidence",
            MemoryStep.NONE, MemoryStepPolicy.stepFor(10 * MB, 0L, false));
    }

    @Test
    public void whatWasLetGoStaysLetGoUntilMemoryIsBackWithRoomToSpare() {
        MemoryStep step = MemoryStepPolicy.next(MemoryStep.NONE, 290 * MB, THRESHOLD, false);
        assertEquals(MemoryStep.NEIGHBOURS, step);
        assertEquals("a shallower reading keeps the step",
            MemoryStep.NEIGHBOURS, MemoryStepPolicy.next(step, 390 * MB, THRESHOLD, false));
        assertEquals("just above the first line is not yet relief",
            MemoryStep.NEIGHBOURS, MemoryStepPolicy.next(step, 420 * MB, THRESHOLD, false));
        assertEquals("a deeper reading goes deeper at once",
            MemoryStep.FRONT_ONLY, MemoryStepPolicy.next(step, 230 * MB, THRESHOLD, false));
        assertEquals(MemoryStep.NONE, MemoryStepPolicy.next(step, 490 * MB, THRESHOLD, false));
    }

    @Test
    public void eachStepIsAndroidsRunningLevelOfTheSameMeaning() {
        assertEquals(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE, MemoryStep.FAR.trimLevel());
        assertEquals(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, MemoryStep.NEIGHBOURS.trimLevel());
        assertEquals(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            MemoryStep.FRONT_ONLY.trimLevel());
        for (MemoryStep step : MemoryStep.values()) {
            if (step != MemoryStep.NONE) assertEquals(step, MemoryStepPolicy.fromRunningLevel(step.trimLevel()));
        }
    }
}
