package com.termux.app.install;

import static org.junit.Assert.assertEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The prelude's {@code pkg}, run by a real bash against stand-in package managers that print their arguments. */
public class InstallScriptTest {

    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String COMMAND =
        "pkg install -y x11-repo && pkg install -y xwayland openbox && pkg update && pkg upgrade -y && pkg list-installed";

    private String run(boolean pacman) throws Exception {
        return run(pacman, 0);
    }

    /** As above, with the stand-in dpkg exiting {@code dpkgExit}. */
    private String run(boolean pacman, int dpkgExit) throws Exception {
        return run(pacman, dpkgExit, false);
    }

    /**
     * As above; {@code pongLike} makes it a pacman prefix as Termux's pacman bootstrap is on a
     * phone: dpkg installed too (termux-services depends on it), pacman named by Termux's own
     * resolver, and {@code pkg} and {@code pacman} that behave as the real ones do with options.
     */
    private String run(boolean pacman, int dpkgExit, boolean pongLike) throws Exception {
        File root = tmp.newFolder();
        File bin = new File(root, "bin");
        File prefix = new File(root, "prefix");
        bin.mkdirs();
        prefix.mkdirs();
        File log = new File(root, "calls");
        String record = "#!/bin/sh\necho \"${0##*/} $*\" >> '" + log + "'\n";
        // sleep stands in too: the dpkg wait needs it, and the test need not wait.
        String[] tools = pongLike ? new String[] {"pkg", "pacman", "dpkg", "sleep"}
            : pacman ? new String[] {"pkg", "pacman", "sleep"} : new String[] {"pkg", "dpkg", "sleep"};
        for (String tool : tools) {
            File f = new File(bin, tool);
            String body = tool.equals("sleep") ? "#!/bin/sh\n"
                : tool.equals("dpkg") ? record + "exit " + dpkgExit + "\n"
                // Termux's pkg on pacman: its package manager from the resolver, options passed on.
                : pongLike && tool.equals("pkg") ? record
                    + ". \"$PREFIX/bin/termux-setup-package-manager\" || exit 1\n"
                    + "[ \"$TERMUX_APP_PACKAGE_MANAGER\" = pacman ] && [ \"$1\" = install ] && { shift; exec pacman -Sy --needed \"$@\"; }\ntrue\n"
                // pacman refuses apt's -o as the real one does.
                : pongLike && tool.equals("pacman") ? record
                    + "for a in \"$@\"; do [ \"$a\" = -o ] && { echo \"error: invalid option '-o'\" >&2; exit 1; }; done\ntrue\n"
                : record;
            Files.write(f.toPath(), body.getBytes(StandardCharsets.UTF_8));
            f.setExecutable(true);
        }
        if (pacman) {
            new File(prefix, "etc").mkdirs();
            new File(prefix, "etc/pacman.conf").createNewFile();
        }
        if (pongLike) {
            // Termux's resolver, as the pacman bootstrap builds it: the app's variable, else pacman.
            File resolver = new File(prefix, "bin/termux-setup-package-manager");
            resolver.getParentFile().mkdirs();
            Files.write(resolver.toPath(), ("if [ -z \"${TERMUX_APP_PACKAGE_MANAGER-}\" ]; then"
                + " TERMUX_APP_PACKAGE_MANAGER=pacman; fi\nexport TERMUX_APP_PACKAGE_MANAGER\n")
                .getBytes(StandardCharsets.UTF_8));
        }
        File script = new File(root, "run.sh");
        String bash = new File("/usr/bin/bash").canExecute() ? "/usr/bin/bash" : "/bin/bash";
        Files.write(script.toPath(), InstallScript.of(bash, new File(root, "pid").getPath(), COMMAND)
            .getBytes(StandardCharsets.UTF_8));
        ProcessBuilder builder = new ProcessBuilder(bash, script.getPath()).redirectErrorStream(true);
        builder.environment().put("PATH", bin.getPath());
        builder.environment().put("PREFIX", prefix.getPath());
        Process p = builder.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(out, 0, p.waitFor());
        return log.exists() ? new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8) : "";
    }

    @Test public void onAptPkgAnswersYesAndAHalfDoneDpkgIsFinishedFirst() throws Exception {
        assertEquals(String.join("\n",
            "dpkg --configure -a --force-confdef --force-confold",
            "pkg install -y -o Dpkg::Options::=--force-confnew -y x11-repo",
            "pkg install -y -o Dpkg::Options::=--force-confnew -y xwayland openbox",
            "pkg update",
            "pkg upgrade -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold",
            "pkg list-installed", ""), run(false));
    }

    @Test public void onPacmanPkgIsPacmanWithoutTheRepoNamesOrQuestions() throws Exception {
        assertEquals(String.join("\n",
            "pacman -S --needed --noconfirm xwayland openbox",
            "pacman -Syu --noconfirm",
            "pacman -Syu --noconfirm",
            "pkg list-installed", ""), run(true));
    }

    /** pong's prefix: pacman, with dpkg pulled in by termux-services. apt's -o must not reach pacman. */
    @Test public void aPacmanPrefixWithDpkgInstalledIsStillPacman() throws Exception {
        assertEquals(String.join("\n",
            "pacman -S --needed --noconfirm xwayland openbox",
            "pacman -Syu --noconfirm",
            "pacman -Syu --noconfirm",
            "pkg list-installed", ""), run(true, 0, true));
    }

    @Test public void theScriptRecordsItsPidFirst() {
        String script = InstallScript.of("/bin/bash", "/p/tmp/it's.pid", "true");
        assertEquals("#!/bin/bash\necho $$ > '/p/tmp/it'\\''s.pid'\n", script.substring(0, script.indexOf("export")));
    }

    @Test public void onlyAHeldLockIsWaitedOnAndThatForAFewTries() throws Exception {
        String broken = run(false, 1);
        assertEquals("a package that will not configure is tried once",
            1, broken.split("dpkg --configure", -1).length - 1);
        String locked = run(false, 2);
        assertEquals("a held lock (exit 2) is waited on, ten tries at most",
            10, locked.split("dpkg --configure", -1).length - 1);
    }
}
