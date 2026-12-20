package com.termux.app.memory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class LowMemoryKillsTest {

    private static final String MAIN = "com.termux";
    private static final String RUNTIME = "com.termux:tai_runtime";
    private static final int LOW_MEMORY = LowMemoryKills.REASON_LOW_MEMORY;
    private static final int CRASH = 4;

    private static LowMemoryKills.Exit exit(String process, int reason, long ms) {
        return new LowMemoryKills.Exit(process, reason, ms);
    }

    private static long counted(List<LowMemoryKills.Exit> exits, List<LowMemoryKills.Resident> residents) {
        return LowMemoryKills.newestCounted(exits, MAIN, RUNTIME, residents, 0L);
    }

    @Test
    public void onlyALowMemoryKillOfTheLaunchersOwnProcessCounts() {
        List<LowMemoryKills.Exit> exits = Arrays.asList(
            exit(RUNTIME, LOW_MEMORY, 900),
            exit("com.termux:linuxwindows", LOW_MEMORY, 950),
            exit(MAIN, CRASH, 980),
            exit(MAIN, LOW_MEMORY, 500));
        assertEquals(500, counted(exits, Collections.emptyList()));
        assertEquals(0, counted(Collections.singletonList(exit(RUNTIME, LOW_MEMORY, 900)),
            Collections.emptyList()));
    }

    @Test
    public void aKillWhileAnAiModelWasResidentIsPutDownToTheModel() {
        List<LowMemoryKills.Exit> exits = Collections.singletonList(exit(MAIN, LOW_MEMORY, 500));
        assertEquals(0, counted(exits, Collections.singletonList(new LowMemoryKills.Resident(400, 600))));
        assertEquals("a model unloaded before the kill clears it",
            500, counted(exits, Collections.singletonList(new LowMemoryKills.Resident(100, 300))));
    }

    @Test
    public void aSpanTheRuntimeNeverClosedEndsWithTheRuntimesNextExit() {
        List<LowMemoryKills.Resident> open = Collections.singletonList(new LowMemoryKills.Resident(100, -1));
        assertEquals("the runtime died at 200, long before the kill",
            500, counted(Arrays.asList(exit(RUNTIME, CRASH, 200), exit(MAIN, LOW_MEMORY, 500)), open));
        assertEquals("no runtime exit on record: still resident",
            0, counted(Collections.singletonList(exit(MAIN, LOW_MEMORY, 500)), open));
        long late = 100 + LowMemoryKills.OPEN_SPAN_MAX_MS + 1;
        assertEquals("but not forever: Android forgets old exits",
            late, counted(Collections.singletonList(exit(MAIN, LOW_MEMORY, late)), open));
        assertEquals("unless the runtime still runs, holding a model kept loaded",
            0, LowMemoryKills.newestCounted(Collections.singletonList(exit(MAIN, LOW_MEMORY, late)),
                MAIN, RUNTIME, open, 0L, true));
    }

    @Test
    public void aCountedKillStepsTheTierDownForThreeDays() {
        long kill = 1_000_000L;
        assertFalse(LowMemoryKills.steppedDown(0L, kill));
        assertTrue(LowMemoryKills.steppedDown(kill, kill + LowMemoryKills.RECOVERY_MS - 1));
        assertFalse(LowMemoryKills.steppedDown(kill, kill + LowMemoryKills.RECOVERY_MS));
        assertEquals("a kill counted before outlives Android's records",
            kill, LowMemoryKills.newestCounted(Collections.emptyList(), MAIN, RUNTIME,
                Collections.emptyList(), kill));
    }
}
