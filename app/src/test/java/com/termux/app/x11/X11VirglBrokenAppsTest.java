package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class X11VirglBrokenAppsTest {

    private static final X11GpuProbe.Profile VIRGL = X11GpuProbe.Profile.VIRGL;

    @Test public void firefoxOnEitherVirglWayDrawsInSoftware() {
        assertTrue(X11VirglBrokenApps.drawsInSoftware("firefox", VIRGL));
        assertTrue(X11VirglBrokenApps.drawsInSoftware("firefox-esr", X11GpuProbe.Profile.VIRGL_ANGLE));
        assertTrue(X11VirglBrokenApps.drawsInSoftware("org.mozilla.firefox", VIRGL));
    }

    @Test public void firefoxOnOtherWaysKeepsItsWay() {
        assertFalse(X11VirglBrokenApps.drawsInSoftware("firefox", X11GpuProbe.Profile.TURNIP_ZINK));
        assertFalse(X11VirglBrokenApps.drawsInSoftware("firefox", X11GpuProbe.Profile.VULKAN_WRAPPER));
        assertFalse(X11VirglBrokenApps.drawsInSoftware("firefox", null));
    }

    @Test public void otherAppsOnVirglKeepIt() {
        assertFalse(X11VirglBrokenApps.drawsInSoftware("xterm", VIRGL));
        assertFalse(X11VirglBrokenApps.drawsInSoftware(null, VIRGL));
    }
}
