package com.termux.app.wayland;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MesaWaylandOverlayTest {

    private static final String LIB = "/p/opt/tl-mesa-wayland/lib";
    private static final String DPKG = "Package: zlib\nVersion: 1.3\n\n"
        + "Package: mesa\nStatus: install ok installed\nVersion: 26.3.1-1\nDepends: x\n\n"
        + "Package: mesa-vulkan-icd-freedreno\nVersion: 9.9\n";

    private static MesaWaylandOverlay.Answer resolve(boolean lib, String ver, String dpkg) {
        return MesaWaylandOverlay.resolve(lib, ver, dpkg, LIB);
    }

    @Test public void matchingVersionsUseTheOverlay() {
        MesaWaylandOverlay.Answer a = resolve(true, "26.3.1-1\n", DPKG);
        assertEquals(MesaWaylandOverlay.State.USE, a.state);
        assertEquals(LIB, a.libDir);
    }

    @Test public void crlfAndSpacesAreTolerated() {
        assertEquals(MesaWaylandOverlay.State.USE,
            resolve(true, " 26.3.1-1 \r\n", DPKG.replace("\n", "\r\n")).state);
    }

    @Test public void aMissingLibraryOrVersionFileIsMissing() {
        assertEquals(MesaWaylandOverlay.State.MISSING, resolve(false, "26.3.1-1", DPKG).state);
        assertEquals(MesaWaylandOverlay.State.MISSING, resolve(true, null, DPKG).state);
        assertEquals(MesaWaylandOverlay.State.MISSING, resolve(true, "\n", DPKG).state);
    }

    @Test public void differingVersionsMismatchAndCarryBoth() {
        MesaWaylandOverlay.Answer a = resolve(true, "26.2.0-1", DPKG);
        assertEquals(MesaWaylandOverlay.State.MISMATCH, a.state);
        assertEquals("26.2.0-1", a.overlayVersion);
        assertEquals("26.3.1-1", a.mesaVersion);
        assertNull(a.libDir);
    }

    @Test public void noInstalledMesaIsItsOwnAnswer() {
        assertEquals(MesaWaylandOverlay.State.NO_MESA, resolve(true, "26.3.1-1", null).state);
        assertEquals(MesaWaylandOverlay.State.NO_MESA, resolve(true, "26.3.1-1", "Package: zlib\nVersion: 1\n").state);
        assertEquals(MesaWaylandOverlay.State.NO_MESA, resolve(true, "26.3.1-1", "garbage").state);
    }

    @Test public void onlyThePackageNamedMesaCounts() {
        assertEquals("26.3.1-1", MesaWaylandOverlay.mesaVersion(DPKG));
        assertNull(MesaWaylandOverlay.mesaVersion("Package: mesa-demos\nVersion: 8\n"));
        assertNull(MesaWaylandOverlay.mesaVersion("Package: mesa\nStatus: x\n"));
    }

    @Test public void packageRevisionAndEpochAreIgnoredButReleaseMustMatch() {
        assertEquals(MesaWaylandOverlay.State.USE, resolve(true, "26.3.1-0", DPKG).state);
        assertEquals(MesaWaylandOverlay.State.USE,
            MesaWaylandOverlay.resolveVersion(true, "26.3.1-0", "1:26.3.1-2", LIB).state);
        assertEquals(MesaWaylandOverlay.State.MISMATCH,
            MesaWaylandOverlay.resolveVersion(true, "26.3.1", "26.3.2", LIB).state);
    }

    @Test public void anAddOnWithItsOwnDriverWorksBesideAnyMesaButNotWithoutOne() {
        MesaWaylandOverlay.Answer a = MesaWaylandOverlay.resolveVersion(true, "26.3.3", true, "26.4.0-1", LIB, null);
        assertEquals(MesaWaylandOverlay.State.USE, a.state);
        assertEquals(LIB, a.libDir);
        assertEquals(MesaWaylandOverlay.State.NO_MESA,
            MesaWaylandOverlay.resolveVersion(true, "26.3.3", true, null, LIB, null).state);
        assertEquals("libgallium-26.3.3.so", MesaWaylandOverlay.driverLibrary("26.3.3-1\n"));
    }

    @Test public void theStoresAddOnFitsAnyMesaOnceItCarriesItsOwnDriver() {
        assertTrue(MesaWaylandOverlay.listedFits("26.3.1+tl.6", "26.3.1-0"));
        assertFalse(MesaWaylandOverlay.listedFits("26.3.1+tl.6", "26.3.3"));
        assertTrue(MesaWaylandOverlay.listedFits("26.3.3+tl.7", "26.3.1-1"));
        assertTrue(MesaWaylandOverlay.listedFits("26.10.0+tl.8", "27.0.0"));
        assertFalse(MesaWaylandOverlay.listedFits("26.3.3+tl.7", null));
        assertFalse(MesaWaylandOverlay.listedFits("next", "26.3.3"));
    }

    @Test public void pacmanDescYieldsTheVersionOnlyForPackageMesa() {
        assertEquals("26.3.1-0", MesaWaylandOverlay.pacmanMesaVersion("%NAME%\nmesa\n\n%VERSION%\n26.3.1-0\n\n%DESC%\nx\n"));
        assertNull(MesaWaylandOverlay.pacmanMesaVersion("%NAME%\nmesa-vulkan-icd-swrast\n\n%VERSION%\n26.3.1-0\n"));
        assertNull(MesaWaylandOverlay.pacmanMesaVersion("%NAME%\nmesa\n"));
        assertNull(MesaWaylandOverlay.pacmanMesaVersion(null));
    }

    @Test public void useAddsTheLibraryDirectoryFirstWithoutDroppingTheShellsValue() {
        MesaWaylandOverlay.Answer use = resolve(true, "26.3.1-1", DPKG);
        List<String> out = LinuxWindowsEnv.withMesaOverlay(Collections.singletonList("A=1"), use);
        assertEquals(Arrays.asList("A=1", "LD_LIBRARY_PATH=" + LIB + "${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"), out);
    }

    @Test public void useBeforeAnExistingLineKeepsItsValue() {
        MesaWaylandOverlay.Answer use = resolve(true, "26.3.1-1", DPKG);
        List<String> out = LinuxWindowsEnv.withMesaOverlay(Arrays.asList("LD_LIBRARY_PATH=/x:/y", "A=1"), use);
        assertEquals(Arrays.asList("LD_LIBRARY_PATH=" + LIB + ":/x:/y", "A=1"), out);
    }

    @Test public void anOverlayWithItsOwnTurnipTakesTheStockTurnipsPlace() {
        String icd = MesaWaylandOverlay.VULKAN_ICD_PATH;
        MesaWaylandOverlay.Answer use = MesaWaylandOverlay.resolveVersion(true, "26.3.1", false, "26.3.1-0", LIB, icd);
        List<String> env = LinuxWindowsEnv.gpuEnv(Collections.emptyList(), "turnip-zink");
        List<String> out = LinuxWindowsEnv.withMesaOverlay(env, use);
        assertTrue(out.contains("VK_DRIVER_FILES=" + icd));
        assertFalse(out.contains("VK_DRIVER_FILES=" + com.termux.app.x11.X11GpuProbe.FREEDRENO_ICD));
        // The sw line stays: a Mesa without the fence patch (a distro's) still needs it, and the
        // patched one ignores it when the display takes fences.
        assertTrue(out.contains("MESA_VK_WSI_DEBUG=sw"));
        // An older item without Turnip leaves the stock one named.
        List<String> old = LinuxWindowsEnv.withMesaOverlay(env, resolve(true, "26.3.1-1", DPKG));
        assertTrue(old.contains("VK_DRIVER_FILES=" + com.termux.app.x11.X11GpuProbe.FREEDRENO_ICD));
        // A line naming another driver is the user's choice and stays.
        List<String> wrapper = LinuxWindowsEnv.withMesaOverlay(
            Collections.singletonList("VK_ICD_FILENAMES=/x/wrapper_icd.aarch64.json"), use);
        assertTrue(wrapper.contains("VK_ICD_FILENAMES=/x/wrapper_icd.aarch64.json"));
    }

    @Test public void otherAnswersLeaveTheEnvironmentAsIs() {
        List<String> env = Collections.singletonList("A=1");
        assertSame(env, LinuxWindowsEnv.withMesaOverlay(env, resolve(false, null, DPKG)));
        assertSame(env, LinuxWindowsEnv.withMesaOverlay(env, resolve(true, "1", DPKG)));
        assertSame(env, LinuxWindowsEnv.withMesaOverlay(env, resolve(true, "26.3.1-1", null)));
    }

    @Test public void aLibraryOnlyAnswerLeavesTheStockTurnipNamed() {
        String icd = MesaWaylandOverlay.VULKAN_ICD_PATH;
        MesaWaylandOverlay.Answer use = MesaWaylandOverlay.resolveVersion(true, "26.3.1", false, "26.3.1-0", LIB, icd);
        List<String> env = Arrays.asList("VK_DRIVER_FILES=" + com.termux.app.x11.X11GpuProbe.FREEDRENO_ICD, "A=1");
        List<String> out = LinuxWindowsEnv.withMesaOverlay(env, use.libraryOnly());
        assertTrue(out.contains("VK_DRIVER_FILES=" + com.termux.app.x11.X11GpuProbe.FREEDRENO_ICD));
        assertTrue(out.contains("LD_LIBRARY_PATH=" + LIB + "${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"));
    }

    /** What an app picked to each way gets on a Wayland window, with the add-on in use. */
    private static String exportsFor(com.termux.app.x11.X11GpuProbe.Profile profile) {
        com.termux.app.x11.X11GpuProbe.Inputs in = new com.termux.app.x11.X11GpuProbe.Inputs();
        in.eglVendor = "mali";
        in.vulkanVendor = "mali";
        in.glRenderer = "Mali-G78 MP14";
        com.termux.app.x11.X11GpuProbe.Recommendation r = com.termux.app.x11.X11GpuProbe.evaluate(in).find(profile);
        assertTrue(profile + " is offered", r != null);
        MesaWaylandOverlay.Answer use = new MesaWaylandOverlay.Answer(MesaWaylandOverlay.State.USE,
            "/overlay/lib", "26.3.1", "26.3.1", "/overlay/share/vulkan/icd.d/freedreno_icd.aarch64.json");
        return com.termux.app.x11.X11LinuxAppRunner.waylandExports(r, "/prefix/tmp/wayland-0", ":1", use);
    }

    @Test public void virglAppsGetTheAddOnsLibrary() {
        for (com.termux.app.x11.X11GpuProbe.Profile p : new com.termux.app.x11.X11GpuProbe.Profile[] {
                com.termux.app.x11.X11GpuProbe.Profile.VIRGL, com.termux.app.x11.X11GpuProbe.Profile.VIRGL_ANGLE}) {
            String exports = exportsFor(p);
            assertTrue(p + ": " + exports, exports.contains("LD_LIBRARY_PATH=/overlay/lib"));
        }
        assertFalse(exportsFor(com.termux.app.x11.X11GpuProbe.Profile.SOFTWARE).contains("/overlay/lib"));
    }
}
