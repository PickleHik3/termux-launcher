package com.termux.app.x11;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DesktopInstallScriptTest {
    private static final DesktopCatalogue.Desktop LXQT = DesktopCatalogue.LXQT;
    private static final DesktopCatalogue.Desktop XFCE = DesktopCatalogue.XFCE;

    private static String body(DesktopCatalogue.Desktop desktop) {
        return DesktopInstallScript.body(desktop);
    }

    @Test
    public void thePackagesAreInstalledOnBothPackageManagers() {
        String text = body(LXQT);
        assertTrue(text, text.contains("apt-get install -y lxqt"));
        assertTrue(text, text.contains("pacman -S --needed --noconfirm lxqt"));
        assertTrue(text, text.contains("pkg install -y x11-repo"));
    }

    @Test
    public void pacmanRefreshesItsDatabaseBeforeInstalling() {
        String text = body(LXQT);
        int refresh = text.indexOf("pacman -Syu --noconfirm");
        assertTrue(text, refresh >= 0);
        assertTrue(text, refresh < text.indexOf("pacman -S --needed"));
        assertTrue(text, text.indexOf("apt-get update") < text.indexOf("apt-get install"));
    }

    @Test
    public void everyPackageOfTheDesktopIsInstalledInOrder() {
        String text = body(XFCE);
        String all = String.join(" ", XFCE.packages());
        assertTrue(text, text.contains("apt-get install -y " + all));
        assertTrue(text, text.contains("pacman -S --needed --noconfirm " + all));
    }

    @Test
    public void theManifestIsWrittenBeforeAnythingIsInstalled() {
        String text = body(LXQT);
        int record = text.indexOf("note lxqt");
        assertTrue(text, record >= 0);
        assertTrue(text, record < text.indexOf("x11-repo"));
        assertTrue(text, record < text.indexOf("apt-get install"));
        assertTrue(text, record < text.indexOf("pacman -S"));
        assertTrue(text, text.contains("DIR=\"$PREFIX/var/lib/termux-launcher/desktops\""));
        assertTrue(text, text.contains("MANIFEST=\"$DIR/lxqt.manifest\""));
    }

    @Test
    public void aPackageIsRecordedOnlyWhenNoneOfItsFilesIsThere() {
        String text = body(LXQT);
        assertTrue(text, text.contains(
            "{ [ -e \"$PREFIX/bin/startlxqt\" ] || [ -e \"$PREFIX/share/xsessions/lxqt.desktop\" ]; } || note lxqt"));
    }

    @Test
    public void aRetryOnlyAddsNamesAndAnEmptyRecordStillExists() {
        String text = body(LXQT);
        assertTrue(text, text.contains("grep -qxF \"$1\" \"$MANIFEST\""));
        assertTrue(text, text.contains(">> \"$MANIFEST\""));
        assertTrue(text, text.contains("touch \"$MANIFEST\""));
        assertFalse(text, text.contains("> \"$MANIFEST\"\n"));
    }

    @Test
    public void aFailedInstallStopsTheScriptWithAFailure() {
        String text = body(LXQT);
        assertTrue(text, text.contains("apt-get install -y lxqt gvfs || { echo \"Could not install lxqt gvfs.\"; exit 1; }"));
        assertTrue(text, text.contains("pacman -S --needed --noconfirm lxqt gvfs || { echo \"Could not install lxqt gvfs.\"; exit 1; }"));
    }

    @Test
    public void mateInstallsItsMetapackageAndRecordsItBySessionFiles() {
        String text = body(DesktopCatalogue.MATE);
        assertTrue(text, text.contains("apt-get install -y mate || { echo \"Could not install mate.\"; exit 1; }"));
        assertTrue(text, text.contains("pacman -S --needed --noconfirm mate || { echo \"Could not install mate.\"; exit 1; }"));
        assertTrue(text, text.contains(
            "{ [ -e \"$PREFIX/bin/mate-session\" ] || [ -e \"$PREFIX/share/xsessions/mate.desktop\" ]; } || note mate"));
        assertTrue(text, text.contains("MANIFEST=\"$DIR/mate.manifest\""));
    }

    @Test
    public void plasmaInstallsItsMetapackageAndRecordsItByX11SessionFiles() {
        String text = body(DesktopCatalogue.PLASMA);
        assertTrue(text, text.contains("apt-get install -y plasma dolphin || { echo \"Could not install plasma dolphin.\"; exit 1; }"));
        assertTrue(text, text.contains("pacman -S --needed --noconfirm plasma dolphin || { echo \"Could not install plasma dolphin.\"; exit 1; }"));
        assertTrue(text, text.contains(
            "{ [ -e \"$PREFIX/bin/startplasma-x11\" ] || [ -e \"$PREFIX/share/xsessions/plasmax11.desktop\" ]; } || note plasma"));
        assertTrue(text, text.contains("MANIFEST=\"$DIR/plasma.manifest\""));
        assertFalse(text, text.contains("wayland"));
    }

    @Test
    public void theScriptRunsUnderBashWithoutQuestions() {
        String text = DesktopInstallScript.script(LXQT);
        assertTrue(text.startsWith("#!/bin/bash\n"));
        assertTrue(text.contains("export DEBIAN_FRONTEND=noninteractive"));
    }

    @Test
    public void manifestPathIsUnderThePrefixStateFolder() {
        assertEquals("var/lib/termux-launcher/desktops/lxqt.manifest",
            DesktopCatalogue.MANIFEST_DIR + "/" + DesktopCatalogue.manifestFileName(LXQT));
    }

    @Test
    public void successNeedsExitZeroAndTheDesktopInPlace() {
        assertTrue(DesktopInstallScript.succeeded(0, true));
        assertFalse(DesktopInstallScript.succeeded(0, false));
        assertFalse(DesktopInstallScript.succeeded(1, true));
        assertFalse(DesktopInstallScript.succeeded(-9, true));
    }

    @Test
    public void swayStarterIsWrittenOnlyWhenNoConfigExists() {
        String text = DesktopInstallScript.body(DesktopCatalogue.SWAY, 2f);
        assertTrue(text, text.contains("CONFIG=\"$HOME/.config/sway/config\""));
        assertTrue(text, text.contains("STOCK=\"$PREFIX/etc/sway/config\""));
        assertTrue(text, text.contains("if [ ! -e \"$CONFIG\" ] && [ ! -L \"$CONFIG\" ]; then"));
        assertTrue(text, text.contains("cat \"$STOCK\""));
        assertTrue(text, text.contains("'output * scale 2'"));
        // After the install, so the stock file is the package's.
        assertTrue(text, text.indexOf("apt-get install") < text.indexOf("CONFIG="));
        assertTrue(text, text.contains("apt-get install -y sway foot"));
    }

    @Test
    public void labwcStarterIsItsAutostartWithAWlrRandrScaleLine() {
        String text = DesktopInstallScript.body(DesktopCatalogue.LABWC, 1.75f);
        assertTrue(text, text.contains("CONFIG=\"$HOME/.config/labwc/autostart\""));
        assertTrue(text, text.contains("--scale 1.75 >/dev/null 2>&1 &"));
        assertTrue(text, text.contains("install -y labwc wlr-randr foot"));
    }

    @Test
    public void scaleLineTakesTheValueWithoutATrailingZero() {
        DesktopCatalogue.Starter sway = DesktopCatalogue.SWAY.starterConfig;
        assertEquals("output * scale 3", sway.scaleLine(3f));
        assertEquals("output * scale 2.5", sway.scaleLine(2.5f));
        assertEquals("output * scale 1", sway.scaleLine(0f));
        assertEquals("output * scale 1", sway.scaleLine(Float.NaN));
    }

    @Test
    public void anX11DesktopGetsNoStarterConfig() {
        assertEquals("", DesktopInstallScript.starterConfig(XFCE, 2f));
        assertFalse(body(LXQT).contains("CONFIG="));
    }
}
