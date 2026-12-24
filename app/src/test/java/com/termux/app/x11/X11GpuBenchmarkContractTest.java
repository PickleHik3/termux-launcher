package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The contract between the launcher and {@code termux-x11-gpu-setup}, run in a real bash: the
 * script evals {@link X11GpuProbe.Result#toTable} the way it does, and the line its own
 * {@code write_results} writes reads back through {@link X11GpuProfileStore.Results#parse}.
 * Skipped where there is no bash.
 */
public class X11GpuBenchmarkContractTest {

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private String script;
    private String writeResults;

    @Before
    public void setUp() throws Exception {
        Assume.assumeTrue("bash is needed", new File("/bin/bash").canExecute()
            || new File("/usr/bin/bash").canExecute());
        File asset = new File("src/main/assets/x11/x11-gpu-setup.sh");
        if (!asset.isFile()) asset = new File("app/src/main/assets/x11/x11-gpu-setup.sh");
        script = new String(Files.readAllBytes(asset.toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("(?ms)^write_results\\(\\) \\{\\n.*?^\\}\\n").matcher(script);
        assertTrue("the script has write_results", m.find());
        writeResults = m.group() + "way_versions() { echo \"$1-package=1\"; }\n";
    }

    /** Runs {@code body} after the script's own preamble: the arrays declared, the table eval'd. */
    private String bash(X11GpuProbe.Result gpu, String body) throws Exception {
        File table = temp.newFile();
        Files.write(table.toPath(), gpu.toTable().getBytes(StandardCharsets.UTF_8));
        File out = temp.newFolder();
        String program = "set -uo pipefail\n"
            + "declare -A PKGS ENV HELPER WHY SKIP SCORES STATUSES RENDERERS\n"
            + "CANDIDATES=(); GPU_NAME=unknown\n"
            + "eval \"$(cat \"$1\")\"\n"
            + "OUT_DIR=$2; RESULTS_FILE=$2/x11-gpu-results.tsv\n"
            + writeResults
            + body;
        Process process = new ProcessBuilder(Arrays.asList("bash", "-c", program, "bash",
            table.getAbsolutePath(), out.getAbsolutePath())).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(output, 0, process.exitValue());
        return output;
    }

    private static X11GpuProbe.Inputs mali(String renderer) {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "mali";
        in.vulkanVendor = "mali";
        in.glRenderer = renderer;
        return in;
    }

    @Test
    public void theTableEvalsAndTheResultsLineParses() throws Exception {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(mali("Mali-G78 MP14"));
        String output = bash(gpu, ""
            + "STATUSES[software]=ok; SCORES[software]=120; RENDERERS[software]='llvmpipe (LLVM 17, 128 bits)'\n"
            + "STATUSES[virgl-angle]=ok; SCORES[virgl-angle]=812; RENDERERS[virgl-angle]=$'virgl\\t(ANGLE)'\n"
            + "STATUSES[vulkan-wrapper]='timed out'; SCORES[vulkan-wrapper]=0\n"
            + "STATUSES[virgl]='not accelerated'; SCORES[virgl]=0; RENDERERS[virgl]=llvmpipe\n"
            + "write_results\n"
            + "printf '%s|%s|%s\\n' \"${CANDIDATES[*]}\" \"${HELPER[virgl-angle]}\" \"${ENV[software]}\"\n"
            + "cat \"$RESULTS_FILE\"\n");

        String[] lines = output.split("\n", 2);
        assertEquals("virgl-angle vulkan-wrapper virgl|virgl_test_server_android --angle-gl|"
            + String.join(" ", gpu.software().env), lines[0]);
        X11GpuProfileStore.Results results = X11GpuProfileStore.Results.parse(lines[1], 1L);
        assertNotNull(lines[1], results);
        assertEquals(Arrays.asList("software", "virgl-angle", "vulkan-wrapper", "virgl"),
            new java.util.ArrayList<>(results.byProfile.keySet()));
        assertEquals(812, results.get("virgl-angle").score);
        assertEquals("a tab in the renderer does not split the line", "virgl (ANGLE)",
            results.get("virgl-angle").renderer);
        assertEquals(X11GpuProfileStore.Outcome.TIMED_OUT, results.get("vulkan-wrapper").outcome);
        assertEquals(X11GpuProfileStore.Outcome.NOT_ACCELERATED, results.get("virgl").outcome);
    }

    @Test
    public void aProofThatFramesReachTheScreenWithoutACopyIsReadBackPerWay() throws Exception {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(mali("Mali-G78 MP14"));
        String run = "STATUSES[software]=ok; SCORES[software]=120; RENDERERS[software]=llvmpipe\n"
            + "write_results\n"
            + "cat \"$RESULTS_FILE\"\n";
        X11GpuProfileStore.Results proven = X11GpuProfileStore.Results.parse(bash(gpu, "LENT_PROVEN='turnip-zink virgl-angle'\n" + run), 1L);
        assertNotNull(proven);
        assertTrue(proven.provenForBattery("turnip-zink"));
        assertTrue(proven.provenForBattery("virgl-angle"));
        assertFalse("a way that was not proven is not marked", proven.provenForBattery("virgl"));
        assertFalse(proven.provenForBattery("software"));
        X11GpuProfileStore.Results unproven = X11GpuProfileStore.Results.parse(bash(gpu, run), 1L);
        assertNotNull(unproven);
        assertFalse(unproven.provenForBattery("turnip-zink"));
        assertFalse(unproven.provenForBattery("virgl-angle"));
    }

    /** The benchmark's verdict on the window host's answer line, by its own functions. */
    private String lentVerdict(String answer) throws Exception {
        StringBuilder fns = new StringBuilder();
        for (String name : new String[] {"lent_verdict", "lent_field"}) {
            Matcher m = Pattern.compile("(?ms)^" + name + "\\(\\) \\{\\n.*?^\\}\\n").matcher(script);
            assertTrue("the script has " + name, m.find());
            fns.append(m.group());
        }
        Process process = new ProcessBuilder(Arrays.asList("bash", "-c", fns
            + "line=$1\n"
            + "lent_verdict \"$(lent_field \"$line\" posts)\" \"$(lent_field \"$line\" lent)\" \"$(lent_field \"$line\" pattern)\"\n",
            "bash", answer)).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        return output;
    }

    @Test
    public void onlyFramesShownWithoutACopyAndTheRightPictureProveThePhone() throws Exception {
        assertEquals("1", lentVerdict("posts=900 lent=880 pattern=ok"));
        assertEquals("frames copied, not shown as lent", "0", lentVerdict("posts=900 lent=0 pattern=ok"));
        assertEquals("mostly copied", "0", lentVerdict("posts=900 lent=300 pattern=ok"));
        assertEquals("too few to tell", "0", lentVerdict("posts=40 lent=40 pattern=ok"));
        assertEquals("a wrong picture", "0", lentVerdict("posts=900 lent=880 pattern=bad:top_left_at_3,4"));
        assertEquals("no window", "0", lentVerdict("window=none"));
        assertEquals("no host", "0", lentVerdict("unavailable"));
    }

    @Test
    public void onAKnownFreezeGpuEveryGpuProfileIsSkipped() throws Exception {
        X11GpuProbe.Result gpu = X11GpuProbe.evaluate(mali("Mali-G52 MC2"));
        String output = bash(gpu, ""
            + "for c in \"${CANDIDATES[@]}\"; do [ -n \"${SKIP[$c]:-}\" ] && printf '%s ' \"$c\"; done\n");
        assertEquals("virgl-angle vulkan-wrapper virgl ", output);
    }

    // ---- the test display ----

    /** The script's own definition of shell function {@code name}. */
    private String function(String name) {
        Matcher m = Pattern.compile("(?ms)^" + Pattern.quote(name) + "\\(\\) \\{\\n.*?^\\}\\n").matcher(script);
        assertTrue("the script has " + name, m.find());
        return m.group();
    }

    /** Runs {@code body} in bash with {@code $1} a fresh folder; returns what it printed. */
    private String run(String body) throws Exception {
        File dir = temp.newFolder();
        Process process = new ProcessBuilder(Arrays.asList("bash", "-c", "set -uo pipefail\n" + body,
            "bash", dir.getAbsolutePath())).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(60, TimeUnit.SECONDS));
        assertEquals(output, 0, process.exitValue());
        return output;
    }

    @Test
    public void theTestDisplayIsAlwaysANewOneTheLauncherIsNeverToldAbout() {
        assertTrue("started headless, without the input-method helper", script.contains(
            "TERMUX_X11_HEADLESS=1 TERMUX_X11_IM=0 termux-x11 \"$TEST_DISPLAY\" -ac"));
        assertTrue("a display that is already running is never reused",
            script.contains("display_in_use \"$n\" || { DISPLAY_NO=$n; break; }"));
        assertTrue("never a broad pkill of display servers", !script.contains("pkill -f termux-x11")
            && !script.contains("pkill termux-x11"));
    }

    @Test
    public void stoppingTheTestDisplayStopsThatServerAndNoOther() throws Exception {
        Assume.assumeTrue("needs /proc", new File("/proc/self/cmdline").canRead());
        String output = run(""
            + "TMPDIR=$1; HOME=$1; DISPLAY_NO=7\n"
            + function("is_x11_server") + function("display_answers") + function("display_in_use")
            + function("stop_display")
            + "mkdir -p \"$TMPDIR/.X11-unix\"; : > \"$TMPDIR/.X11-unix/X7\"; echo 1 > \"$TMPDIR/.X7-lock\"\n"
            + "(exec -a 'termux-x11 com.test :7 -ac' sleep 30) & SERVER_PID=$!\n"
            + "(exec -a 'termux-x11 com.test :8 -ac' sleep 30) & OTHER=$!\n"
            + "sleep 0.3\n"
            + "is_x11_server $SERVER_PID 7 && echo ours-is-7\n"
            + "is_x11_server $SERVER_PID 8 || echo ours-is-not-8\n"
            + "display_in_use 8 && echo 8-in-use\n"
            + "display_in_use 9 || echo 9-free\n"
            + "pid=$SERVER_PID; stop_display\n"
            + "is_x11_server $pid 7 || echo ours-stopped\n"
            + "kill -0 $OTHER && echo other-running\n"
            + "[ -e \"$TMPDIR/.X11-unix/X7\" ] || echo socket-gone\n"
            + "[ -e \"$TMPDIR/.X7-lock\" ] || echo lock-gone\n"
            + "kill $OTHER\n");
        assertEquals("ours-is-7\nours-is-not-8\n8-in-use\n9-free\nours-stopped\nother-running\n"
            + "socket-gone\nlock-gone\n", output);
    }

    // ---- the Vulkan wrapper ----

    /** The wrapper's pin and its functions, with the package manager and the network stubbed. */
    private String wrapperPrelude(String pm, String arch, String download) {
        Matcher m = Pattern.compile("(?ms)^WRAPPER_PKG=.*?^WRAPPER_DIR=\"\"\\n").matcher(script);
        assertTrue("the script pins the wrapper", m.find());
        Matcher opts = Pattern.compile("(?m)^APT_OPTS=.*\\n").matcher(script);
        assertTrue("the script names apt's options", opts.find());
        return "TMPDIR=$1; LOG=$1/log; PM=" + pm + "\n" + opts.group()
            + "detail() { :; }\n"
            + "pacman-conf() { echo " + arch + "; }\n"
            + "dpkg() { echo " + arch + "; }\n"
            + "uname() { echo " + arch + "; }\n"
            + "curl() { local out=''; while [ $# -gt 1 ]; do [ \"$1\" = -o ] && out=$2; shift; done; "
            + "echo \"$1\" > \"$TMPDIR/url\"; printf '%s' '" + download + "' > \"$out\"; }\n"
            + "pacman() { echo \"pacman $*\" >> \"$TMPDIR/calls\"; }\n"
            + "apt-get() { echo \"apt-get $*\" >> \"$TMPDIR/calls\"; }\n"
            + "LOCK_WAIT=5; LOCK_POLL=1; MINE=; INSTALLING=0; BEFORE=\n"
            + "installed_now() { :; }\n"
            + function("set_minus") + function("pacman_runs") + function("pm_waits")
            + m.group() + function("wrapper_file") + function("drop_wrapper_download")
            + function("repack_wrapper") + function("install_wrapper");
    }

    @Test
    public void theWrapperIsPinnedToFourFilesByChecksum() throws Exception {
        String output = run(wrapperPrelude("pacman", "aarch64", "")
            + "for k in \"${!WRAPPER_SHA256[@]}\"; do echo \"$k=${WRAPPER_SHA256[$k]}\"; done | LC_ALL=C sort\n"
            + "echo \"$WRAPPER_URL\"\n");
        assertEquals(""
            + "vulkan-wrapper-android_25.0.0-3-aarch64.pkg.tar.xz=407a024fe25c37e34e83d32a199eb82e204aa1c80f391c5eecc88d5d4ca98f96\n"
            + "vulkan-wrapper-android_25.0.0-3-arm.pkg.tar.xz=dec9d90eed2cb4d5e21acd665661e3f20476d13711b9c27eb38d9c276a3d4890\n"
            + "vulkan-wrapper-android_25.0.0-3_aarch64.deb=fc11784fee6a553eae78b30a4bff267981b735be7b1d4fac4e894e09be8058ca\n"
            + "vulkan-wrapper-android_25.0.0-3_arm.deb=2fbbf12d692534e640d270faa8f840c08ef0d38a65cbb191dd1bf896a32b923f\n"
            + "https://github.com/sabamdarif/termux-desktop/releases/download/vulkan-wrapper-android_25.0.0-3\n",
            output);
    }

    @Test
    public void eachPackageManagerAndProcessorGetsItsOwnFile() throws Exception {
        assertEquals("vulkan-wrapper-android_25.0.0-3-aarch64.pkg.tar.xz\n",
            run(wrapperPrelude("pacman", "aarch64", "") + "wrapper_file\n"));
        assertEquals("vulkan-wrapper-android_25.0.0-3_arm.deb\n",
            run(wrapperPrelude("apt", "arm", "") + "wrapper_file\n"));
        assertEquals("none\n",
            run(wrapperPrelude("apt", "x86_64", "") + "wrapper_file || echo none\n"));
    }

    private static boolean hasSha256sum() {
        return new File("/usr/bin/sha256sum").canExecute() || new File("/bin/sha256sum").canExecute();
    }

    @Test
    public void aDownloadThatIsNotThePinnedFileIsNeverInstalled() throws Exception {
        Assume.assumeTrue("needs sha256sum", hasSha256sum());
        String output = run(wrapperPrelude("pacman", "aarch64", "not the wrapper")
            + "install_wrapper || echo refused\n"
            + "[ -e \"$TMPDIR/calls\" ] || echo nothing-installed\n"
            + "ls -d \"$TMPDIR\"/vulkan-wrapper.* 2>/dev/null || echo download-deleted\n");
        assertEquals("refused\nnothing-installed\ndownload-deleted\n", output);
    }

    /**
     * The published pacman file lists "./.PKGINFO" and a version with no release, which pacman
     * refuses as "missing package metadata": repacked, the metadata comes first under its own
     * name and the version carries the release.
     */
    @Test
    public void thePacmanFileIsRepackedSoPacmanCanReadIt() throws Exception {
        String output = run(wrapperPrelude("pacman", "aarch64", "")
            + "src=$TMPDIR/src; mkdir -p \"$src/data/usr/lib\"; echo so > \"$src/data/usr/lib/libvulkan_wrapper.so\"\n"
            + "printf 'pkgname = vulkan-wrapper-android\\npkgver = 25.0.0\\narch = aarch64\\n' > \"$src/.PKGINFO\"\n"
            + "echo b > \"$src/.BUILDINFO\"; echo m > \"$src/.MTREE\"\n"
            + "(cd \"$src\" && tar -cJf \"$TMPDIR/published.pkg.tar.xz\" .)\n"
            + "WRAPPER_DIR=$(mktemp -d \"$TMPDIR/vulkan-wrapper.XXXXXX\")\n"
            + "out=$(repack_wrapper \"$TMPDIR/published.pkg.tar.xz\") || echo failed\n"
            + "echo \"${out#$WRAPPER_DIR/}\"\n"
            + "tar -tf \"$out\" | head -4\n"
            + "tar -xOf \"$out\" .PKGINFO | grep pkgver\n");
        assertEquals("vulkan-wrapper-android-25.0.0-3.pkg.tar\n"
            + ".PKGINFO\n.BUILDINFO\n.MTREE\ndata/\n"
            + "pkgver = 25.0.0-3\n", output);
    }

    @Test
    public void thePinnedFileIsInstalledFromDiskAndTheDownloadDeleted() throws Exception {
        Assume.assumeTrue("needs sha256sum", hasSha256sum());
        String body = "name=$(wrapper_file)\n"
            + "WRAPPER_SHA256[$name]=$(printf '%s' 'the wrapper' | sha256sum | awk '{ print $1 }')\n"
            + "install_wrapper && echo installed\n"
            + "sed \"s|$TMPDIR/vulkan-wrapper\\.[^/]*/|<tmp>/|\" \"$TMPDIR/calls\"\n"
            + "cat \"$TMPDIR/url\"\n"
            + "ls -d \"$TMPDIR\"/vulkan-wrapper.* 2>/dev/null || echo download-deleted\n";
        String url = "https://github.com/sabamdarif/termux-desktop/releases/download/vulkan-wrapper-android_25.0.0-3/";
        assertEquals("installed\n"
                + "pacman -U --noconfirm <tmp>/vulkan-wrapper-android-25.0.0-3.pkg.tar\n"
                + url + "vulkan-wrapper-android_25.0.0-3-aarch64.pkg.tar.xz\n"
                + "download-deleted\n",
            run(wrapperPrelude("pacman", "aarch64", "the wrapper")
                + "repack_wrapper() { echo \"$WRAPPER_DIR/$WRAPPER_PKG-$WRAPPER_VERSION.pkg.tar\"; }\n" + body));
        assertEquals("installed\n"
                + "apt-get install -y -o DPkg::Lock::Timeout=0"
                + " -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold"
                + " <tmp>/vulkan-wrapper-android_25.0.0-3_aarch64.deb\n"
                + url + "vulkan-wrapper-android_25.0.0-3_aarch64.deb\n"
                + "download-deleted\n",
            run(wrapperPrelude("apt", "aarch64", "the wrapper") + body));
    }

    // ---- the test in a window (Linux apps open in Windows) ----

    private static X11GpuProbe.Result adreno() {
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.eglVendor = "adreno";
        in.vulkanVendor = "adreno";
        in.kgsl = true;
        in.kgslModel = "Adreno730v2";
        in.glRenderer = "Adreno (TM) 730";
        in.mesaDri = true;
        in.icdFiles = Arrays.asList("freedreno_icd.aarch64.json");
        return X11GpuProbe.evaluate(in);
    }

    /** The table says where Linux apps open; the script reads windows only from it. */
    @Test
    public void theTableSaysWhereLinuxAppsOpen() throws Exception {
        X11GpuProbe.Result gpu = adreno();
        assertTrue(gpu.toTable(true, null).contains("\nROUTE=windows\n"));
        assertTrue(gpu.toTable().contains("\nROUTE=single-screen\n"));
        assertTrue("the script tests in a window only for Windows",
            function("windowed_pass").contains("[ \"$ROUTE\" = windows ] || return 0"));
    }

    /** The way the script keeps, and the one the launcher's Automatic takes, from the same results file. */
    private String winner(boolean windows, String... rows) throws Exception {
        String results = "software\tok\t15\tllvmpipe\tok\t9\tllvmpipe\tok\t11\tllvmpipe\n" + String.join("\n", rows) + "\n";
        X11GpuProbe.Inputs in = new X11GpuProbe.Inputs();
        in.kgsl = true;
        in.vulkanVendor = "adreno";
        in.mesaDri = true;
        in.virglServer = true;
        in.icdFiles = Arrays.asList("freedreno_icd.aarch64.json", "wrapper_icd.aarch64.json");
        String launcher = new GraphicsEvidence(X11GpuProfileStore.Results.parse(results, 1L), windows, null, 0L,
            java.util.Collections.emptySet(), 0L).automatic(X11GpuProbe.evaluate(in)).profile.id;
        String script = run("declare -A SCORES\nROUTE=" + (windows ? "windows" : "single-screen") + "\n"
            + "RESULTS_FILE=$1/results.tsv\nprintf '%s' '" + results + "' > \"$RESULTS_FILE\"\n"
            + function("pick_winner") + "pick_winner; echo \"$WINNER\"\n").trim();
        assertEquals("the script and the launcher choose alike", launcher, script);
        return script;
    }

    /** The rule is written twice, in Java and in awk: no results file may read differently in the two. */
    @Test
    public void theScriptAndAutomaticAgreeOnEveryResultsFile() throws Exception {
        X11GpuProbe.Result gpu = GraphicsEvidenceTest.adreno(Arrays.asList("turnip-zink", "virgl"));
        StringBuilder files = new StringBuilder();
        StringBuilder launcher = new StringBuilder();
        for (GraphicsEvidenceTest.Tested test : GraphicsEvidenceTest.everyResult()) {
            for (boolean windows : new boolean[] {false, true}) {
                String file = test.text.replace("\n", "|");
                files.append(windows ? "windows" : "single-screen").append(' ').append(file).append('\n');
                launcher.append(new GraphicsEvidence(X11GpuProfileStore.Results.parse(test.text, 1L), windows, null, 0L,
                    java.util.Collections.emptySet(), 0L).automatic(gpu).profile.id)
                    .append(' ').append(windows).append(' ').append(file).append('\n');
            }
        }
        File all = temp.newFile();
        Files.write(all.toPath(), files.toString().getBytes(StandardCharsets.UTF_8));
        String script = run("declare -A SCORES\nRESULTS_FILE=$1/results.tsv\n" + function("pick_winner")
            + "while IFS=' ' read -r ROUTE file; do printf '%s' \"${file//|/$'\\n'}\" > \"$RESULTS_FILE\"; pick_winner\n"
            + "[ $ROUTE = windows ] && w=true || w=false; echo \"$WINNER $w $file\"; done < '" + all.getAbsolutePath() + "'\n");
        assertEquals("the script and the launcher choose alike", launcher.toString(), script);
    }

    /** Steady frames at the screen's rate first, then speed; never a way that did not pass where apps open. */
    @Test
    public void theScriptAndAutomaticChooseTheSameWay() throws Exception {
        String at120 = "phone\tacme/one/one:14/AB\t120\t1";
        assertEquals("both keep up: the launcher's order, not the higher score", "turnip-zink",
            winner(false, "turnip-zink\tok\t130\tz", "virgl\tok\t400\tv", at120));
        assertEquals("only one keeps up", "virgl",
            winner(false, "turnip-zink\tok\t100\tz", "virgl\tok\t125\tv", at120));
        assertEquals("none keeps up: the fastest", "virgl",
            winner(false, "turnip-zink\tok\t60\tz", "virgl\tok\t90\tv", at120));
        assertEquals("in windows the score there counts", "virgl", winner(true,
            "turnip-zink\tok\t300\tz\tok\t70\tz\tok\t90\tz", "virgl\tok\t200\tv\tok\t125\tv\tok\t90\tv", at120));
        assertEquals("not tried in a window yet, so not passed", "software", winner(true, "turnip-zink\tok\t300\tz", at120));
        assertEquals("in step with the screen comes first", "virgl", winner(true,
            "turnip-zink\tok\t300\tz\tok\t160\tz\tok\t90\tz", "virgl\tok\t200\tv\tok\t80\tv\tok\t90\tv", at120, "battery\tvirgl\tproven"));
        assertEquals("failing in a window rules it out", "virgl", winner(true,
            "turnip-zink\tok\t300\tz\tcrashed\t0\t\t\t0\t", "virgl\tok\t200\tv\tok\t80\tv\tok\t90\tv", at120, "battery\tturnip-zink\tproven"));
        assertEquals("nor an X11 window's timeout", "software", winner(true,
            "turnip-zink\tok\t300\tz\tok\t160\tz\ttimed-out\t0\t", at120));
        assertEquals("not twice software", "software", winner(false, "turnip-zink\tok\t29\tz", "virgl\ttoo-much-memory\t0\t", at120));
        assertEquals("a file with no refresh rate: the fastest", "virgl", winner(false, "turnip-zink\tok\t130\tz", "virgl\tok\t400\tv"));
    }

    @Test
    public void aWayThatFailsInAWindowIsNotCheckedForBattery() throws Exception {
        // window_fails: native and, where compared, X11 must each finish at twice software.
        assertEquals("0\n0\n1\n1\n1\n1\n", run(function("window_fails")
            + "window_fails ok 160 9 ok 400 11\n"
            + "window_fails ok 160 9 '' 0 0\n"
            + "window_fails ok 17 9 ok 400 11\n"
            + "window_fails 'not accelerated' 30 9 ok 400 11\n"
            + "window_fails ok 160 9 'timed out' 0 11\n"
            + "window_fails ok 160 9 ok 21 11\n"));
    }

    // ---- a way that freezes the phone, or fills its memory ----

    /** The script's {@code run_test} on {@code program}, with what the phone's table adds. */
    private String runTest(String way, String program, String after) throws Exception {
        String table = adreno().toTable(false, new X11GpuProbe.TestPhone(41, "acme/one/one:14/AB", 120,
            java.util.Collections.singleton("virgl"), X11GpuProbe.Profile.SOFTWARE, ""));
        return run("declare -A PKGS ENV HELPER WHY SKIP\n" + table
            + "TMPDIR=$1; OUT_DIR=$1/conf; TRY_NOTE=$OUT_DIR/x11-gpu-trying; LOG=$1/log; TEST_TIMEOUT=20; VIRGL_PID=; CLIENT_OUT=; MEM_ALL=0\n"
            + "TEST_CMD=\"" + program + "\"\nstop_virgl() { :; }\n"
            + function("try_begins") + function("try_ended") + function("read_free") + function("too_much_memory")
            + function("client_ends") + function("stop_client_program") + function("drop_client_output")
            + function("classify") + function("run_test")
            + "run_test " + way + " A=b -\necho \"$STATUS\"\n" + after);
    }

    @Test
    public void theWayBeingTriedIsOnDiskForTheLauncherWhileItRuns() throws Exception {
        String output = runTest("turnip-zink", "cat $1/conf/x11-gpu-trying", "cat \"$LOG\" | grep acme\n"
            + "[ -e \"$TRY_NOTE\" ] || echo gone\n");
        String[] lines = output.split("\n");
        GraphicsTryNote note = GraphicsTryNote.parse(lines[1]);
        assertNotNull(output, note);
        assertEquals(java.util.Collections.singleton("turnip-zink"), note.profiles);
        assertEquals(GraphicsTryNote.Meaning.FROZE, note.meaning(42, 0, "acme/one/one:14/AB", false));
        assertEquals("gone", lines[2]);
        assertTrue("software is the safe way: nothing to note",
            runTest("software", "ls $1", "").startsWith("crashed\n"));
    }

    @Test
    public void aWayThatFrozeThePhoneIsNotTriedAgain() throws Exception {
        String table = adreno().toTable(false, new X11GpuProbe.TestPhone(41, "x", 120,
            java.util.Collections.singleton("virgl"), null, ""));
        assertEquals("it froze this phone|\n", run("declare -A PKGS ENV HELPER WHY SKIP\n" + table
            + "echo \"${SKIP[virgl]:-}|${SKIP[turnip-zink]:-}\"\n"));
    }

    @Test
    public void aTestThatTakesTheMemoryIsStopped() throws Exception {
        String output = run(function("too_much_memory")
            + "t() { too_much_memory $1 $2 8000000 && echo stop || echo go; }\n"
            + "t 3000000 3900000\nt 2800000 3900000\nt 390000 700000\nt 390000 600000\nt 100 0\n");
        assertEquals("go\nstop\nstop\ngo\ngo\n", output);
        String stopped = run("TMPDIR=$1; MEM_START=1; MEM_ALL=1; CLIENT_OUT=$1/out\n"
            + "read_free() { MEM_FREE=0; }\ntoo_much_memory() { return 0; }\n"
            + function("client_ends") + function("stop_client_program") + function("drop_client_output") + function("classify")
            + "timeout 30 sleep 30 > \"$CLIENT_OUT\" & CLIENT_PID=$!\npid=$CLIENT_PID\n"
            + "client_ends; classify virgl \"$CLIENT_RC\" \"$CLIENT_TEXT\"; echo \"$STATUS\"\n"
            + "kill -0 $pid 2>/dev/null || echo ended\n");
        assertEquals("too much memory\nended\n", stopped);
    }

    /** The windowed columns write_results adds read back through the store's parser. */
    @Test
    public void theWindowColumnsParse() throws Exception {
        X11GpuProbe.Result gpu = adreno();
        String output = bash(gpu, ""
            + "declare -A W_STATUS W_SCORE W_RENDERER X_STATUS X_SCORE X_RENDERER\n"
            + "WINDOWED=yes\n"
            + "STATUSES[software]=ok; SCORES[software]=15; RENDERERS[software]=llvmpipe\n"
            + "W_STATUS[software]=ok; W_SCORE[software]=9; W_RENDERER[software]=llvmpipe\n"
            + "X_STATUS[software]=ok; X_SCORE[software]=11; X_RENDERER[software]=llvmpipe\n"
            + "STATUSES[turnip-zink]=ok; SCORES[turnip-zink]=192; RENDERERS[turnip-zink]='zink Adreno'\n"
            + "W_STATUS[turnip-zink]=ok; W_SCORE[turnip-zink]=160; W_RENDERER[turnip-zink]=$'zink\\tAdreno'\n"
            + "X_STATUS[turnip-zink]='timed out'; X_SCORE[turnip-zink]=0\n"
            + "STATUSES[virgl]=ok; SCORES[virgl]=180\n"
            + "W_STATUS[virgl]=crashed; W_SCORE[virgl]=0\n"
            + "STATUSES[vulkan-wrapper]=crashed; SCORES[vulkan-wrapper]=0\n"
            + "write_results\n"
            + "cat \"$RESULTS_FILE\"\n");
        X11GpuProfileStore.Results results = X11GpuProfileStore.Results.parse(output, 1L);
        assertNotNull(output, results);
        assertEquals("the versions tested are kept with them", "turnip-zink-package=1", results.versions("turnip-zink"));
        X11GpuProfileStore.Score turnip = results.get("turnip-zink");
        assertEquals(192, turnip.score);
        assertEquals(160, turnip.window.score);
        assertEquals("zink Adreno", turnip.window.renderer);
        assertEquals(X11GpuProfileStore.Outcome.TIMED_OUT, turnip.xWindow.outcome);
        assertEquals(X11GpuProfileStore.Outcome.TIMED_OUT, turnip.forRoute(true).outcome);
        assertEquals(X11GpuProfileStore.Outcome.CRASHED, results.get("virgl").window.outcome);
        assertEquals("not tried in a window", null, results.get("vulkan-wrapper").window);
        assertEquals(11, results.get("software").xWindow.score);
    }

    /**
     * What a window test gets is the launcher's own export lines for an app picked to that way:
     * they eval in bash, carry the Wayland socket, the shared X server and, for turnip-zink, the
     * lines the Wayland host needs on top of the profile's.
     */
    @Test
    public void theWindowEnvironmentIsTheLaunchersAndEvals() throws Exception {
        X11GpuProbe.Recommendation turnip = adreno().find(X11GpuProbe.Profile.TURNIP_ZINK);
        assertNotNull(turnip);
        String exports = X11LinuxAppRunner.waylandExports(turnip, "/prefix/tmp/wayland-0", ":1", null);
        String output = run("unset DISPLAY\n" + exports
            + "printf '%s|%s|%s|%s|%s|%s\\n' \"$WAYLAND_DISPLAY\" \"$DISPLAY\" \"$QT_QPA_PLATFORM\" "
            + "\"$MESA_LOADER_DRIVER_OVERRIDE\" \"$LIBGL_KOPPER_DRI2\" \"$MESA_VK_WSI_DEBUG\"\n");
        assertEquals("/prefix/tmp/wayland-0|:1|wayland;xcb|zink|1|sw\n", output);
        assertTrue("the script asks the launcher, not a copy of its lines",
            function("wl_exports").contains("launcherctl x11 gpu --wayland-env"));
        assertTrue(!script.contains("LIBGL_KOPPER_DRI2"));
    }

    /** However the run ends, a test window it opened is closed with the rest. */
    @Test
    public void cleanupClosesTheTestWindow() {
        String cleanup = function("cleanup");
        assertTrue(cleanup.contains("stop_client"));
        assertTrue(cleanup.indexOf("stop_client") < cleanup.indexOf("stop_display"));
    }
}
