package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AssistantJobTest {
    @Test
    public void aCommandCutShortWithTheAppHasNoTime() {
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        AssistantJob.Step back = AssistantJob.fromJson(runs.toJson()).ended().last();
        assertEquals(AssistantJob.State.STOPPED, back.state);
        assertEquals(-1L, back.tookMs);
    }

    @Test
    public void aCommandStoppedByTheUserHasItsTime() {
        AssistantJob runs = AssistantJob.NONE.with("make", AssistantJob.State.RUNNING, null, 0, false);
        AssistantJob.Step last = runs.ended().last();
        assertTrue(last.tookMs >= 0L);
        assertEquals(last.tookMs, AssistantJob.fromJson(runs.ended().toJson()).last().tookMs);
    }
}
