package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The graphics setup script's promises that a device check would otherwise be the only proof of. */
public class X11GpuSetupScriptTest {

    private static String script() throws Exception {
        File f = new File("src/main/assets/x11/x11-gpu-setup.sh");
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    @Test public void testDisplayIsHeadlessSoTheLauncherNeverAdoptsIt() throws Exception {
        String s = script();
        assertTrue(s.contains("TERMUX_X11_HEADLESS=1 TERMUX_X11_IM=0 termux-x11 \"$TEST_DISPLAY\""));
        assertFalse(s.contains("is already running; using it"));
    }

    /** Runs the script's detect_pm with the given environment and returns what it prints. */
    private static String detectPm(String env) throws Exception {
        String s = script();
        int start = s.indexOf("detect_pm() {");
        int end = s.indexOf("\n}\n", start) + 3;
        File prefix = Files.createTempDirectory("pm").toFile();
        File sh = File.createTempFile("detect", ".sh");
        sh.deleteOnExit();
        String body = "PREFIX=" + prefix.getAbsolutePath() + "\n" + s.substring(start, end) + "\ndetect_pm\n";
        Files.write(sh.toPath(), body.getBytes(StandardCharsets.UTF_8));
        ProcessBuilder pb = new ProcessBuilder("bash", "-c", env + " bash " + sh.getAbsolutePath());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        return out;
    }

    /** A pacman Termux also has dpkg installed; Termux's own variables, not the tools, decide. */
    @Test public void packageManagerFollowsTermuxNotWhichToolsExist() throws Exception {
        assertEquals("pacman", detectPm("export TERMUX_APP_PACKAGE_MANAGER=pacman;"));
        assertEquals("apt", detectPm("export TERMUX_APP_PACKAGE_MANAGER=apt;"));
        assertEquals("pacman", detectPm("unset TERMUX_APP_PACKAGE_MANAGER; export TERMUX_MAIN_PACKAGE_FORMAT=pacman;"));
        assertEquals("apt", detectPm("unset TERMUX_APP_PACKAGE_MANAGER; export TERMUX_MAIN_PACKAGE_FORMAT=debian;"));
    }

    /** The script decides with the launcher's own test, kept in step by hand: it must be the same text. */
    @Test public void packageManagerIsDecidedByTheLaunchersOneRule() throws Exception {
        assertTrue(script().contains("  if " + com.termux.app.install.PrefixPackageManager.SHELL_PACMAN_TEST
            + "; then echo pacman; else echo apt; fi\n"));
    }

    private static String function(String name) throws Exception {
        String s = script();
        int start = s.indexOf(name + "() {");
        return s.substring(start, s.indexOf("\n}\n", start) + 3);
    }

    private static String bash(String body) throws Exception {
        File dir = Files.createTempDirectory("gpu").toFile();
        Process p = new ProcessBuilder("bash", "-c", "set -uo pipefail\nexport TMPDIR=" + dir.getAbsolutePath() + "\n" + body)
            .redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        return out;
    }

    /**
     * "tlstore display" typed while the launcher installs Mesa: it waits its turn, says so once, and
     * counts only what its own install added, so its clean-up never takes the launcher's Mesa out.
     */
    @Test public void aBusyPackageManagerIsWaitedForAndItsPackagesAreNotCountedAsOurs() throws Exception {
        String waits = "LOCK_WAIT=5; LOCK_POLL=1; MINE=; INSTALLING=0; BEFORE=\nsleep() { :; }\ndetail() { echo \"$*\"; }\nnote_added() { :; }\n"
            + "echo bash > $TMPDIR/db; installed_now() { tr '\\n' ' ' < $TMPDIR/db; }\n"
            + function("set_minus") + function("pacman_runs") + function("pm_waits")
            + "tries() { echo x >> $TMPDIR/n; wc -l < $TMPDIR/n; }\n";
        assertEquals("Another install is running. Waiting for it to finish.\nrc 0 mine glmark2",
            bash(waits + "get() { [ $(tries) = 3 ] && { echo glmark2 >> $TMPDIR/db; return 0; }\n"
                // The other install goes on, both during a refused try and between two.
                + "  echo mesa$(wc -l < $TMPDIR/n) >> $TMPDIR/db; echo 'E: Could not get lock /x' >&2; return 100; }\n"
                + "sleep() { echo turnip$(wc -l < $TMPDIR/n) >> $TMPDIR/db; }\n"
                + "pm_waits --own get; echo \"rc $? mine $MINE\""));
        assertEquals("E: no network\nrc 100 tries 1",
            bash(waits + "get() { tries > /dev/null; echo 'E: no network' >&2; return 100; }\n"
                + "pm_waits get; echo \"rc $? tries $(wc -l < $TMPDIR/n)\""));
        assertTrue(bash(waits + "get() { tries > /dev/null; echo 'E: Could not get lock /x' >&2; return 100; }\n"
            + "pm_waits get; echo \"rc $? tries $(wc -l < $TMPDIR/n)\"").endsWith("rc 100 tries 6"));
    }

    /** A second run at once is refused; a pid left by a run long gone, or now another program's, is not, and says nothing. */
    @Test public void onlyALiveRunOfTheScriptRefusesAnother() throws Exception {
        // Until it has its own name, a program started here still wears this bash's command line, which names the script.
        String asks = function("already_running") + "asks() { echo $1 > $TMPDIR/pid; already_running $TMPDIR/pid && echo running || echo free; }\n"
            + "named() { for i in {1..200}; do grep -q \"^$2\" /proc/$1/cmdline && return; sleep 0.05; done; echo \"never named $2\"; }\n";
        assertEquals("free\nfree\nfree\nrunning", bash(asks + "already_running $TMPDIR/none && echo running || echo free\n"
            + "asks 99999999\n(exec -a other sleep 20) & named $! other; asks $!; kill $!\n"
            + "(exec -a termux-x11-gpu-setup sleep 20) & named $! termux-x11-gpu-setup; asks $!; kill $!"));
    }

    /**
     * The published pacman file lists "./.PKGINFO" and a version with no release, which pacman
     * refuses as "missing package metadata": repacked, the metadata comes first under its own
     * name and the version carries the release.
     */
    @Test public void thePacmanFileIsRepackedSoPacmanCanRead() throws Exception {
        String s = script();
        int start = s.indexOf("repack_wrapper() {");
        int end = s.indexOf("\n}\n", start) + 3;
        File dir = Files.createTempDirectory("repack").toFile();
        // The script's repack reads its paths and names from these globals.
        String body = "set -e\nd=" + dir.getAbsolutePath() + "\n"
            + "WRAPPER_DIR=$d; WRAPPER_PKG=vulkan-wrapper-android; WRAPPER_VERSION=25.0.0-3\n"
            + "src=$d/src; mkdir -p \"$src/data/usr/lib\"; echo so > \"$src/data/usr/lib/libvulkan_wrapper.so\"\n"
            + "printf 'pkgname = vulkan-wrapper-android\\npkgver = 25.0.0\\narch = aarch64\\n' > \"$src/.PKGINFO\"\n"
            + "echo b > \"$src/.BUILDINFO\"; echo m > \"$src/.MTREE\"\n"
            + "(cd \"$src\" && tar -cJf \"$d/published.pkg.tar.xz\" .)\n"
            + s.substring(start, end)
            + "out=$(repack_wrapper \"$d/published.pkg.tar.xz\")\n"
            + "echo \"${out##*/}\"\n"
            + "tar -tf \"$out\" | head -4\n"
            + "tar -xOf \"$out\" .PKGINFO | grep pkgver\n";
        File sh = new File(dir, "t.sh");
        Files.write(sh.toPath(), body.getBytes(StandardCharsets.UTF_8));
        Process p = new ProcessBuilder("bash", sh.getAbsolutePath()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        assertEquals("vulkan-wrapper-android-25.0.0-3.pkg.tar\n"
            + ".PKGINFO\n.BUILDINFO\n.MTREE\ndata/\n"
            + "pkgver = 25.0.0-3\n", out);
    }

    @Test public void vulkanWrapperIsDownloadedAndPinned() throws Exception {
        String s = script();
        for (String sum : new String[] {
            "407a024fe25c37e34e83d32a199eb82e204aa1c80f391c5eecc88d5d4ca98f96",
            "dec9d90eed2cb4d5e21acd665661e3f20476d13711b9c27eb38d9c276a3d4890",
            "fc11784fee6a553eae78b30a4bff267981b735be7b1d4fac4e894e09be8058ca",
            "2fbbf12d692534e640d270faa8f840c08ef0d38a65cbb191dd1bf896a32b923f"}) {
            assertTrue(sum, s.contains(sum));
        }
        assertTrue(s.contains("sha256sum"));
    }

    /** Runs the script's write_results over {@code earlier} (an earlier results file) with CARRY as given. */
    private static String writeResults(String earlier, int carry) throws Exception {
        return writeResults(earlier + "phone\tacme/one/one:13/AB\t120\t1\n", carry, "WINDOWED=no");
    }

    private static String writeResults(String earlier, int carry, String windows) throws Exception {
        String s = script();
        int start = s.indexOf("write_results() {");
        int end = s.indexOf("\n}\n", start) + 3;
        File dir = Files.createTempDirectory("wr").toFile();
        File results = new File(dir, "results.tsv");
        Files.write(results.toPath(), earlier.getBytes(StandardCharsets.UTF_8));
        File sh = new File(dir, "run.sh");
        String body = "set -uo pipefail\n"
            + "declare -A STATUSES=([software]=ok [turnip-zink]=ok [virgl]=ok) SCORES=([software]=15 [turnip-zink]=192 [virgl]=180)"
            + " RENDERERS=([software]=llvmpipe [turnip-zink]=zink [virgl]=virgl)\n"
            + "CANDIDATES=(turnip-zink virgl); LENT_PROVEN=; CARRY=" + carry + "; BUILD=acme/one/one:14/CD; declare -A W_STATUS=() W_SCORE=() W_RENDERER=() X_STATUS=() X_SCORE=() X_RENDERER=(); " + windows + "; GPU_NAME=test; ROUTE=windows\n"
            + "OUT_DIR=" + dir.getAbsolutePath() + "; RESULTS_FILE=" + results.getAbsolutePath() + "\n"
            + "way_versions() { :; }\n" + function("own_results") + "\n" + s.substring(start, end) + "\nwrite_results\n";
        Files.write(sh.toPath(), body.getBytes(StandardCharsets.UTF_8));
        Process p = new ProcessBuilder("bash", sh.getAbsolutePath()).redirectErrorStream(true).start();
        String said = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals("write_results ends cleanly: " + said, 0, p.waitFor());
        return new String(Files.readAllBytes(results.toPath()), StandardCharsets.UTF_8);
    }

    private static String earlierRun(String virglWindow) {
        return "software\tok\t15\tllvmpipe\tok\t20\tllvmpipe\tok\t25\tllvmpipe\n"
            + "turnip-zink\tok\t192\tzink\tok\t100\tzink\tok\t90\tzink\n"
            + "virgl\tok\t180\tvirgl\t" + virglWindow + "\t100\tvirgl\tok\t90\tvirgl\n"
            + "battery\tturnip-zink\tproven\nbattery\tvirgl\tproven\n";
    }

    @Test public void anInterruptedRunKeepsEarlierWindowResultsAndProofsOfWaysThatWorkedThere() throws Exception {
        String kept = writeResults(earlierRun("ok"), 1);
        assertTrue(kept, kept.contains("turnip-zink\tok\t192\tzink\tok\t100\tzink\tok\t90\tzink"));
        assertTrue(kept, kept.contains("battery\tturnip-zink\tproven") && kept.contains("battery\tvirgl\tproven"));
        String failed = writeResults(earlierRun("crashed"), 1);
        assertTrue(failed.contains("battery\tturnip-zink\tproven"));
        assertFalse("a way that failed in a window keeps no proof", failed.contains("battery\tvirgl"));
    }

    /** A new phone with the home folder of an old one: its first test must not pass on the old one's windows. */
    @Test public void anInterruptedRunTakesNothingFromAnotherPhonesFile() throws Exception {
        for (String phone : new String[]{"", "phone\tacme/two/two:14/CD\t120\t1\n"}) {
            String kept = writeResults(earlierRun("ok") + phone, 1, "WINDOWED=no");
            assertFalse(kept, kept.contains("\tok\t100\t") || kept.contains("battery\t"));
            assertEquals("software", winner(kept));
        }
    }

    @Test public void softwareFailingInItsWindowLeavesWhatWasComparedThereBefore() throws Exception {
        String failed = "WINDOWED=void; W_STATUS[software]=timed-out; W_SCORE[software]=0";
        String earlier = earlierRun("ok") + "phone\tacme/one/one:14/CD\t120\t1\n";
        assertEquals("turnip-zink", winner(writeResults(earlier, 1, failed)));
        String first = writeResults("", 1, failed);
        assertTrue("with nothing before, it is what the run found: " + first, first.contains("software\tok\t15\tllvmpipe\ttimed-out\t0"));
        assertEquals("software", winner(first));
    }

    /** Not even software drew off-screen: an earlier pass stays, and a first run says so, which ends the offer. */
    @Test public void aRunThatCouldNotStartKeepsWhatThisPhoneFoundBefore() throws Exception {
        String s = script();
        int start = s.indexOf("run_test software \"");
        String step = s.substring(start, s.indexOf("\nfi\n", start) + 4);
        String earlier = earlierRun("ok") + "phone\tacme/one/one:13/AB\t120\t1\n";
        for (String before : new String[]{earlier, "battery\tvirgl\tproven\n"}) {
            File file = File.createTempFile("results", ".tsv");
            file.deleteOnExit();
            Files.write(file.toPath(), before.getBytes(StandardCharsets.UTF_8));
            String after = bash("declare -A ENV=([software]=x) SCORES=() STATUSES=() RENDERERS=(); CANDIDATES=(); GPU_NAME=test; LOG=log\n"
                + "ROUTE=windows; BUILD=acme/one/one:14/CD; OUT_DIR=" + file.getParent() + "; RESULTS_FILE=" + file.getAbsolutePath() + "\n"
                + "say() { :; }; way_versions() { :; }; run_test() { STATUS=timed-out; SCORE=0; RENDERER=; }\n"
                + "trap 'cat \"$RESULTS_FILE\"' EXIT\n" + function("own_results") + function("write_results") + step);
            if (before.equals(earlier)) assertEquals(earlier.trim(), after.trim());
            else assertTrue(after, after.contains("software\ttimed-out\t0"));
        }
    }

    @Test public void aRunWithNoWindowRowsKeepsTheProofsTheSetupsCheckWrote() throws Exception {
        String kept = writeResults("battery\tturnip-zink\tproven\n", 1);
        assertTrue(kept, kept.contains("battery\tturnip-zink\tproven"));
    }

    @Test public void aRunThatDidCheckReplacesTheProofs() throws Exception {
        assertFalse(writeResults(earlierRun("ok"), 0).contains("battery\t"));
    }

    /** The way chosen from the file {@code results}, as a run ends. */
    private static String winner(String results) throws Exception {
        File file = File.createTempFile("results", ".tsv");
        file.deleteOnExit();
        Files.write(file.toPath(), results.getBytes(StandardCharsets.UTF_8));
        return bash("declare -A SCORES=(); ROUTE=windows; RESULTS_FILE=" + file.getAbsolutePath() + "\n"
            + function("pick_winner") + "pick_winner; echo $WINNER");
    }

    @Test public void aWayThatFailedInAWindowBeforeIsNotChosenByAnInterruptedRun() throws Exception {
        String crashed = "software\tok\t15\tx\tok\t20\tx\tok\t25\tx\n"
            + "turnip-zink\tok\t192\tz\ttimed-out\t3\tz\tok\t90\tz\nvirgl\tok\t180\tv\tok\t100\tv\tok\t90\tv\n";
        assertEquals("virgl", winner(writeResults(crashed, 1)));
        assertEquals("with nothing in a window at all, none has passed", "software", winner(writeResults(crashed, 0)));
        // Its X11 window score is under twice software's: too slow there.
        String slow = "software\tok\t15\tx\tok\t18\tx\tok\t45\tx\n"
            + "turnip-zink\tok\t188\tz\tok\t131\tz\tok\t88\tz\nvirgl\tok\t197\tv\tok\t76\tv\tok\t225\tv\n";
        assertEquals("virgl", winner(writeResults(slow, 1)));
    }

    @Test public void aWayTooSlowInAWindowIsNotCheckedForLessBattery() throws Exception {
        String s = script();
        int a = s.indexOf("lent_check() {");
        int b = s.indexOf("\n}\n", a) + 3;
        File dir = Files.createTempDirectory("lc").toFile();
        File sh = new File(dir, "run.sh");
        // Reaching the check's first step (its label, on stderr: the caller captures stdout) means the
        // way would be checked and could be marked.
        Files.write(sh.toPath(), ("set -uo pipefail\nLENT_ONLY=0\n"
            + "declare -A W_STATUS=([virgl]=ok [turnip-zink]=ok) X_STATUS=([virgl]=ok [turnip-zink]=ok)"
            + " ROUTE_FAIL=([virgl]=1 [turnip-zink]=0) HELPER=()\n"
            + "lent_label() { echo \"checked:$1\" >&2; }\n" + s.substring(a, b)
            + "lent_check virgl; echo skipped:virgl\n").getBytes(StandardCharsets.UTF_8));
        Process p = new ProcessBuilder("bash", sh.getAbsolutePath()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        assertEquals(out, "skipped:virgl\n", out);
    }

    @Test public void theHomeScreenFilesDecideWhenWindowsMayBeTestedAndWhenTheirResultsCount() throws Exception {
        String s = script();
        int a = s.indexOf("home_left() {");
        int b = s.indexOf("\ninterrupted() {", a);
        int e = s.indexOf("\n}\n", b) + 3;
        File dir = Files.createTempDirectory("hf").toFile();
        File sh = new File(dir, "run.sh");
        Files.write(sh.toPath(), ("set -uo pipefail\nON_HOME=1; CARRY=0; INTERRUPTED=0; WINDOWED=yes; LENT_PROVEN=x\n"
            + "declare -A ROUTE_FAIL=([a]=1)\ndetail() { :; }\n"
            + "HOME_FRONT_FILE=" + dir + "/front; HOME_LEFT_FILE=" + dir + "/left; HOME_WAIT_SECONDS=0\n"
            + "HOME_TRACK_FILE=" + dir + "/track; HOME_INTERRUPTED_FILE=" + dir + "/gone\n"
            + s.substring(a, e) + "\n"
            + "wait_home; echo untracked=$?\n"
            + "touch " + dir + "/track\n"
            + "wait_home; echo front-no=$?\n"
            + "touch " + dir + "/left " + dir + "/front; wait_home; echo front-yes=$?\n"
            + "home_left && echo left-yes || echo left-no\n"
            + "touch " + dir + "/left; home_left && echo left-yes || echo left-no\n"
            + "interrupted; echo \"i=$INTERRUPTED c=$CARRY w=$WINDOWED p=[$LENT_PROVEN] r=${#ROUTE_FAIL[@]}\"\n"
            + "[ -e " + dir + "/gone ] && echo told\n")
            .getBytes(StandardCharsets.UTF_8));
        Process p = new ProcessBuilder("bash", sh.getAbsolutePath()).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        assertEquals(out, "untracked=2\nfront-no=1\nfront-yes=0\nleft-no\nleft-yes\ni=1 c=1 w=no p=[] r=0\ntold\n", out);
    }

    @Test public void aWayThatFailedInAWindowIsNotCheckedByTheLentOnlyRun() throws Exception {
        String s = script();
        int start = s.indexOf("last_window_failed() {");
        int end = s.indexOf("\n}\n", start) + 3;
        File dir = Files.createTempDirectory("lw").toFile();
        File results = new File(dir, "r.tsv");
        Files.write(results.toPath(), ("virgl\tok\t5\tx\tcrashed\t0\t\n"
            + "turnip-zink\tok\t9\tx\tok\t8\tx\n" + "software\tok\t1\tx\n").getBytes(StandardCharsets.UTF_8));
        File sh = new File(dir, "run.sh");
        Files.write(sh.toPath(), ("RESULTS_FILE=" + results.getAbsolutePath() + "\n" + s.substring(start, end)
            + "\nfor w in virgl turnip-zink software none; do last_window_failed $w && echo $w; done\n")
            .getBytes(StandardCharsets.UTF_8));
        Process p = new ProcessBuilder("bash", sh.getAbsolutePath()).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        assertEquals("virgl", out);
    }

    private static String serverKind(String psLine) throws Exception {
        String s = script();
        int start = s.indexOf("virgl_server_kind() {");
        int end = s.indexOf("\n}\n", start) + 3;
        File dir = Files.createTempDirectory("vk").toFile();
        File fake = new File(dir, "ps");
        Files.write(fake.toPath(), ("#!/bin/sh\n# procps-ng refuses the uppercase name\ncase \"$*\" in *ARGS*) exit 1 ;; esac\n" + (psLine.isEmpty() ? "echo init\n" : "echo 'init'; echo '" + psLine + "'\n"))
            .getBytes(StandardCharsets.UTF_8));
        fake.setExecutable(true);
        File sh = new File(dir, "run.sh");
        Files.write(sh.toPath(), (s.substring(start, end) + "\nvirgl_server_kind\n").getBytes(StandardCharsets.UTF_8));
        ProcessBuilder pb = new ProcessBuilder("bash", sh.getAbsolutePath());
        pb.environment().put("PATH", dir.getAbsolutePath() + ":" + System.getenv("PATH"));
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor();
        return out;
    }

    @Test public void theRunningRenderServerIsToldByItsAngleArgument() throws Exception {
        assertEquals("", serverKind(""));
        assertEquals("plain", serverKind("virgl_test_server_android"));
        assertEquals("angle", serverKind("virgl_test_server_android --angle-gl"));
    }
}
