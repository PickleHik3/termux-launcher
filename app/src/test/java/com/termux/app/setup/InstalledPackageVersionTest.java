package com.termux.app.setup;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class InstalledPackageVersionTest {

    @Test public void dpkgFindsTheNamedPackageOnly() {
        String status = "Package: pulseaudio-glib\nVersion: 1\n\nPackage: pulseaudio\r\nVersion: 17.0-5\r\n\nPackage: mesa\nVersion: 26.3.1-1\n";
        assertEquals("17.0-5", InstalledPackageVersion.dpkg(status, "pulseaudio"));
        assertEquals("26.3.1-1", InstalledPackageVersion.dpkg(status, "mesa"));
        assertNull(InstalledPackageVersion.dpkg(status, "pulse"));
        assertNull(InstalledPackageVersion.dpkg(null, "mesa"));
    }

    @Test public void pacmanMatchesTheWholeName() {
        assertEquals("17.0-5", InstalledPackageVersion.pacman("%NAME%\npulseaudio\n\n%VERSION%\n17.0-5\n", "pulseaudio"));
        assertNull(InstalledPackageVersion.pacman("%NAME%\npulseaudio-glib\n\n%VERSION%\n17.0-5\n", "pulseaudio"));
    }

    @Test public void upstreamDropsEpochAndRevision() {
        assertEquals("17.0", InstalledPackageVersion.upstream("17.0-5"));
        assertEquals("26.3.1", InstalledPackageVersion.upstream("1:26.3.1-2"));
        assertEquals("17.0", InstalledPackageVersion.upstream("17.0"));
    }
}
