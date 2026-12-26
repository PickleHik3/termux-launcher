package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class DesktopRemoveScriptTest {
    private static final DesktopCatalogue.Desktop XFCE = DesktopCatalogue.XFCE;
    private static final DesktopCatalogue.Desktop LXQT = DesktopCatalogue.LXQT;

    private static Set<String> set(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    private static List<String> plan(DesktopCatalogue.Desktop desktop, List<String> manifest,
                                     Set<String> claimed) {
        return DesktopRemoveScript.packagesToRemove(desktop, manifest, claimed);
    }

    @Test
    public void aSharedPackageIsKept() {
        List<String> out = plan(XFCE, Arrays.asList("xfce4", "ristretto", "mousepad"), set("ristretto"));
        assertEquals(Arrays.asList("xfce4", "mousepad"), out);
    }

    @Test
    public void aStarterAppIsKept() {
        Set<String> claimed = DesktopRemoveScript.claimed(XFCE, d -> null, d -> false,
            GuiAppsSetup.termuxSetupPackages());
        List<String> out = plan(XFCE, Arrays.asList("xfce4", "mousepad", "xfdesktop"), claimed);
        assertEquals(Arrays.asList("xfce4", "xfdesktop"), out);
    }

    @Test
    public void everySetupPackageIsAClaim() {
        Set<String> setup = GuiAppsSetup.termuxSetupPackages();
        for (String name : new String[]{"firefox", "pcmanfm", "mousepad", "xfce4-terminal", "dbus",
            "openbox", "pulseaudio", "xkeyboard-config", "xwayland", "fcitx5"}) {
            assertTrue(name, setup.contains(name));
        }
        // The desktop starter is the desktop itself, not a claim against it.
        assertFalse(setup.contains("xfce4"));
    }

    @Test
    public void anotherInstalledDesktopClaimsItsCataloguePackagesAndItsManifest() {
        Set<String> claimed = DesktopRemoveScript.claimed(XFCE,
            d -> d == LXQT ? Arrays.asList("lxqt", "extra-thing") : null,
            d -> d == LXQT, Collections.emptySet());
        assertTrue(claimed.contains("lxqt"));
        assertTrue(claimed.contains("extra-thing"));
        assertFalse(claimed.contains("xfce4"));
    }

    @Test
    public void aDesktopThatIsNotInstalledClaimsNothing() {
        Set<String> claimed = DesktopRemoveScript.claimed(XFCE,
            d -> Arrays.asList("lxqt"), d -> false, Collections.emptySet());
        assertTrue(claimed.isEmpty());
    }

    @Test
    public void theDesktopItselfNeverClaimsAgainstItself() {
        Set<String> claimed = DesktopRemoveScript.claimed(XFCE,
            d -> d == XFCE ? Arrays.asList("xfce4") : null, d -> true, Collections.emptySet());
        assertFalse(claimed.contains("xfce4"));
    }

    @Test
    public void withoutAManifestTheWholeCatalogueListGoesLikeTheXfceOfBeforeRecords() {
        List<String> out = plan(XFCE, null, set("mousepad", "pavucontrol"));
        List<String> expected = new ArrayList<>(Arrays.asList(XFCE.packages()));
        expected.remove("mousepad");
        expected.remove("pavucontrol");
        assertEquals(expected, out);
    }

    @Test
    public void anEmptyManifestStillTakesTheDesktopItselfAndNothingElse() {
        assertEquals(Arrays.asList("xfce4"), plan(XFCE, Collections.emptyList(), Collections.emptySet()));
    }

    @Test
    public void theDesktopItselfIsTakenEvenWhenTheManifestLacksIt() {
        assertEquals(Arrays.asList("xfce4", "xfdesktop"),
            plan(XFCE, Arrays.asList("xfdesktop"), Collections.emptySet()));
    }

    @Test
    public void aNameTheManifestHoldsTwiceIsListedOnce() {
        assertEquals(Arrays.asList("lxqt"),
            plan(LXQT, Arrays.asList("lxqt", "lxqt"), Collections.emptySet()));
    }

    @Test
    public void manifestTextIsOneNamePerLineBlankLinesIgnored() {
        assertEquals(Arrays.asList("a", "b"), DesktopRemoveScript.parseManifest("a\n\n b \r\n"));
        assertTrue(DesktopRemoveScript.parseManifest("").isEmpty());
    }

    @Test
    public void aPackageNameThatIsNotAPlainNameNeverReachesTheShell() {
        List<String> out = plan(LXQT, Arrays.asList("lxqt", "a;rm -rf ~", "$(x)", "ok-pkg+1.2"),
            Collections.emptySet());
        assertEquals(Arrays.asList("lxqt", "ok-pkg+1.2"), out);
    }

    private static String body(boolean settings, String... pkgs) {
        return DesktopRemoveScript.body(XFCE, Arrays.asList(pkgs), settings);
    }

    @Test
    public void aptRemovesOnlyThePlannedPackagesAndThenWhatNothingNeeds() {
        String text = body(false, "xfce4", "xfdesktop");
        assertTrue(text, text.contains("apt-get remove -y"));
        assertTrue(text, text.contains("apt-get autoremove -y"));
        // A package that would drag an outside package along is skipped, never removed.
        assertTrue(text, text.contains("apt-get -s remove"));
        assertTrue(text, text.contains("xfce4 xfdesktop"));
    }

    @Test
    public void pacmanRemovesWithItsDependenciesOnlyWhenNothingExplicitNeedsThem() {
        String text = body(false, "xfce4", "xfdesktop");
        assertTrue(text, text.contains("pacman -Rs --noconfirm"));
        assertFalse(text, text.contains("-Rns"));
        assertFalse(text, text.contains("-Rdd"));
        assertFalse(text, text.contains("--cascade"));
        assertTrue(text, text.indexOf("if " + com.termux.app.install.PrefixPackageManager.SHELL_PACMAN_TEST + "; then") < text.indexOf("pacman -Rs"));
    }

    @Test
    public void thePlannedPackagesAreInstalledOnesOnly() {
        String text = body(false, "xfce4");
        assertTrue(text, text.contains("dpkg -s"));
        assertTrue(text, text.contains("pacman -Qq"));
    }

    @Test
    public void settingsFoldersGoOnlyWithTheTick() {
        String without = body(false, "xfce4");
        String with = body(true, "xfce4");
        assertFalse(without, without.contains(".config/xfce4"));
        assertFalse(without, without.contains("rm -rf"));
        assertTrue(with, with.contains("rm -rf \"$HOME/.config/xfce4\""));
    }

    @Test
    public void plasmaLooseSettingsFilesGoWithTheTickToo() {
        String text = DesktopRemoveScript.body(DesktopCatalogue.PLASMA, Arrays.asList("plasma"), true);
        assertTrue(text, text.contains("rm -rf \"$HOME/.config/kdeglobals\""));
        assertTrue(text, text.contains("rm -rf \"$HOME/.config/kwinrc\""));
        assertTrue(text, text.contains("rm -rf \"$HOME/.config/plasma-org.kde.plasma.desktop-appletsrc\""));
    }

    @Test
    public void theManifestGoesAfterTheRemovalSucceeded() {
        String text = body(false, "xfce4");
        assertTrue(text, text.indexOf("rm -f \"$MANIFEST\"") > text.indexOf("autoremove"));
        assertTrue(text, text.contains(DesktopCatalogue.MANIFEST_DIR));
        assertTrue(text, text.contains("xfce.manifest"));
    }

    @Test
    public void aRunningDesktopIsStoppedFirst() {
        String text = body(false, "xfce4");
        assertTrue(text, text.contains("kill"));
        assertTrue(text, text.indexOf("kill") < text.indexOf("apt-get"));
    }

    @Test
    public void aFailedStepEndsTheScriptNonZero() {
        assertTrue(body(true, "xfce4").contains("|| exit 1"));
    }

    @Test
    public void noPackagesStillDeletesTheManifest() {
        String text = DesktopRemoveScript.body(LXQT, Collections.emptyList(), false);
        assertFalse(text, text.contains("apt-get remove"));
        assertTrue(text, text.contains("rm -f \"$MANIFEST\""));
    }

    @Test
    public void scriptStartsWithAShebangAndAsksNothing() {
        String text = DesktopRemoveScript.script(LXQT, Arrays.asList("lxqt"), false);
        assertTrue(text.startsWith("#!/bin/bash\n"));
        assertTrue(text, text.contains("DEBIAN_FRONTEND=noninteractive"));
    }

    @Test
    public void aRemovalCountsAsDoneWhenItExitedZeroAndTheDesktopIsGone() {
        assertTrue(DesktopRemoveScript.succeeded(0, false));
        assertFalse(DesktopRemoveScript.succeeded(0, true));
        assertFalse(DesktopRemoveScript.succeeded(1, false));
    }

    /** A desktop's shell names its catalogue desktop beside its pid; a desktop not in it, nothing. */
    @Test
    public void aDesktopsShellNamesItsCatalogueDesktop() {
        LinuxAppCatalog.LinuxApp xfce = new LinuxAppCatalog.LinuxApp(ProotDistro.Container.PREFIX,
            "xfce", "xfce", "startxfce4", "", "", "", false, true, "XFCE");
        LinuxAppCatalog.LinuxApp other = new LinuxAppCatalog.LinuxApp(ProotDistro.Container.PREFIX,
            "fluxbox", "fluxbox", "startfluxbox", "", "", "", false, true, "");
        String line = "export " + X11LinuxAppRunner.SESSION_DESKTOP_VAR + "=xfce\n";
        String script = X11LinuxAppRunner.sessionScript(xfce, ":1", Collections.emptyList(), null);
        assertTrue(script, script.contains(line));
        assertTrue(script.indexOf(line) < script.indexOf("exec startxfce4"));
        assertFalse(X11LinuxAppRunner.sessionScript(other, ":1", Collections.emptyList(), null)
            .contains(X11LinuxAppRunner.SESSION_DESKTOP_VAR));
        LinuxAppCatalog.LinuxApp sway = new LinuxAppCatalog.LinuxApp(ProotDistro.Container.PREFIX,
            "sway", "sway", "sway", "", "", "", false, true, "", true);
        assertTrue(X11LinuxAppRunner.waylandDesktopScript(sway, "/p/tmp/wayland-0", null)
            .contains("export " + X11LinuxAppRunner.SESSION_DESKTOP_VAR + "=sway\n"));
    }

    /**
     * Removing LXQt while XFCE runs leaves XFCE running; removing XFCE stops it. Run for real: a
     * stand-in desktop carries the marker and name a session's shell exports, and the stop block
     * Remove runs reads a pid file of the test's own.
     */
    @Test
    public void removeStopsTheRunningDesktopOnlyWhenItIsTheOneGoing() throws Exception {
        java.io.File pidFile = java.io.File.createTempFile("session", ".pid");
        Process desktop = new ProcessBuilder("sh", "-c", "export "
            + X11LinuxAppRunner.SESSION_MARKER_VAR + "=$$ " + X11LinuxAppRunner.SESSION_DESKTOP_VAR
            + "=xfce; echo $$ > '" + pidFile + "'; exec sleep 60").start();
        try {
            // On a busy machine the shell takes seconds to get here.
            for (int i = 0; i < 750 && !isUp(pidFile); i++) Thread.sleep(20);
            assertTrue("XFCE is up", isUp(pidFile));
            assertTrue(runStop(LXQT, pidFile) == 0);
            assertTrue("XFCE keeps running", desktop.isAlive());
            assertTrue("and its pid file stays", pidFile.length() > 0);
            assertTrue(runStop(XFCE, pidFile) == 0);
            assertTrue("XFCE is stopped", desktop.waitFor(5, java.util.concurrent.TimeUnit.SECONDS));
        } finally {
            desktop.destroyForcibly();
            pidFile.delete();
        }
    }

    /** Whether the stand-in wrote its pid and shows its name where the stop block looks, which is only after its exec. */
    private static boolean isUp(java.io.File pidFile) throws Exception {
        String pid = new String(java.nio.file.Files.readAllBytes(pidFile.toPath())).trim();
        if (pid.isEmpty()) return false;
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc", pid, "environ")))
            .contains(X11LinuxAppRunner.SESSION_DESKTOP_VAR + "=xfce");
    }

    private static int runStop(DesktopCatalogue.Desktop removed, java.io.File pidFile) throws Exception {
        String body = DesktopRemoveScript.body(removed, Collections.emptyList(), false);
        String end = "exit 0\n)\n";
        String stop = body.substring(0, body.indexOf(end) + end.length())
            .replace(X11LinuxAppRunner.SESSION_PID_PATH, pidFile.getPath());
        Process run = new ProcessBuilder("sh", "-c", stop).start();
        assertTrue(run.waitFor(15, java.util.concurrent.TimeUnit.SECONDS));
        return run.exitValue();
    }
}
