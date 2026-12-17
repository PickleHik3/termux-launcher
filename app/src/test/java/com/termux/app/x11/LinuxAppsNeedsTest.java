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

    private static final LinuxDisplayBackend WAYLAND = LinuxDisplayBackend.WAYLAND;
    private static final LinuxDisplayBackend X11 = LinuxDisplayBackend.X11;

    private static final List<String> TERMUX_WAYLAND_ADRENO = Arrays.asList("xkeyboard-config", "dbus",
        "xwayland", "openbox", "fcitx5", "fcitx5-gtk3", "fcitx5-qt", "pulseaudio", "mesa",
        "mesa-vulkan-icd-freedreno");

    private static LinuxAppsNeeds.Facts facts(AppEdition edition, LinuxDisplayBackend display,
                                              Collection<String> installed, boolean adreno,
                                              MesaWaylandOverlay.State addOn, boolean addOnFits,
                                              boolean soundUsable, boolean soundFits) {
        return new LinuxAppsNeeds.Facts(edition, display, installed, adreno,
            installed.contains("mesa-vulkan-icd-freedreno"), addOn, addOnFits, soundUsable, soundFits);
    }

    private static LinuxAppsNeeds.Facts complete() {
        return facts(AppEdition.TERMUX, WAYLAND, TERMUX_WAYLAND_ADRENO, true,
            MesaWaylandOverlay.State.USE, true, true, true);
    }

    @Test public void theListIsTheDisplaysPiecesThenGraphics() {
        assertEquals(TERMUX_WAYLAND_ADRENO, LinuxAppsNeeds.wanted(AppEdition.TERMUX, WAYLAND, true));
        List<String> x11 = LinuxAppsNeeds.wanted(AppEdition.TERMUX, X11, false);
        assertFalse("X11 Display has no Xwayland", x11.contains("xwayland"));
        assertFalse("no Turnip without an Adreno GPU", x11.contains("mesa-vulkan-icd-freedreno"));
        assertTrue(x11.contains("mesa"));
        assertEquals("VAJ: what its repository is known to carry",
            Arrays.asList("xkeyboard-config", "dbus"), LinuxAppsNeeds.wanted(AppEdition.VAJ, WAYLAND, true));
        assertTrue(LinuxAppsNeeds.wanted(AppEdition.NIX, WAYLAND, true).isEmpty());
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
            true, MesaWaylandOverlay.State.USE, true, true, true));
        assertEquals(Collections.singletonList("xwayland"), wayland.packages);
        LinuxAppsNeeds.Missing x11 = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, X11, installed,
            true, MesaWaylandOverlay.State.USE, true, true, true));
        assertFalse(x11.packages.contains("xwayland"));
    }

    @Test public void theKeyboardDataAloneIsOneSmallInstall() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("xkeyboard-config");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            true, MesaWaylandOverlay.State.USE, true, true, true));
        assertEquals(Collections.singletonList("xkeyboard-config"), missing.packages);
        assertEquals("pkg install x11-repo && " + upgrade() + " && " + install("xkeyboard-config"),
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
        assertEquals("VAJ has no x11-repo", upgrade() + " && " + install("xkeyboard-config"),
            LinuxAppsNeeds.command(missing, AppEdition.VAJ));
    }

    @Test public void turnipCountsByItsDriverFileAsTheGraphicsPickDoes() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa-vulkan-icd-freedreno");
        LinuxAppsNeeds.Facts withFile = new LinuxAppsNeeds.Facts(AppEdition.TERMUX, WAYLAND, installed, true,
            true, MesaWaylandOverlay.State.USE, true, true, true);
        assertTrue(LinuxAppsNeeds.missing(withFile).isEmpty());
        LinuxAppsNeeds.Facts without = new LinuxAppsNeeds.Facts(AppEdition.TERMUX, WAYLAND, installed, true,
            false, MesaWaylandOverlay.State.USE, true, true, true);
        assertEquals(Collections.singletonList("mesa-vulkan-icd-freedreno"), LinuxAppsNeeds.missing(without).packages);
    }

    @Test public void anAddOnIsOfferedOnlyWhenTheStoresCopyFits() {
        LinuxAppsNeeds.Missing behind = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, true, MesaWaylandOverlay.State.MISMATCH, true, true, true));
        assertTrue(behind.graphicsAddOn);
        assertEquals(com.termux.app.install.InstallScript.addOnIfInstalled("mesa", "mesa-wayland-egl"),
            LinuxAppsNeeds.command(behind, AppEdition.TERMUX));
        LinuxAppsNeeds.Missing notYet = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, true, MesaWaylandOverlay.State.MISMATCH, false, true, true));
        assertTrue("the store has none for this Mesa yet: nothing to offer", notYet.isEmpty());
        LinuxAppsNeeds.Missing x11 = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, X11,
            LinuxAppsNeeds.wanted(AppEdition.TERMUX, X11, true), true, MesaWaylandOverlay.State.MISSING, true,
            true, true));
        assertFalse("the graphics add-on is for Wayland Display", x11.graphicsAddOn);
        LinuxAppsNeeds.Missing sound = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, true, MesaWaylandOverlay.State.USE, true, false, true));
        assertEquals(com.termux.app.install.InstallScript.addOnIfInstalled("pulseaudio", "pulse-aaudio-sink"),
            LinuxAppsNeeds.command(sound, AppEdition.TERMUX));
    }

    @Test public void mesaArrivingInTheSameRunBringsItsAddOnAlongWithoutStoppingOnIt() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            true, MesaWaylandOverlay.State.NO_MESA, false, true, true));
        assertEquals(com.termux.app.install.InstallScript.thenAddOns("pkg install x11-repo && " + upgrade() + " && " + install("mesa"),
                com.termux.app.install.InstallScript.addOnIfInstalled("mesa", "mesa-wayland-egl")),
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
    }

    @Test public void otherEditionsGetNoAddOns() {
        LinuxAppsNeeds.Missing vaj = LinuxAppsNeeds.missing(facts(AppEdition.VAJ, WAYLAND,
            Arrays.asList("xkeyboard-config", "dbus"), true, MesaWaylandOverlay.State.MISSING, true, false, true));
        assertTrue(vaj.isEmpty());
    }

    @Test public void setupsGraphicsStepIsMesaTurnipAndTheAddOn() {
        assertEquals("{ pkg install mesa mesa-vulkan-icd-freedreno; "
                + com.termux.app.install.InstallScript.addOnIfInstalled("mesa", "mesa-wayland-egl") + "; }",
            LinuxAppsNeeds.graphicsStep(AppEdition.TERMUX, WAYLAND, true));
        assertEquals("pkg install mesa", LinuxAppsNeeds.graphicsStep(AppEdition.TERMUX, X11, false));
        assertEquals("", LinuxAppsNeeds.graphicsStep(AppEdition.VAJ, WAYLAND, true));
    }

    @Test public void theCataloguesVersionFitsTheInstalledRelease() {
        String catalogue = "# tlstore catalog\tserial=1\n"
            + "mesa-wayland-egl\tarchive\t26.3.1+tl.2\tcom.termux\tbinaries:x\n"
            + "pulse-aaudio-sink\tarchive\t17.0+tl.1\tcom.termux\n";
        assertEquals("26.3.1+tl.2", LinuxAppsNeeds.catalogueVersion("mesa-wayland-egl", null, catalogue));
        assertNull(LinuxAppsNeeds.catalogueVersion("mesa", catalogue));
        assertTrue(LinuxAppsNeeds.fits("26.3.1+tl.2", "26.3.1-0"));
        assertTrue(LinuxAppsNeeds.fits("17.0+tl.1", "17.0-4"));
        assertFalse(LinuxAppsNeeds.fits("26.3.1+tl.2", "26.3.2-0"));
        assertFalse(LinuxAppsNeeds.fits(null, "26.3.1"));
        assertFalse(LinuxAppsNeeds.fits("26.3.1", null));
    }

    @Test public void theSetupJobRunsTheGraphicsAfterTheSetupAndAFailingGraphicsStepFailsNothing() throws Exception {
        com.termux.app.install.InstallJob job =
            LinuxAppsNeeds.setupJob("true", "hunter22", AppEdition.TERMUX, X11, false);
        assertEquals(com.termux.app.install.InstallJob.Kind.LINUX_APPS, job.kind);
        assertEquals("hunter22", job.secret);
        assertTrue(job.command, job.command.contains("{ pkg install mesa || true; }"));
        // The graphics step's failure leaves the setup's answer; the setup's failure stays the answer
        // too, and the graphics step (the store's add-on needs no package manager) still runs.
        assertEquals(0, bash("pkg() { return 1; }\n" + job.command));
        String failed = LinuxAppsNeeds.setupJob("false", null, AppEdition.TERMUX, X11, false).command;
        assertEquals(1, bash("pkg() { return 0; }\n" + failed));
        // No graphics on other editions: the setup alone, no secret without a password.
        com.termux.app.install.InstallJob vaj = LinuxAppsNeeds.setupJob("true", "", AppEdition.VAJ, X11, true);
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
