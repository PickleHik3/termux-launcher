package com.termux.privileged;

import org.junit.Test;

import static com.termux.privileged.PrivilegedBackendManager.FallbackAfterShizuku.KEEP_SHELL;
import static com.termux.privileged.PrivilegedBackendManager.FallbackAfterShizuku.NONE;
import static com.termux.privileged.PrivilegedBackendManager.FallbackAfterShizuku.SHELL;
import static com.termux.privileged.PrivilegedBackendManager.decideFallback;
import static org.junit.Assert.assertEquals;

public class PrivilegedBackendManagerFallbackTest {

    @Test
    public void masterOffAlwaysDropsToNothing() {
        assertEquals(NONE, decideFallback(false, true, true));
        assertEquals(NONE, decideFallback(false, false, true));
        assertEquals(NONE, decideFallback(false, false, false));
    }

    @Test
    public void aHealthyShellBackendIsKept() {
        assertEquals(KEEP_SHELL, decideFallback(true, true, true));
        assertEquals(KEEP_SHELL, decideFallback(true, true, false));
    }

    @Test
    public void withoutAHealthyShellTheSettingDecides() {
        assertEquals(SHELL, decideFallback(true, false, true));
        assertEquals(NONE, decideFallback(true, false, false));
    }
}
