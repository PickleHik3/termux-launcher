package com.termux.app.install;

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

    @Test public void theKeyboardDataAloneIsOneSmallInstall() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("xkeyboard-config");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            true, MesaWaylandOverlay.State.USE, true, true, true));
        assertEquals(Collections.singletonList("xkeyboard-config"), missing.packages);
        assertEquals("pkg install x11-repo && pkg install xkeyboard-config",
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
        assertEquals("VAJ has no x11-repo", "pkg install xkeyboard-config",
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
        assertEquals("tlstore install mesa-wayland-egl", LinuxAppsNeeds.command(behind, AppEdition.TERMUX));
        LinuxAppsNeeds.Missing notYet = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, true, MesaWaylandOverlay.State.MISMATCH, false, true, true));
        assertTrue("the store has none for this Mesa yet: nothing to offer", notYet.isEmpty());
        LinuxAppsNeeds.Missing x11 = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, X11,
            LinuxAppsNeeds.wanted(AppEdition.TERMUX, X11, true), true, MesaWaylandOverlay.State.MISSING, true,
            true, true));
        assertFalse("the graphics add-on is for Wayland Display", x11.graphicsAddOn);
        LinuxAppsNeeds.Missing sound = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND,
            TERMUX_WAYLAND_ADRENO, true, MesaWaylandOverlay.State.USE, true, false, true));
        assertEquals("{ tlstore install pulse-aaudio-sink || true; }", LinuxAppsNeeds.command(sound, AppEdition.TERMUX));
    }

    @Test public void mesaArrivingInTheSameRunBringsItsAddOnAlongWithoutStoppingOnIt() {
        List<String> installed = new ArrayList<>(TERMUX_WAYLAND_ADRENO);
        installed.remove("mesa");
        LinuxAppsNeeds.Missing missing = LinuxAppsNeeds.missing(facts(AppEdition.TERMUX, WAYLAND, installed,
            true, MesaWaylandOverlay.State.NO_MESA, false, true, true));
        assertEquals("pkg install x11-repo && pkg install mesa && { tlstore install mesa-wayland-egl || true; }",
            LinuxAppsNeeds.command(missing, AppEdition.TERMUX));
    }

    @Test public void otherEditionsGetNoAddOns() {
        LinuxAppsNeeds.Missing vaj = LinuxAppsNeeds.missing(facts(AppEdition.VAJ, WAYLAND,
            Arrays.asList("xkeyboard-config", "dbus"), true, MesaWaylandOverlay.State.MISSING, true, false, true));
        assertTrue(vaj.isEmpty());
    }

    @Test public void setupsGraphicsStepIsMesaTurnipAndTheAddOn() {
        assertEquals("pkg install mesa mesa-vulkan-icd-freedreno && { tlstore install mesa-wayland-egl || true; }",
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
}
