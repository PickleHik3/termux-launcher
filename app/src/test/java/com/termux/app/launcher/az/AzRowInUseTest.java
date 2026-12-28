package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AzRowInUseTest {

    /** Home's letters on a side used to leave a Workspace's Dock with letters that did nothing. */
    @Test
    public void theLettersInTheDockInFrontAreTheOnesScrubbed() {
        assertEquals(AzRowInUse.DOCK, AzRowInUse.of(true, true));
        assertEquals(AzRowInUse.DOCK, AzRowInUse.of(true, false));
        assertEquals("on Home its own", AzRowInUse.SIDE_COLUMN, AzRowInUse.of(false, true));
    }
}
