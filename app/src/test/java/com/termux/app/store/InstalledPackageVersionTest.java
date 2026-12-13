package com.termux.app.store;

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

    @Test public void firstLineReadsTheVersionFileAndToleratesAMissingOne() throws java.io.IOException {
        java.io.File file = java.io.File.createTempFile("version", ".txt");
        try {
            java.nio.file.Files.write(file.toPath(), "17.0-5 \nbuilt by tlstore\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            org.junit.Assert.assertEquals("17.0-5", InstalledPackageVersion.firstLine(file));
            java.nio.file.Files.write(file.toPath(), "17.0-5".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            org.junit.Assert.assertEquals("a file without a newline", "17.0-5", InstalledPackageVersion.firstLine(file));
        } finally {
            file.delete();
        }
        org.junit.Assert.assertNull(InstalledPackageVersion.firstLine(file));
    }

    @Test public void installedNamesCountsOnlyWhatIsReallyInstalled() {
        String status = "Package: mesa\nStatus: install ok installed\nVersion: 26.3.1\n\n"
            + "Package: xterm\nStatus: deinstall ok config-files\nVersion: 1\n\n"
            + "Package: dbus\r\nStatus: install ok installed\r\n";
        java.util.Set<String> names = InstalledPackageVersion.installedNames(status,
            new String[] {"mesa-vulkan-icd-freedreno-26.3.1-0", "ALPM_DB_VERSION", "xkeyboard-config-2.44-1"});
        org.junit.Assert.assertEquals(new java.util.HashSet<>(java.util.Arrays.asList(
            "mesa", "dbus", "mesa-vulkan-icd-freedreno", "xkeyboard-config")), names);
        org.junit.Assert.assertTrue(InstalledPackageVersion.installedNames(null, null).isEmpty());
    }
}
