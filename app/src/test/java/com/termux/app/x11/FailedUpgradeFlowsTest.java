package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.setup.MesaFirstSetup;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

/**
 * A package upgrade that fails (a repository mid-change) must not stop a flow that can still
 * install what it needs: each flow's own script text, run with package managers that fail the
 * upgrade, goes on to the install, and when that fails says which package.
 */
public class FailedUpgradeFlowsTest {

    private static final class Result {
        int exit;
        String out;
    }

    /** Runs {@code script} with fake pacman, pkg, apt-get and tlstore; {@code failInstall} fails the installs. */
    private static Result run(String script, boolean failInstall) throws Exception {
        File dir = Files.createTempDirectory("fu").toFile();
        String fake = "#!/bin/sh\n"
            + "echo \"$(basename \"$0\") $*\" >> '" + dir + "/calls'\n"
            + "case \"$*\" in\n"
            + "  *Syu*|*upgrade*|*update*) exit 1 ;;\n"
            + "  *install*|*-S*) " + (failInstall ? "exit 1" : "exit 0") + " ;;\n"
            + "esac\nexit 0\n";
        for (String name : new String[] {"pacman", "pkg", "apt-get", "tlstore", "dpkg"}) {
            File f = new File(dir, name);
            Files.write(f.toPath(), fake.getBytes(StandardCharsets.UTF_8));
            f.setExecutable(true);
        }
        File sh = new File(dir, "run.sh");
        Files.write(sh.toPath(), script.getBytes(StandardCharsets.UTF_8));
        ProcessBuilder pb = new ProcessBuilder("bash", sh.getAbsolutePath()).redirectErrorStream(true);
        pb.environment().put("PATH", dir + ":" + System.getenv("PATH"));
        pb.environment().put("PREFIX", dir.getAbsolutePath());
        pb.environment().put("TERMUX_APP_PACKAGE_MANAGER", "pacman");
        Process p = pb.start();
        Result r = new Result();
        r.out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        r.exit = p.waitFor();
        File calls = new File(dir, "calls");
        if (calls.exists()) r.out += "\n" + new String(Files.readAllBytes(calls.toPath()), StandardCharsets.UTF_8);
        return r;
    }

    @Test public void mesaFirstSetupInstallsAfterAFailedUpgrade() throws Exception {
        Result ok = run(MesaFirstSetup.command(), false);
        assertEquals(ok.out, 0, ok.exit);
        assertTrue(ok.out, ok.out.contains("installing what is needed on its own"));
        assertTrue(ok.out, ok.out.contains("pacman -S --noconfirm --needed mesa"));
    }

    @Test public void mesaFirstSetupNamesWhatItCouldNotInstall() throws Exception {
        Result bad = run(MesaFirstSetup.command(), true);
        assertTrue(bad.out, bad.exit != 0);
        assertTrue(bad.out, bad.out.contains("Could not install mesa."));
    }

    @Test public void theSetupsMissingPiecesCommandInstallsAfterAFailedUpgrade() throws Exception {
        LinuxAppsNeeds.Missing missing = new LinuxAppsNeeds.Missing(Arrays.asList("glmark2"), false, false);
        String command = LinuxAppsNeeds.command(missing, com.termux.app.AppEdition.VAJ);
        // The step text speaks pkg; the fake pkg fails an upgrade and takes an install.
        Result ok = run(command, false);
        assertEquals(ok.out, 0, ok.exit);
        assertTrue(ok.out, ok.out.contains("pkg install glmark2"));
        Result bad = run(command, true);
        assertTrue(bad.out, bad.exit != 0 && bad.out.contains("Could not install glmark2"));
    }

    @Test public void theDesktopInstallInstallsAfterAFailedUpgrade() throws Exception {
        String body = DesktopInstallScript.body(DesktopCatalogue.LXQT);
        Result ok = run(body, false);
        assertTrue(ok.out, ok.out.contains("pacman -S --needed --noconfirm lxqt"));
        Result bad = run(body, true);
        assertTrue(bad.out, bad.exit != 0 && bad.out.contains("Could not install lxqt"));
    }

    @Test public void theStoreAddOnsStillInstallWhenThePackagesFail() throws Exception {
        // Everything the package manager is asked to install fails; mesa and pulseaudio count as
        // installed (pacman -Qq answers), and the store step still runs and the run still fails.
        Result bad = run(MesaFirstSetup.command(), true);
        assertTrue(bad.out, bad.out.contains("tlstore install mesa-wayland-egl"));
        assertTrue(bad.out, bad.exit != 0);
        String setup = GuiAppsSetup.command(GuiAppsSetup.Route.X11_REPO, GuiAppsSetup.Distro.DEBIAN,
            GuiAppsSetup.defaultStarters(), com.termux.app.AppEdition.TERMUX, null, null, false,
            com.termux.app.wayland.LinuxDisplayBackend.X11, null);
        Result setupRun = run(setup, true);
        assertTrue(setupRun.out, setupRun.out.contains("tlstore install pulse-aaudio-sink"));
        assertTrue(setupRun.out, setupRun.exit != 0);
    }

    /** Runs the add-on step for pulseaudio with {@code tl_rc} and, optionally, the add-on already in the store's state; says whether tlstore ran. */
    private static boolean addOnRuns(String tlRc, boolean addOnInstalled) throws Exception {
        File home = Files.createTempDirectory("ao").toFile();
        if (addOnInstalled) {
            File state = new File(home, ".local/share/tlstore/installed.tsv");
            state.getParentFile().mkdirs();
            Files.write(state.toPath(), "pulse-aaudio-sink\tbundle\t1.0\n".getBytes(StandardCharsets.UTF_8));
        }
        String script = "export HOME='" + home + "'\ndpkg() { return 1; }\npacman() { return 0; }\n"
            + "tlstore() { echo STORE_RAN; }\n" + tlRc
            + com.termux.app.install.InstallScript.addOnIfInstalled("pulseaudio", "pulse-aaudio-sink") + "\n";
        Process p = new ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        return out.contains("STORE_RAN");
    }

    @Test public void anInstalledAddOnIsNotReplacedAfterItsPackageStepFailed() throws Exception {
        assertTrue("step ok: the store may update it", addOnRuns("tl_rc=0\n", true));
        assertTrue("step failed, add-on missing: tried", addOnRuns("tl_rc=1\n", false));
        assertFalse("step failed, add-on installed: kept as it is", addOnRuns("tl_rc=1\n", true));
    }
}
