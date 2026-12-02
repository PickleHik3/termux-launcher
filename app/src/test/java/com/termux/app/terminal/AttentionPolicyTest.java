package com.termux.app.terminal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AttentionPolicyTest {

    @Test
    public void focusedPaneInFrontIsLookedAt() {
        assertTrue(AttentionPolicy.isLookedAt(true, true, true, false, false));
    }

    @Test
    public void unfocusedPaneIsNot() {
        assertFalse(AttentionPolicy.isLookedAt(true, true, false, false, true));
    }

    @Test
    public void launcherAwayOrTerminalOffScreenIsNot() {
        assertFalse(AttentionPolicy.isLookedAt(false, true, true, false, false));
        assertFalse(AttentionPolicy.isLookedAt(true, false, true, false, false));
    }

    @Test
    public void terlReadsItsOwnFocusNotThePaneWall() {
        assertTrue(AttentionPolicy.isLookedAt(true, true, false, true, true));
        assertFalse(AttentionPolicy.isLookedAt(true, true, true, true, false));
    }

    @Test
    public void terlIgnoresTheWallsPage() {
        assertTrue(AttentionPolicy.isLookedAt(true, false, false, true, true));
        assertFalse(AttentionPolicy.isLookedAt(false, false, false, true, true));
    }
}
