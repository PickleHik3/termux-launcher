package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class InstallLogTest {

    private static final String APT_RUN = String.join("\n",
        "Reading package lists...",
        "Building dependency tree...",
        "The following NEW packages will be installed:",
        "  mesa mesa-vulkan-icd-freedreno",
        "0 upgraded, 2 newly installed, 0 to remove and 3 not upgraded.",
        "Need to get 31.4 MB of archives.",
        "Get:1 https://packages-cf.termux.dev/apt/termux-main stable/main aarch64 mesa aarch64 26.3.1 [20.1 MB]",
        "Get:2 https://packages-cf.termux.dev/apt/termux-main stable/main aarch64 mesa-vulkan-icd-freedreno aarch64 26.3.1 [11.3 MB]",
        "Fetched 31.4 MB in 9s (3480 kB/s)",
        "Selecting previously unselected package mesa.",
        "Preparing to unpack .../mesa_26.3.1_aarch64.deb ...",
        "Unpacking mesa (26.3.1) ...",
        "Unpacking mesa-vulkan-icd-freedreno (26.3.1) ...",
        "Setting up mesa (26.3.1) ...",
        "Setting up mesa-vulkan-icd-freedreno (26.3.1) ...",
        "");

    private static InstallLog.Reader read(String text) {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        reader.feed(text);
        reader.finish();
        return reader;
    }

    @Test public void anAptRunIsCountedThroughItsThreePhases() {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        String[] lines = APT_RUN.split("\n");
        int[] percents = new int[lines.length];
        for (int i = 0; i < lines.length; i++) {
            reader.feed(lines[i] + "\n");
            percents[i] = reader.percent();
        }
        assertEquals("no count before the summary", -1, percents[0]);
        assertEquals(0, percents[4]);
        assertEquals("both downloaded: the first 40", 40, percents[7]);
        assertEquals("both unpacked: 70", 70, percents[12]);
        assertEquals(100, percents[14]);
        assertEquals(2, reader.total());
        assertEquals(2, reader.done());
        assertEquals(2, reader.doneAll());
        assertEquals(InstallLog.Step.SETTING_UP, reader.step());
        assertEquals("mesa-vulkan-icd-freedreno", reader.subject());
    }

    @Test public void eachAptLineGetsItsSign() {
        List<InstallLog.Line> lines = read(APT_RUN).lines();
        assertEquals(InstallLog.Sign.DOWNLOAD, lines.get(6).sign);
        assertEquals(InstallLog.Sign.OTHER, lines.get(8).sign);
        assertEquals(InstallLog.Sign.UNPACK, lines.get(11).sign);
        assertEquals(InstallLog.Sign.SETUP, lines.get(13).sign);
    }

    @Test public void thePackageListsAreNotDownloadsOfAPackage() {
        InstallLog.Reader reader = read(
            "Get:1 https://packages-cf.termux.dev/apt/termux-main stable InRelease [14.0 kB]\n"
                + "Get:2 https://packages-cf.termux.dev/apt/termux-main stable/main aarch64 Packages [480 kB]\n");
        assertEquals(InstallLog.Sign.OTHER, reader.lines().get(0).sign);
        assertEquals(InstallLog.Sign.OTHER, reader.lines().get(1).sign);
        assertEquals(InstallLog.Step.PREPARING, reader.step());
    }

    @Test public void aPacmanRunCountsItsOwnSteps() {
        InstallLog.Reader reader = read(String.join("\n",
            ":: Retrieving packages...",
            " mesa-26.3.1-0-aarch64 downloading...",
            " mesa-vulkan-icd-freedreno-26.3.1-0-aarch64 downloading...",
            "(1/2) checking keys in keyring",
            "(1/2) installing mesa",
            ""));
        assertEquals(InstallLog.Sign.DOWNLOAD, reader.lines().get(1).sign);
        assertEquals(2, reader.total());
        assertEquals(1, reader.done());
        assertEquals(50, reader.percent());
        assertEquals(InstallLog.Step.INSTALLING, reader.step());
        assertEquals("mesa", reader.subject());
        reader.feed("(2/2) installing mesa-vulkan-icd-freedreno\n");
        assertEquals(100, reader.percent());
        assertEquals(2, reader.doneAll());
    }

    @Test public void aSecondBatchStartsItsCountAgainButTheRunKeepsItsTotal() {
        InstallLog.Reader reader = read(APT_RUN + "0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n");
        assertEquals(3, reader.total());
        assertEquals(0, reader.done());
        assertEquals(0, reader.percent());
        assertEquals(2, reader.doneAll());
    }

    @Test public void aOnePackageBatchShowsNoCountBeforeTheRealOne() {
        InstallLog.Reader reader = read("1 upgraded, 0 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking xfce4-panel (4.20.4) over (4.20.4) ...\n"
            + "Setting up xfce4-panel (4.20.4) ...\n");
        assertEquals(0, reader.shownTotal());
        assertEquals(1, reader.total());
        assertEquals(1, reader.doneAll());
        reader.feed("0 upgraded, 18 newly installed, 0 to remove and 0 not upgraded.\n");
        assertEquals(18, reader.shownTotal());
        assertEquals(0, reader.percent());
    }

    @Test public void aRunCutOffOnItsLastPackageHasNotFinishedIt() {
        InstallLog.Reader reader = read("0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1) ...\nUnpacking b (1) ...\nUnpacking c (1) ...\n"
            + "Setting up a (1) ...\nSetting up b (1) ...\nSetting up c (1) ...\n");
        assertEquals(3, reader.done());
        assertEquals(2, reader.finished());
    }

    @Test public void aRunStoppedDuringTheTriggersFinishedEveryPackage() {
        // Seen on the emulator: a Stop during the triggers after the last set-up; a retry then
        // found nothing to install.
        InstallLog.Reader reader = read("0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1) ...\nUnpacking b (1) ...\nSetting up a (1) ...\nSetting up b (1) ...\n"
            + "Processing triggers for gtk-update-icon-cache (3.24.52) ...\n");
        assertEquals(2, reader.finished());
        reader.feed("0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n");
        assertEquals(reader.done(), reader.finished());
        reader.feed("Unpacking c (1) ...\n");
        assertEquals(0, reader.finished());
    }

    @Test public void anUnpackIsThroughOnceDpkgPreparesTheNext() {
        // dpkg prints "Preparing to unpack" for a package only after the one before it is in.
        String unpacks = "";
        for (String name : new String[] {"a", "b"}) {
            unpacks += "Selecting previously unselected package " + name + ".\n"
                + "Preparing to unpack .../" + name + "_1_aarch64.deb ...\n"
                + "Unpacking " + name + " (1) ...\n";
        }
        InstallLog.Reader reader = read("0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n"
            + unpacks);
        assertEquals(1, reader.finished());
        reader.feed("Selecting previously unselected package c.\nPreparing to unpack .../c_1_aarch64.deb ...\n");
        assertEquals(2, reader.finished());
        reader.feed("Unpacking c (1) ...\n");
        assertEquals(2, reader.finished());
    }

    @Test public void aTriggerBetweenSetUpsLeavesTheNextPackageGoing() {
        InstallLog.Reader reader = read("0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1) ...\nUnpacking b (1) ...\nSetting up a (1) ...\n"
            + "Processing triggers for man-db (2.13) ...\nSetting up b (1) ...\n");
        assertEquals(1, reader.finished());
    }

    @Test public void downloadsAreThroughOnceAptSaysFetched() {
        InstallLog.Reader reader = read("0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Get:1 https://packages.termux.dev/apt/termux-main stable/main aarch64 a aarch64 1 [10 kB]\n"
            + "Get:2 https://packages.termux.dev/apt/termux-main stable/main aarch64 b aarch64 1 [10 kB]\n");
        assertEquals(1, reader.finished());
        reader.feed("Fetched 20 kB in 1s (20 kB/s)\n");
        assertEquals(2, reader.finished());
    }

    @Test public void aRunCutOffMidUnpackCountsTheUnpacksThrough() {
        InstallLog.Reader reader = read("0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1) ...\nUnpacking b (1) ...\n");
        assertEquals(2, reader.done());
        assertEquals(1, reader.finished());
    }

    @Test public void aScriptStepAndANamelessDownloadKeepTheirCount() {
        InstallLog.Reader script = read("== Step 3 of 4: Graphics ==\n");
        assertEquals(2, script.finished());
        InstallLog.Reader store = read("0 upgraded, 2 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Get:1 https://packages.termux.dev/apt/termux-main stable/main aarch64 a aarch64 1 [10 kB]\n"
            + "tlstore: downloading mesa-wayland-egl\n");
        assertEquals(1, store.done());
        assertEquals(1, store.finished());
    }

    @Test public void setUpsBetweenUnpacksTakeNothingOffTheUnpacks() {
        InstallLog.Reader reader = read("0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1) ...\nUnpacking b (1) ...\nSetting up a (1) ...\n");
        assertEquals(2, reader.done());
        assertEquals(2, reader.finished());
    }

    @Test public void aPacmanRunCutOffOnItsLastPackageHasNotFinishedIt() {
        InstallLog.Reader reader = read("(1/2) installing mesa\n(2/2) installing mesa-vulkan-icd-freedreno\n");
        assertEquals(2, reader.done());
        assertEquals(1, reader.finished());
    }

    @Test public void aLoneRealInstallStillReportsItsPercent() {
        InstallLog.Reader reader = read("0 upgraded, 1 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Get:1 https://packages.termux.dev/apt/termux-x11 x11/main aarch64 xwayland aarch64 24.1.8 [1043 kB]\n");
        assertEquals(0, reader.shownTotal());
        assertEquals(40, reader.percent());
        reader.feed("Unpacking xwayland (24.1.8) ...\nSetting up xwayland (24.1.8) ...\n");
        assertEquals(100, reader.percent());
    }

    @Test public void aLineRedrawnInPlaceShowsWhatWasWrittenLast() {
        InstallLog.Reader reader = read("Downloading 10%\rDownloading 55%\rDownloading 100%\n");
        assertEquals("Downloading 100%", reader.lines().get(0).text);
    }

    @Test public void colourCodesGoAndTheLastLineWithoutANewlineCounts() {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        reader.feed("\u001b[1;32mtlstore:\u001b[0m mesa-wayland-egl rea");
        assertEquals("a line still being written waits", 0, reader.lineCount());
        reader.feed("dy");
        reader.finish();
        assertEquals("tlstore: mesa-wayland-egl ready", reader.lines().get(0).text);
    }

    @Test public void thePasswordNeverShows() {
        InstallLog.Reader reader = new InstallLog.Reader("hunter22");
        reader.feed("echo user:hunter22 | chpasswd\n");
        assertEquals("echo user:" + InstallLog.REDACTED + " | chpasswd", reader.lines().get(0).text);
    }

    @Test public void warningsAndErrorsAreToldApart() {
        assertEquals(InstallLog.Sign.WARNING, InstallLog.signOf("W: Some index files failed to download."));
        assertEquals(InstallLog.Sign.WARNING, InstallLog.signOf("warning: mesa-26.3.1 is up to date -- skipping"));
        assertEquals(InstallLog.Sign.ERROR, InstallLog.signOf("E: Unable to locate package nonsense"));
        assertEquals(InstallLog.Sign.ERROR, InstallLog.signOf("error: target not found: nonsense"));
        assertEquals(InstallLog.Sign.ERROR, InstallLog.signOf("curl: (6) Could not resolve host: github.com"));
        assertEquals(InstallLog.Sign.ERROR,
            InstallLog.signOf("E: Sub-process /usr/bin/dpkg returned an error code (1)"));
    }

    @Test public void aFailureComesDownToItsLatestKnownReason() {
        assertEquals(InstallLog.Failure.NO_NETWORK,
            read("Get:1 x\nErr:1 https://packages-cf.termux.dev stable InRelease\n"
                + "  Temporary failure resolving 'packages-cf.termux.dev'\n").failure());
        assertEquals(InstallLog.Failure.NO_SPACE,
            read("dpkg: error processing archive x (--unpack):\n cannot copy: No space left on device\n").failure());
        assertEquals(InstallLog.Failure.LOCKED,
            read("E: Could not get lock /data/data/com.termux/files/usr/var/lib/dpkg/lock-frontend\n").failure());
        assertEquals(InstallLog.Failure.LOCKED,
            read("error: failed to init transaction (unable to lock database)\n").failure());
        assertEquals(InstallLog.Failure.NOT_FOUND, read("error: target not found: nonsense\n").failure());
        assertEquals(InstallLog.Failure.UNKNOWN, read("Segmentation fault\n").failure());
    }

    /** The phone is online, so sending the user to their connection would not help. */
    @Test public void aServerThatRefusesIsNotTheConnection() {
        assertEquals(InstallLog.Failure.SERVER,
            read("Err:5 https://mirror.example/apt/termux-main stable/main aarch64 fish aarch64 4.0\n"
                + "  429  Too Many Requests [IP: 10.0.0.1 443]\n"
                + "E: Failed to fetch https://mirror.example/pool/fish_4.0.deb  429  Too Many Requests [IP: 10.0.0.1 443]\n"
                + "E: Unable to fetch some archives, maybe run apt-get update or try with --fix-missing?\n").failure());
        assertEquals(InstallLog.Failure.SERVER,
            read("error: failed retrieving file 'fish-4.0.pkg.tar.xz' from mirror.example : "
                + "The requested URL returned error: 404\n"
                + "warning: failed to retrieve some files\n"
                + "error: failed to commit transaction (failed to retrieve some files)\n").failure());
        assertEquals(InstallLog.Failure.NO_NETWORK,
            read("error: failed retrieving file 'fish-4.0.pkg.tar.xz' from mirror.example : "
                + "Could not resolve host: mirror.example\n"
                + "error: failed to commit transaction (failed to retrieve some files)\n").failure());
    }

    @Test public void theMirrorTestAndAptsNoteToScriptsStayOutOfTheList() {
        List<InstallLog.Line> lines = read("Testing the available mirrors:\n"
            + "[*] (10) https://packages-cf.termux.dev/apt/termux-main: ok\n"
            + "[*] (1) https://mirror.example/termux/termux-main: bad\n"
            + "WARNING: apt does not have a stable CLI interface. Use with caution in scripts.\n"
            + "Setting up fish (4.0) ...\n").lines();
        assertEquals(2, lines.size());
        assertEquals("Setting up fish (4.0)", lines.get(1).text);
    }

    @Test public void theScreenKeepsABoundedTail() {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < InstallLog.Reader.KEEP_LINES + 10; i++) text.append("line ").append(i).append('\n');
        reader.feed(text.toString());
        assertEquals(InstallLog.Reader.KEEP_LINES, reader.lineCount());
        assertEquals("line 10", reader.lines().get(0).text);
        assertTrue(reader.lines().get(reader.lineCount() - 1).text.endsWith(
            String.valueOf(InstallLog.Reader.KEEP_LINES + 9)));
    }

    @Test public void theScreenShowsADownloadAsItsPackageAndAStepWithoutItsDots() {
        List<InstallLog.Line> lines = read(APT_RUN).lines();
        assertEquals("mesa 26.3.1 · 20.1 MB", lines.get(6).text);
        assertEquals("Unpacking mesa (26.3.1)", lines.get(11).text);
        assertEquals("Setting up mesa-vulkan-icd-freedreno (26.3.1)", lines.get(14).text);
        assertEquals("Fetched 31.4 MB in 9s (3480 kB/s)", lines.get(8).text);
    }

    @Test public void dpkgsRunOnDatabaseLineReadsAsItsLastCount() {
        assertEquals("(Reading database ... 11873 files and directories currently installed.)",
            InstallLog.Reader.readable("(Reading database ... (Reading database ... 5%(Reading database ... 100%"
                + "(Reading database ... 11873 files and directories currently installed.)"));
    }

    @Test public void aptsCountFollowsTheStepItIsOn() {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        reader.feed("2 upgraded, 1 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Get:1 https://example/apt stable/main aarch64 a aarch64 1.0 [10 kB]\n"
            + "Get:2 https://example/apt stable/main aarch64 b aarch64 1.0 [10 kB]\n");
        assertEquals(InstallLog.Step.DOWNLOADING, reader.step());
        assertEquals(2, reader.done());
        reader.feed("Unpacking a (1.0) ...\n");
        assertEquals(InstallLog.Step.UNPACKING, reader.step());
        assertEquals(1, reader.done());
        reader.feed("Setting up a (1.0) ...\n");
        assertEquals(1, reader.done());
        assertEquals(3, reader.total());
    }

    @Test public void setUpsBetweenUnpacksNeverPullTheCountBack() {
        InstallLog.Reader reader = new InstallLog.Reader(null);
        reader.feed("0 upgraded, 3 newly installed, 0 to remove and 0 not upgraded.\n"
            + "Unpacking a (1.0) ...\nUnpacking b (1.0) ...\n");
        assertEquals(2, reader.done());
        reader.feed("Setting up a (1.0) ...\n");
        assertEquals(2, reader.done());
        reader.feed("Unpacking c (1.0) ...\n");
        assertEquals(3, reader.done());
        reader.feed("Setting up b (1.0) ...\n");
        assertEquals("all unpacked: the set-ups count from here", 2, reader.done());
    }
}
