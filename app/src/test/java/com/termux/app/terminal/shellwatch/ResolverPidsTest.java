package com.termux.app.terminal.shellwatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ResolverPidsTest {

    @Test
    public void aShellIsListedOnceAndNoProcessIsNot() {
        List<Integer> pids = new ArrayList<>();
        assertTrue(ResolverPids.add(pids, 10));
        assertFalse(ResolverPids.add(pids, 10));
        assertFalse(ResolverPids.add(pids, 0));
        assertFalse(ResolverPids.add(pids, -1));
        assertTrue(ResolverPids.add(pids, 11));
        assertEquals(Arrays.asList(10, 11), pids);
    }
}
