package com.termux.app.store;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** The same launchers and limits as tlstore's own suite (scripts/test.sh, "an item that wants a recent launcher"). */
public final class StoreCatalogueTest {

    private static String row(String name, String version, String options) {
        return name + "\tarchive\t" + version + "\tcom.termux\tbinaries:x\tdigest\t-\t-\t" + options + "\tSummary.\n";
    }

    @Test public void eachLauncherGetsTheBuildItIsNewEnoughFor() {
        String list = "# tlstore catalog\tserial=1\n"
            + row("mesa-wayland-egl", "26.4.0+tl.1", "host=launcher;min-launcher=2.0.0-pre.13")
            + row("mesa-wayland-egl", "26.3.1+tl.4", "host=launcher")
            + row("mesa-wayland-egl-extra", "9", "host=launcher");
        String[] newer = {"2.0.0-pre.13", "2.0.0-pre.13.dns", "2.0.0-pre.14", "2.0.0-rc.1", "2.0.0", "2.0.1",
            "2.1.0-pre.1", "2.0.0-pre.1+dev.08eaf5741", "2.0.0-pre.1+rel.08eaf5741"};
        String[] older = {"1.3.0", "2.0.0-pre.2", "2.0.0-pre.12", "2.0.0-beta.99", "2.0.0-pre.1+hotfix1",
            "1.0.6+dev.08eaf5741"};
        for (String launcher : newer)
            assertEquals(launcher, "26.4.0+tl.1", StoreCatalogue.versionFor(launcher, "mesa-wayland-egl", list));
        for (String launcher : older)
            assertEquals(launcher, "26.3.1+tl.4", StoreCatalogue.versionFor(launcher, "mesa-wayland-egl", list));
    }

    @Test public void anItemForNewerLaunchersOnlyIsNotListedHere() {
        String refreshed = row("mesa-wayland-egl", "26.4.0+tl.1", "min-launcher=2.0.0");
        String shipped = row("mesa-wayland-egl", "26.3.1+tl.4", "-");
        // The refreshed list is the one the store installs from, so the shipped one does not answer for it.
        assertNull(StoreCatalogue.versionFor("2.0.0-pre.12", "mesa-wayland-egl", refreshed, shipped));
        assertEquals("26.3.1+tl.4", StoreCatalogue.versionFor("2.0.0-pre.12", "mesa-wayland-egl", null, shipped));
        assertNull(StoreCatalogue.versionFor("2.0.0-pre.12", "mesa", refreshed, shipped));
    }
}
