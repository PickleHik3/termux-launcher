package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class LinuxWindowsProotTest {

    private static final String SOCKET = "/data/data/pkg/files/usr/tmp/wayland-0";

    @Test
    public void nothingIsBound_aDefaultLoginHasThePrefixAtItsOwnPath() {
        assertTrue(LinuxWindowsProot.binds(SOCKET).isEmpty());
    }

    @Test
    public void theEnvironmentNamesTheSocketAtTheSamePathAsOutsideAndXwayland() {
        assertEquals(Arrays.asList("WAYLAND_DISPLAY=/data/data/pkg/files/usr/tmp/wayland-0", "DISPLAY=:2",
                "GDK_BACKEND=wayland,x11", "QT_QPA_PLATFORM=wayland;xcb"),
            LinuxWindowsProot.env(SOCKET, 2));
    }

    @Test
    public void noDisplayLineWithoutXwayland() {
        for (String line : LinuxWindowsProot.env(SOCKET, LinuxWindowsEnv.NO_X_DISPLAY)) {
            assertFalse(line, line.startsWith("DISPLAY="));
        }
    }

    @Test(expected = IllegalArgumentException.class)
    public void aRelativeSocketPathIsRefused() {
        LinuxWindowsProot.env("wayland-0", 1);
    }
}
