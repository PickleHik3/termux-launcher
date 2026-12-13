package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.R;
import com.termux.app.AppEdition;

import org.junit.Test;

public class GraphicsAddonRowTest {

    private static final MesaWaylandOverlay.State USE = MesaWaylandOverlay.State.USE;
    private static final MesaWaylandOverlay.State MISSING = MesaWaylandOverlay.State.MISSING;
    private static final MesaWaylandOverlay.State MISMATCH = MesaWaylandOverlay.State.MISMATCH;
    private static final MesaWaylandOverlay.State NO_MESA = MesaWaylandOverlay.State.NO_MESA;

    private static GraphicsAddonRow.Row row(MesaWaylandOverlay.State s, boolean listed) {
        return GraphicsAddonRow.of(s, listed, false);
    }

    @Test public void missingOffersTheInstall() {
        GraphicsAddonRow.Row r = row(MISSING, true);
        assertEquals(R.string.settings_gui_apps_addon_install, r.summary);
        assertEquals(GraphicsAddonRow.Action.COPY_INSTALL, r.action);
        assertEquals("tlstore install mesa-wayland-egl", r.command);
    }

    @Test public void mismatchOffersTheUpdate() {
        GraphicsAddonRow.Row r = row(MISMATCH, true);
        assertEquals(R.string.settings_gui_apps_addon_update, r.summary);
        assertEquals("tlstore install mesa-wayland-egl", r.command);
    }

    @Test public void installedOffersNothing() {
        for (boolean listed : new boolean[] {true, false}) {
            GraphicsAddonRow.Row r = row(USE, listed);
            assertEquals(R.string.settings_gui_apps_addon_installed, r.summary);
            assertEquals(GraphicsAddonRow.Action.NONE, r.action);
            assertNull(r.command);
        }
    }

    @Test public void withoutMesaOneCommandInstallsMesaThenTheAddOn() {
        GraphicsAddonRow.Row r = row(NO_MESA, true);
        assertEquals(R.string.settings_gui_apps_addon_install, r.summary);
        assertEquals("pkg install mesa && tlstore install mesa-wayland-egl", r.command);
        GraphicsAddonRow.Row mesaOnly = row(NO_MESA, false);
        assertEquals("an add-on not offered yet still leaves Mesa to install",
            "pkg install mesa", mesaOnly.command);
        assertEquals(R.string.settings_gui_apps_addon_packages, mesaOnly.summary);
    }

    @Test public void anAdrenoPhoneWithoutTurnipGetsItInTheSameCommand() {
        assertEquals("pkg install mesa mesa-vulkan-icd-freedreno && tlstore install mesa-wayland-egl",
            GraphicsAddonRow.of(NO_MESA, true, true).command);
        assertEquals("pkg install mesa-vulkan-icd-freedreno && tlstore install mesa-wayland-egl",
            GraphicsAddonRow.of(MISSING, true, true).command);
        GraphicsAddonRow.Row installed = GraphicsAddonRow.of(USE, true, true);
        assertEquals("an installed add-on still asks for Turnip, as packages",
            R.string.settings_gui_apps_addon_packages, installed.summary);
        assertEquals("pkg install mesa-vulkan-icd-freedreno", installed.command);
        assertEquals(R.string.settings_gui_apps_addon_update,
            GraphicsAddonRow.of(MISMATCH, true, true).summary);
    }

    @Test public void anAddOnNotOfferedYetStillOffersThePackages() {
        for (MesaWaylandOverlay.State s : new MesaWaylandOverlay.State[] {MISSING, MISMATCH}) {
            GraphicsAddonRow.Row r = GraphicsAddonRow.of(s, false, true);
            assertEquals(R.string.settings_gui_apps_addon_packages, r.summary);
            assertEquals("pkg install mesa-vulkan-icd-freedreno", r.command);
        }
        GraphicsAddonRow.Row r = GraphicsAddonRow.of(NO_MESA, false, true);
        assertEquals(R.string.settings_gui_apps_addon_packages, r.summary);
        assertEquals("pkg install mesa mesa-vulkan-icd-freedreno", r.command);
    }

    @Test public void turnipIsMissingOnlyOnAnAdrenoPhoneWithoutItsDriverFile() {
        assertTrue(GraphicsAddonRow.turnipMissing(true, false));
        assertFalse(GraphicsAddonRow.turnipMissing(true, true));
        assertFalse("another GPU never asks for Turnip", GraphicsAddonRow.turnipMissing(false, false));
    }

    @Test public void anUnlistedAddonSaysSoInsteadOfOffering() {
        for (MesaWaylandOverlay.State s : new MesaWaylandOverlay.State[] {MISSING, MISMATCH}) {
            GraphicsAddonRow.Row r = row(s, false);
            assertEquals(R.string.settings_gui_apps_addon_unavailable, r.summary);
            assertEquals(GraphicsAddonRow.Action.NONE, r.action);
        }
    }

    @Test public void showsOnlyForWaylandChosenOnTheStockEdition() {
        assertTrue(GraphicsAddonRow.shows(true, LinuxDisplayBackend.WAYLAND, AppEdition.TERMUX));
        assertFalse(GraphicsAddonRow.shows(false, LinuxDisplayBackend.WAYLAND, AppEdition.TERMUX));
        assertFalse(GraphicsAddonRow.shows(true, LinuxDisplayBackend.X11, AppEdition.TERMUX));
        assertFalse(GraphicsAddonRow.shows(true, LinuxDisplayBackend.WAYLAND, AppEdition.VAJ));
        assertFalse(GraphicsAddonRow.shows(true, LinuxDisplayBackend.WAYLAND, AppEdition.NIX));
    }

    @Test public void listedFindsTheItemInAnyCatalogue() {
        assertTrue(GraphicsAddonRow.listed(null, "a\tmesa-wayland-egl\tb\n"));
        assertFalse(GraphicsAddonRow.listed(null, "a\tfastfetch\n"));
        assertEquals("tlstore install mesa-wayland-egl", GraphicsAddonRow.INSTALL_COMMAND);
    }
}
