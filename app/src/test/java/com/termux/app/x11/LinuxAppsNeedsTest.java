package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;
import com.termux.app.wayland.LinuxDisplayBackend;
import com.termux.app.wayland.MesaWaylandOverlay;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

public class LinuxAppsNeedsTest {

    private static final class IS {
        static String thenAddOns(String a, String b) { return com.termux.app.install.InstallScript.thenAddOns(a, b); }
        static String addOnIfInstalled(String a, String b) { return com.termux.app.install.InstallScript.addOnIfInstalled(a, b); }
        static String addOnIfInstalledStrict(String a, String b) { return com.termux.app.install.InstallScript.addOnIfInstalledStrict(a, b); }
    }

    private static final LinuxDisplayBackend WAYLAND = LinuxDisplayBackend.WAYLAND;
    private static final LinuxDisplayBackend X11 = LinuxDisplayBackend.X11;

    private static final List<String> TERMUX_WAYLAND_ADRENO = Arrays.asList("xkeyboard-config", "dbus",
        "xwayland", "openbox", "fcitx5", "fcitx5-gtk3", "fcitx5-qt", "pulseaudio", "mesa",
        "mesa-vulkan-icd-freedreno");

    private static LinuxAppsNeeds.Facts facts(AppEdition edition, LinuxDisplayBackend display,
                                              Collection<String> installed, X11GpuProbe.Profile driver,
                                              MesaWaylandOverlay.State addOn, boolean addOnFits,
                                              boolean soundUsable, boolean soundFits) {
        return new LinuxAppsNeeds.Facts(edition, display, installed, driver,
            installed.contains("mesa-vulkan-icd-freedreno"), addOn, addOnFits, soundUsable, soundFits);
    }

    private static LinuxAppsNeeds.Facts complete() {
        return facts(AppEdition.TERMUX, WAYLAND, TERMUX_WAYLAND_ADRENO, X11GpuProbe.Profile.TURNIP_ZINK,
            MesaWaylandOverlay.State.USE, true, true, true);
    }

    @Test public void theListIsTheDisplaysPiecesThenGraphics() {
        assertEquals(TERMUX_WAYLAND_ADRENO, LinuxAppsNeeds.wanted(AppEdition.TERMUX, WAYLAND, X11GpuProbe.Profile.TURNIP_ZINK));
        List<String> x11 = LinuxAppsNeeds.wanted(AppEdition.TERMUX, X11, null);
        assertFalse("X11 Display has no Xwayland", x11.contains("xwayland"));
        assertFalse("no Turnip while Linux apps draw in software", x11.contains("mesa-vulkan-icd-freedreno"));
        assertTrue(x11.contains("mesa"));
        assertEquals("VAJ: what its repository is known to carry",
            Arrays.asList("xkeyboard-config", "dbus"), LinuxAppsNeeds.wanted(AppEdition.VAJ, WAYLAND, X11GpuProbe.Profile.TURNIP_ZINK));
        assertTrue(LinuxAppsNeeds.wanted(AppEdition.NIX, WAYLAND, X11GpuProbe.Profile.TURNIP_ZINK).isEmpty());
    }

