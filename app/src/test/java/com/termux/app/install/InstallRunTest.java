package com.termux.app.install;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class InstallRunTest {

    @Test public void aCharacterCutAtTheEndOfARead() {
        byte[] whole = "ok ✓".getBytes(StandardCharsets.UTF_8); // ✓ is three bytes
        assertEquals(whole.length, InstallRun.utf8Boundary(whole));
        for (int cut = 1; cut <= 2; cut++) {
            byte[] part = java.util.Arrays.copyOf(whole, whole.length - cut);
            assertEquals("waits for the rest of ✓", 3, InstallRun.utf8Boundary(part));
        }
        assertEquals(0, InstallRun.utf8Boundary(new byte[0]));
        assertEquals(2, InstallRun.utf8Boundary("ab".getBytes(StandardCharsets.UTF_8)));
    }
}
