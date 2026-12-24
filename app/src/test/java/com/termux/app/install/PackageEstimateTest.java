package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** What apt's own words mean for the size line. */
public class PackageEstimateTest {

    private static PackageEstimate parse(String... lines) {
        return PackageEstimate.parse(String.join("\n", lines) + "\n");
    }

    /** An estimate that installed on a tick would be the worst this page could do. */
    @Test public void aptIsOnlyEverAskedToPrintAndKeepsItsOwnState() throws Exception {
        File root = Files.createTempDirectory("estimate").toFile();
        File bin = new File(root, "bin");
        File etc = new File(root, "etc/apt");
        File dir = new File(root, "it's here");
        assertTrue(bin.mkdirs() && etc.mkdirs() && dir.mkdirs());
        Files.write(new File(etc, "sources.list").toPath(), "deb main".getBytes(StandardCharsets.UTF_8));
        File apt = new File(bin, "apt-get");
        Files.write(apt.toPath(), ("#!/bin/sh\nfor a; do printf '%s ' \"$a\"; done >> '" + root + "/calls'\n"
            + "echo >> '" + root + "/calls'\n").getBytes(StandardCharsets.UTF_8));
        assertTrue(apt.setExecutable(true));
        ProcessBuilder shell = new ProcessBuilder("bash", "-c",
            PackageEstimate.script(dir.getPath(), Arrays.asList("pcmanfm", "xpdf")));
        shell.environment().put("PREFIX", root.getPath());
        shell.environment().put("PATH", bin + ":" + System.getenv("PATH"));
        assertEquals(0, shell.start().waitFor());
        java.util.List<String> calls = Files.readAllLines(new File(root, "calls").toPath());
        assertEquals(2, calls.size());
        assertTrue(calls.get(0), calls.get(0).endsWith("update "));
        assertTrue(calls.get(1), calls.get(1).endsWith("--print-uris install pcmanfm xpdf "));
        for (String call : calls) {
            assertTrue(call, call.contains("Dir::State::extended_states=" + dir + "/extended_states"));
            assertTrue(call, call.contains("Dir::State::Lists=" + dir + "/lists"));
            assertFalse(call, call.contains("--assume"));
        }
    }

    @Test public void aFirstInstallSaysWhatIsLeftToDownloadAndWhatItAdds() {
        PackageEstimate e = parse("0 upgraded, 210 newly installed, 0 to remove and 3 not upgraded.",
            "Need to get 277 MB/333 MB of archives.",
            "After this operation, 1753 MB of additional disk space will be used.", "Abort.");
        assertEquals(PackageEstimate.State.SIZED, e.state);
        assertEquals(277_000_000L, e.downloadBytes);
        assertEquals(1_753_000_000L, e.diskBytes);
    }

    @Test public void smallAndGroupedFiguresAreRead() {
        PackageEstimate e = parse("Need to get 1,234 kB of archives.",
            "After this operation, 9.5 MB of additional disk space will be used.");
        assertEquals(1_234_000L, e.downloadBytes);
        assertEquals(9_500_000L, e.diskBytes);
    }

    @Test public void downloadedAlreadyOrFreeingSpaceAddsNothing() {
        PackageEstimate e = parse("1 upgraded, 0 newly installed, 0 to remove and 0 not upgraded.",
            "After this operation, 512 B disk space will be freed.");
        assertEquals(PackageEstimate.State.SIZED, e.state);
        assertEquals(0L, e.downloadBytes);
        assertEquals(0L, e.diskBytes);
    }

    @Test public void installedOfflineAndUnknownAreToldApart() {
        assertEquals(PackageEstimate.State.INSTALLED,
            parse("0 upgraded, 0 newly installed, 0 to remove and 3 not upgraded.").state);
        assertEquals(PackageEstimate.State.OFFLINE, parse("estimate-offline").state);
        assertEquals(PackageEstimate.State.UNKNOWN, parse("E: Unable to locate package nopkg").state);
        assertEquals(PackageEstimate.State.UNKNOWN, parse("").state);
    }
}
