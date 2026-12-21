package com.termux.app.install;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The prelude's {@code pkg}, run by a real bash against stand-in package managers that print their arguments. */
public class InstallScriptTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String COMMAND =
        "pkg install -y x11-repo && pkg install -y xwayland openbox && pkg update && pkg upgrade -y && pkg list-installed";

    private static final String LOCK = "-o DPkg::Lock::Timeout=600";

    /** What apt gets for {@link #COMMAND}, a half-done dpkg finished first. */
    private static final String APT_CALLS = String.join("\n",
        "dpkg --configure -a --force-confdef --force-confold",
        "pkg install -y " + LOCK + " -o Dpkg::Options::=--force-confnew -y x11-repo",
        "pkg install -y " + LOCK + " -o Dpkg::Options::=--force-confnew -y xwayland openbox",
        "pkg update",
        "pkg upgrade -y " + LOCK + " -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold",
        "pkg list-installed", "");

    /** What pacman gets for {@link #COMMAND}. */
    private static final String PACMAN_CALLS = String.join("\n",
        "pacman -Sy --needed --noconfirm xwayland openbox",
        "pacman -Syu --noconfirm",
        "pacman -Syu --noconfirm",
        "pkg list-installed", "");

    /** Termux's resolver as a bootstrap builds it: the app's variable, else the built-in default. */
    static String resolver(String builtIn) {
        return "if [ -z \"${TERMUX_APP_PACKAGE_MANAGER-}\" ]; then\n"
            + "\tTERMUX_APP_PACKAGE_MANAGER=\"" + builtIn + "\"\nfi\nexport TERMUX_APP_PACKAGE_MANAGER\n";
    }

    /** A prefix to run the script in: which tools it has, what its resolver says, a held lock. */
    private final class Prefix {
        boolean pacman, dpkg, pacmanLock, aptGet, listsBusy;
        int dpkgExit;
        String resolver;

        Prefix pacman() { pacman = true; return this; }
        Prefix dpkg() { dpkg = true; return this; }
        Prefix dpkgExit(int exit) { dpkg = true; dpkgExit = exit; return this; }
        Prefix resolver(String text) { resolver = text; return this; }
        Prefix pacmanLock() { pacmanLock = true; return this; }
        Prefix aptGet() { aptGet = true; return this; }
        /** Another refresh holds the package lists the first two times pkg's own apt asks. */
        Prefix listsBusy() { listsBusy = true; return this; }

        String run() throws Exception { return run(COMMAND); }

        /**
         * Runs {@link #COMMAND} and returns the calls made. The stand-in {@code pkg} is Termux's
         * with its options: on pacman (by the resolver) {@code install} is {@code pacman -Sy --needed}
         * with every option passed on, and the stand-in pacman refuses apt's {@code -o} as the real
         * one does. The stand-in {@code sleep} lets a held pacman lock go.
         */
        String run(String command) throws Exception {
            File root = tmp.newFolder();
            File bin = new File(root, "bin");
            File prefix = new File(root, "prefix");
            assertTrue(bin.mkdirs() && prefix.mkdirs());
            File log = new File(root, "calls");
            File lock = new File(prefix, "var/lib/pacman/db.lck");
            String record = "#!/bin/sh\necho \"${0##*/} $*\" >> '" + log + "'\n";
            write(new File(bin, "pkg"), record
                + "if [ -f \"$PREFIX/bin/termux-setup-package-manager\" ]; then"
                + " . \"$PREFIX/bin/termux-setup-package-manager\" || exit 1; fi\n"
                + "if [ \"${TERMUX_APP_PACKAGE_MANAGER-}\" = pacman ] && [ \"$1\" = install ]; then"
                + " shift; exec pacman -Sy --needed \"$@\"; fi\n");
            // Only a held lock's wait is recorded; sleeping lets the lock go (rm by its path: PATH is the stand-ins).
            String rm = new File("/usr/bin/rm").canExecute() ? "/usr/bin/rm" : "/bin/rm";
            write(new File(bin, "sleep"), "#!/bin/sh\nif [ -e '" + lock + "' ]; then echo \"sleep $*\" >> '"
                + log + "'; " + rm + " -f '" + lock + "'; fi\n");
            if (pacman) {
                write(new File(bin, "pacman"), record
                    + "for a in \"$@\"; do if [ \"$a\" = -o ]; then echo \"error: invalid option '-o'\" >&2; exit 1; fi; done\n");
                assertTrue(new File(prefix, "etc").mkdirs() && new File(prefix, "etc/pacman.conf").createNewFile());
                assertTrue(new File(prefix, "var/lib/pacman/local/pacman-7.0.0-1").mkdirs());
            }
            if (dpkg) write(new File(bin, "dpkg"), record + "exit " + dpkgExit + "\n");
            if (aptGet) write(new File(bin, "apt-get"), record);
            if (listsBusy) {
                for (String tool : new String[]{"mktemp", "grep", "cat", "rm", "bash"})
                    Files.createSymbolicLink(new File(bin, tool).toPath(), new File("/usr/bin", tool).toPath());
                write(new File(bin, "pkg"), "#!/usr/bin/bash\nset -eu\necho \"pkg $*\" >> '" + log
                    + "'\nshift\napt update\napt install \"$@\"\n");
                write(new File(bin, "apt"), record + "[ \"$1\" != update ] || [ $(grep -c 'apt update' '" + log
                    + "') -ge 3 ] || { echo 'E: Could not get lock lists/lock' >&2; exit 100; }\n");
            }
            if (resolver != null) write(new File(prefix, "bin/termux-setup-package-manager"), resolver);
            if (pacmanLock) assertTrue(lock.createNewFile());
            File script = new File(root, "run.sh");
            String bash = new File("/usr/bin/bash").canExecute() ? "/usr/bin/bash" : "/bin/bash";
            write(script, InstallScript.of(bash, new File(root, "pid").getPath(), command));
            ProcessBuilder builder = new ProcessBuilder(bash, script.getPath()).redirectErrorStream(true);
            builder.environment().put("PATH", bin.getPath());
            builder.environment().put("PREFIX", prefix.getPath());
            builder.environment().remove("TERMUX_APP_PACKAGE_MANAGER");
            builder.environment().remove("TERMUX_MAIN_PACKAGE_FORMAT");
            Process p = builder.start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(out, 0, p.waitFor());
            return log.exists() ? new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8) : "";
        }
    }

    private static void write(File file, String text) throws IOException {
        File dir = file.getParentFile();
        if (!dir.isDirectory()) assertTrue(dir.mkdirs());
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        assertTrue(file.setExecutable(true));
    }

    @Test public void onAptPkgAnswersYesWaitsForTheLockAndAHalfDoneDpkgIsFinishedFirst() throws Exception {
        assertEquals(APT_CALLS, new Prefix().dpkg().run());
    }

    @Test public void onPacmanPkgIsPacmanWithoutTheRepoNamesOrQuestions() throws Exception {
        assertEquals(PACMAN_CALLS, new Prefix().pacman().run());
    }

    /**
     * A package list days old names files the mirrors have since replaced, and every mirror
     * answers 404 (MATE on pong: libsrtp-2.8.2-0 when the mirrors held 2.8.3-0). An install
     * refreshes the list in the same pacman call, as Termux's own pkg does.
     */
    @Test public void onPacmanAnInstallRefreshesThePackageListFirst() throws Exception {
        String calls = new Prefix().pacman().run("pkg install -y mate");
        assertEquals("pacman -Sy --needed --noconfirm mate\n", calls);
    }

    /** pong's prefix: pacman, with dpkg pulled in by termux-services. apt's -o must not reach pacman. */
    @Test public void aPacmanPrefixWithDpkgInstalledIsStillPacman() throws Exception {
        assertEquals(PACMAN_CALLS, new Prefix().pacman().dpkg().resolver(resolver("pacman")).run());
    }

    /** A stock apt prefix has the resolver too, and an apt user can install the pacman package. */
    @Test public void anAptPrefixWithPacmanInstalledIsStillApt() throws Exception {
        assertEquals(APT_CALLS, new Prefix().dpkg().pacman().resolver(resolver("apt")).run());
    }

    /**
     * Runs {@code body} while a process named pacman runs, as another install's would: a shell
     * started under that name, waiting on its input. Not a renamed copy of sleep: the Rust
     * coreutils (Ubuntu 26.04's) pick the program by that name and exit on "pacman".
     */
    private String whilePacmanRuns(java.util.concurrent.Callable<String> body) throws Exception {
        Process running = new ProcessBuilder("bash", "-c", "exec -a pacman bash -c 'read -r -t 60'").start();
        try {
            // start() can return before the copy is in /proc under its name (a slow CI runner):
            // the script would then see no pacman run and not wait.
            long until = System.currentTimeMillis() + 10_000;
            while (!pacmanRunsHere() && System.currentTimeMillis() < until) Thread.sleep(20);
            assertTrue("the stand-in pacman never showed in /proc", pacmanRunsHere());
            return body.call();
        } finally {
            running.destroyForcibly().waitFor();
        }
    }

    @Test public void pacmanWaitsForTheLockOfAnotherPacmanThatRuns() throws Exception {
        assertEquals("sleep 5\n" + PACMAN_CALLS,
            whilePacmanRuns(() -> new Prefix().pacman().pacmanLock().run()));
    }

    /** A Stop kills pacman and its lock stays: pacman says so at once, no ten-minute wait first. */
    @Test public void aLockNoPacmanHoldsIsNotWaitedOn() throws Exception {
        org.junit.Assume.assumeFalse("a pacman of this machine's runs now",
            new File("/proc").isDirectory() && pacmanRunsHere());
        assertEquals(PACMAN_CALLS, new Prefix().pacman().pacmanLock().run());
    }

    @Test public void aQueryNeverWaits() throws Exception {
        assertEquals("pacman -Qq bash\n", whilePacmanRuns(
            () -> new Prefix().pacman().pacmanLock().run("pacman -Qq bash")));
    }

    @Test public void aptGetWaitsForTheLock() throws Exception {
        String calls = new Prefix().aptGet().run("apt-get install -y xwayland");
        assertEquals("apt-get " + LOCK + " install -y xwayland\n", calls);
    }

    /** Termux's pkg is a bash script under set -e that calls apt itself: its refresh waits too, "command pkg" included. */
    @Test public void aRefreshOfThePackageListsInsidePkgWaitsForAnotherOne() throws Exception {
        assertEquals("pkg install -y mesa\napt update\napt update\napt update\napt install -y mesa\n",
            new Prefix().listsBusy().run("command pkg install -y mesa"));
    }

    private static boolean pacmanRunsHere() throws IOException {
        File[] procs = new File("/proc").listFiles();
        if (procs == null) return false;
        for (File p : procs) {
            File cmdline = new File(p, "cmdline");
            try {
                if (!cmdline.isFile()) continue;
                String first = new String(Files.readAllBytes(cmdline.toPath()), StandardCharsets.UTF_8).split("\0", 2)[0];
                if ("pacman".equals(first.substring(first.lastIndexOf('/') + 1))) return true;
            } catch (IOException ignored) {
                // gone meanwhile
            }
        }
        return false;
    }

    @Test public void theScriptRecordsItsPidFirst() {
        String script = InstallScript.of("/bin/bash", "/p/tmp/it's.pid", "true");
        assertEquals("#!/bin/bash\necho $$ > '/p/tmp/it'\\''s.pid'\n", script.substring(0, script.indexOf("export")));
    }

    @Test public void onlyAHeldLockIsWaitedOnAndThatForAFewTries() throws Exception {
        String broken = new Prefix().dpkgExit(1).run();
        assertEquals("a package that will not configure is tried once",
            1, broken.split("dpkg --configure", -1).length - 1);
        String locked = new Prefix().dpkgExit(2).run();
        assertEquals("a held lock (exit 2) is waited on, ten tries at most",
            10, locked.split("dpkg --configure", -1).length - 1);
    }
}