    @Test public void aCompletePrefixMissesNothing() {
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(complete());
        assertTrue(missing.isEmpty());
        assertEquals("", LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
    }

    @Test public void xwaylandIsMissingOnlyForTheWaylandDisplayItIsAskedFor() {
        // An app set to Wayland Display while the global choice is X11: the notice asks for Wayland.
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("xwayland");
        LinuxAppsNeeds.Missing wayland = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.USE, true, true, true));
        assertEquals(Collections.singletonList("xwayland"), wayland.packages);
        LinuxAppsNeeds.Missing x11 = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, X11, installed,
            X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.USE, true, true, true));
        assertFalse(x11.packages.contains("xwayland"));
    }

    @Test public void theKeyboardDataAloneIsOneSmallInstall() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("xkeyboard-config");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.USE, true, true, true));
        assertEquals(Collections.singletonList("xkeyboard-config"), missing.packages);
        assertEquals("pkg install x11-repo && " + upgrade() + " && " + install("xkeyboard-config"),
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
        assertEquals("VAJ has no x11-repo", upgrade() + " && " + install("xkeyboard-config"),
            LinuxAppsNeeds.command(missing, AppEdition.VAJ));
    }

    @Test public void turnipCountsByItsDriverFileAsTheGraphicsPickDoes() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa-vulkan-icd-freedreno");
        LinuxAppsNeeds.Facts withFile = new LinuxAppsNeeds.Facts(AppEdition.TERMUX, WAYLAND, installed, X11GpuProbe.Profile.TURNIP_ZINK,
            true, MesaWaylandOverlay.State.USE, true, true, true);
        assertTrue(LinuxAppsNeeds.missing(withFile).isEmpty());
        LinuxAppsNeeds.Facts without = new LinuxAppsNeeds.Facts(AppEdition.TERMUX, WAYLAND, installed, X11GpuProbe.Profile.TURNIP_ZINK,
            false, MesaWaylandOverlay.State.USE, true, true, true);
        assertEquals(Collections.singletonList("mesa-vulkan-icd-freedreno"), LinuxAppsNeeds.missing(without).packages);
    }

    @Test public void anAddOnIsOfferedOnlyWhenTheStoresCopyFits() {
        LinuxAppsNeeds.Missing behind = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.MISMATCH, true, true, true));
        assertTrue(behind.graphicsAddOn);
        assertEquals(IS.thenAddOns("true", IS.addOnIfInstalledStrict("mesa", "mesa-wayland-egl")),
            LinuxAppsNeeds.command(behind, AppEdition.TERMUX));
        LinuxAppsNeeds.Missing notYet = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.MISMATCH, false, true, true));
        assertTrue("the store has none for this Mesa yet: nothing to offer", notYet.isEmpty());
        LinuxAppsNeeds.Missing x11 = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, X11,
            LinuxAppsNeeds.wanted(AppEdition.TERMUX, X11, X11GpuProbe.Profile.TURNIP_ZINK), X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.MISSING, true,
            true, true));
        assertFalse("the graphics add-on is for Wayland Display", x11.graphicsAddOn);
        LinuxAppsNeeds.Missing sound = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.USE, true, false, true));
        assertEquals(IS.thenAddOns("true", IS.addOnIfInstalled("pulseaudio", "pulse-aaudio-sink")),
            LinuxAppsNeeds.command(sound, AppEdition.TERMUX));
    }

    @Test public void mesaArrivingInTheSameRunBringsItsAddOnAlongWithoutStoppingOnIt() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.NO_MESA, false, true, true));
        assertEquals(IS.thenAddOns("pkg install x11-repo && " + upgrade() + " && " + install("mesa"),
                IS.addOnIfInstalled("mesa", "mesa-wayland-egl")),
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
    }

    @Test public void otherEditionsGetNoAddOns() {
        LinuxAppsNeeds.Missing vaj = LinuxAppsNeeds.missing(facts(AppEdition.VAJ, WAYLAND,
            Arrays.asList("xkeyboard-config", "dbus"), X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.MISSING, true, false, true));
        assertTrue(vaj.isEmpty());
    }

    @Test public void aPhoneThatDrawsInSoftwareLacksNoDriverAndNoAddOn() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa-vulkan-icd-freedreno");
        assertTrue(LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed, null,
            MesaWaylandOverlay.State.MISSING, true, true, true)).isEmpty());
    }

    /** Runs {@code command} with Mesa installed, a tlstore that fails or not, and no add-on installed. */
    private static int runWithMesaInstalled(String command, boolean storeFails) throws Exception {
        java.io.File home = java.nio.file.Files.createTempDirectory("lan").toFile();
        String script = "export HOME='" + home + "'\ndpkg() { return 1; }\npacman() { return 0; }\n"
            + "tlstore() { return " + (storeFails ? 1 : 0) + "; }\n" + command;
        return bash(script);
    }

    @Test public void aFailedStoreInstallFailsInstallWhatsMissingWhenMesaWasAlreadyThere() throws Exception {
        LinuxAppsNeeds.Missing behind = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.MISMATCH, true, true, true));
        String command = LinuxAppsNeeds.command(behind, AppEdition.TERMUX);
        assertEquals(1, runWithMesaInstalled(command, true));
        assertEquals(0, runWithMesaInstalled(command, false));
    }

    @Test public void aFailedStoreInstallStopsNothingWhenMesaArrivesInTheSameRun() throws Exception {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa");
        String command = LinuxAppsNeeds.command(LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            X11GpuProbe.Profile.TURNIP_ZINK, MesaWaylandOverlay.State.NO_MESA, false, true, true)), AppEdition.TERMUX);
        assertEquals(0, runWithMesaInstalled("pkg() { return 0; }\n" + command, true));
    }

    @Test public void theCataloguesVersionFitsTheInstalledRelease() {
        String catalogue = "# tlstore catalog\tserial=1\n"
            + "mesa-wayland-egl\tarchive\t26.3.1+tl.2\tcom.termux\tbinaries:x\n"
            + "pulse-aaudio-sink\tarchive\t17.0+tl.1\tcom.termux\n";
        assertEquals("26.3.1+tl.2", LinuxAppsNeeds.catalogueVersion("mesa-wayland-egl", null, catalogue));
        assertNull(LinuxAppsNeeds.catalogueVersion("mesa", catalogue));
        assertTrue(LinuxAppsNeeds.fits("17.0+tl.1", "17.0-4"));
        assertFalse(LinuxAppsNeeds.fits("17.0+tl.1", "18.0-0"));
        assertFalse(LinuxAppsNeeds.fits(null, "17.0"));
        assertFalse(LinuxAppsNeeds.fits("17.0", null));
    }

    @Test public void theSetupJobRunsTheGraphicsAfterTheSetupAndAFailingGraphicsStepFailsNothing() throws Exception {
        com.termux.app.install.InstallJob job =
            LinuxAppsNeeds.setupJob("true", "hunter22", AppEdition.TERMUX);
        assertEquals(com.termux.app.install.InstallJob.Kind.LINUX_APPS, job.kind);
        assertEquals("hunter22", job.secret);
        // The graphics step's failure leaves the setup's answer.
        assertEquals(0, bash("pkg() { return 1; }\n" + job.command));
        assertFalse("no driver goes on a phone that has not tested it", job.command.contains(X11GpuProbe.TURNIP_PACKAGE));
        // A failed setup ends the run as it did: the packages step does not run after its
        // "Could not install X." line.
        String failed = LinuxAppsNeeds.setupJob("false", null, AppEdition.TERMUX).command;
        assertEquals(1, bash("pkg() { echo ran; exit 7; }\n" + failed));
        // No graphics on other editions: the setup alone, no secret without a password.
        com.termux.app.install.InstallJob vaj = LinuxAppsNeeds.setupJob("true", "", AppEdition.VAJ);
        assertEquals("true", vaj.command);
        assertNull(vaj.secret);
    }

    private static int bash(String script) throws Exception {
        Process process = new ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start();
        process.getInputStream().readAllBytes();
        return process.waitFor();
    }

    private static String upgrade() {
        return com.termux.app.install.InstallScript.carryOnIfFails("pkg upgrade");
    }

    private static String install(String names) {
        return com.termux.app.install.InstallScript.sayWhichIfFails("pkg install " + names, names);
    }
}
