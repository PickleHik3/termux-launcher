package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.AppEdition;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

public class DesktopPiecesTest {
    @Test
    public void everySetupPackageHasAFileToTest() {
        for (String name : GuiAppsSetup.DESKTOP_TERMUX_PACKAGES) {
            assertTrue(name, DesktopPieces.filesFor(name).length > 0);
        }
    }

    @Test
    public void unknownOrNullPackageHasNoFiles() {
        assertEquals(0, DesktopPieces.filesFor("nope").length);
        assertEquals(0, DesktopPieces.filesFor(null).length);
    }

    @Test
    public void wholeDesktopReportsNothing() {
        assertTrue(DesktopPieces.missing(GuiAppsSetup.DESKTOP_TERMUX_PACKAGES, f -> true).isEmpty());
    }

    @Test
    public void metapackageOnlyReportsEverythingElse() {
        Set<String> present = new HashSet<>(Arrays.asList(DesktopPieces.filesFor("xfce4")));
        java.util.List<String> missing =
            DesktopPieces.missing(GuiAppsSetup.DESKTOP_TERMUX_PACKAGES, present::contains);
        assertEquals(GuiAppsSetup.DESKTOP_TERMUX_PACKAGES.length - 1, missing.size());
        assertTrue(missing.contains("xfdesktop"));
    }

    @Test
    public void anyOneFileIsEnough() {
        String second = DesktopPieces.filesFor("tumbler")[1];
        assertTrue(DesktopPieces.missing(new String[]{"tumbler"}, second::equals).isEmpty());
    }

    @Test
    public void nullListAndUnknownReportNothing() {
        assertTrue(DesktopPieces.missing(null, f -> false).isEmpty());
        assertTrue(DesktopPieces.missing(new String[]{"nope"}, f -> false).isEmpty());
    }

    @Test
    public void installCommandChainsTheRepository() {
        assertEquals("pkg install -y x11-repo && pkg install -y xfdesktop ristretto",
            DesktopPieces.installCommand(Arrays.asList("xfdesktop", "ristretto")));
        assertNull(DesktopPieces.installCommand(Collections.<String>emptyList()));
    }

    private static LinuxAppCatalog.LinuxApp session(ProotDistro.Container container, String exec,
                                                    String names) {
        return new LinuxAppCatalog.LinuxApp(container, "xfce.desktop", "Xfce Session", exec, "", "",
            "", false, true, names);
    }

    @Test
    public void onlyACatalogueDesktopInThePrefixIsChecked() {
        ProotDistro.Container prefix = ProotDistro.Container.PREFIX;
        assertSame(DesktopCatalogue.XFCE, X11LinuxAppRunner.piecesDesktop(
            session(prefix, "startxfce4", "XFCE"), AppEdition.TERMUX));
        // Termux's xfce.desktop: the session by its program alone, or by its DesktopNames alone.
        assertSame(DesktopCatalogue.XFCE, X11LinuxAppRunner.piecesDesktop(
            session(prefix, "xfce4-session", ""), AppEdition.TERMUX));
        assertSame(DesktopCatalogue.XFCE, X11LinuxAppRunner.piecesDesktop(
            session(prefix, "my-start", "XFCE"), AppEdition.TERMUX));
        assertSame(DesktopCatalogue.PLASMA, X11LinuxAppRunner.piecesDesktop(
            session(prefix, "startplasma-x11", "KDE"), AppEdition.TERMUX));
        assertNull(X11LinuxAppRunner.piecesDesktop(
            session(prefix, "startxfce4", "XFCE"), AppEdition.VAJ));
        assertNull(X11LinuxAppRunner.piecesDesktop(
            session(new ProotDistro.Container("debian", new File("/d"), "root", "/root"),
                "startxfce4", "XFCE"), AppEdition.TERMUX));
        assertNull(X11LinuxAppRunner.piecesDesktop(
            session(prefix, "startfoo", "Foo"), AppEdition.TERMUX));
        assertNull(X11LinuxAppRunner.piecesDesktop(new LinuxAppCatalog.LinuxApp(prefix,
            "mousepad.desktop", "Mousepad", "mousepad", "", "", "", false), AppEdition.TERMUX));
    }

    /** What opening a prefix session offers when only the desktop's first piece is there. */
    private static java.util.List<String> offeredOn(String exec, String names, String present) {
        DesktopCatalogue.Desktop desktop = X11LinuxAppRunner.piecesDesktop(
            session(ProotDistro.Container.PREFIX, exec, names), AppEdition.TERMUX);
        return DesktopPieces.missingFromInstalledDesktop(desktop.packages(), present::equals);
    }

    @Test
    public void aPlasmaWithNoFileManagerIsOfferedDolphin() {
        // The plasma metapackage has none, yet Plasma opens every folder in Dolphin.
        assertEquals(Collections.singletonList("dolphin"),
            offeredOn("startplasma-x11", "KDE", "bin/startplasma-x11"));
    }

    @Test
    public void anLxqtWithoutGvfsIsOfferedIt() {
        // Its desktop's Computer and Network icons open computer:/// and network:///, which only
        // gvfs serves: without it they fail with "Operation not supported" (pong, 2026-12-18).
        assertEquals(Collections.singletonList("gvfs"),
            offeredOn("startlxqt", "LXQt", "bin/startlxqt"));
    }

    @Test
    public void noDesktopAtAllIsNotOfferedItsPieces() {
        assertTrue(DesktopPieces.missingFromInstalledDesktop(GuiAppsSetup.DESKTOP_TERMUX_PACKAGES,
            f -> false).isEmpty());
        assertEquals(Collections.singletonList("xfdesktop"),
            DesktopPieces.missingFromInstalledDesktop(GuiAppsSetup.DESKTOP_TERMUX_PACKAGES,
                f -> !f.equals("bin/xfdesktop")));
    }
}
