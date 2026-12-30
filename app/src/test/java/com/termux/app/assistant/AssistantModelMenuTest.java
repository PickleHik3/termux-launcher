package com.termux.app.assistant;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AssistantModelMenuTest {
    private static final List<String> NONE = Collections.emptyList();

    private static AssistantModelMenu.Online online(String current, List<String> used, List<String> all) {
        return new AssistantModelMenu.Online(true, current, used, all);
    }

    @Test
    public void allOfTheServicesModelsStandInItsOwnOrder() {
        List<String> all = Arrays.asList("m", "b", "z", "d", "e", "f", "a");
        AssistantModelMenu.Online online = online("e", Arrays.asList("e", "b", "gone"), all);
        assertEquals(all, online.shown());
        assertFalse(online.saysNothing());
        // Typed by hand: after what the service lists.
        assertEquals(Arrays.asList("a", "typed"), online("typed", NONE, Arrays.asList("a")).shown());
    }

    @Test
    public void aDownloadThatGoesOnKeepsTheRows() {
        assertTrue(AssistantModelMenu.countsOnly(at(AssistantModelStatus.Kind.DOWNLOADING, 3), at(AssistantModelStatus.Kind.DOWNLOADING, 4)));
        assertFalse(AssistantModelMenu.countsOnly(at(AssistantModelStatus.Kind.DOWNLOADING, 99), at(AssistantModelStatus.Kind.DOWNLOADED, -1)));
    }

    private static AssistantModelStatus.Snapshot at(AssistantModelStatus.Kind kind, int percent) {
        AssistantModelStatus.Entry two = new AssistantModelStatus.Entry(AssistantModelStatus.MODEL_E2B, new AssistantModelStatus.State(kind, percent));
        return new AssistantModelStatus.Snapshot(two, two, new AssistantModelStatus.Entry(AssistantModelStatus.MODEL_E4B,
            new AssistantModelStatus.State(AssistantModelStatus.Kind.NOT_DOWNLOADED, -1)));
    }

    @Test
    public void aServiceThatDoesNotSayStillHasWhatWasUsed() {
        AssistantModelMenu.Online silent = online("e", Arrays.asList("e", "b"), NONE);
        assertEquals(Arrays.asList("e", "b"), silent.shown());
        assertTrue(silent.saysNothing());
        // While it is asked nothing leads further.
        assertFalse(online("e", NONE, null).saysNothing());
    }
}
