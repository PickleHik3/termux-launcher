package com.termux.app.launcher.widget;

import static com.termux.app.launcher.widget.HomeUninstallPolicy.Decision.KEEP;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.Decision.REMOVE;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.Event.CHANGED;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.Event.REMOVED;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.Event.STARTUP;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.Event.UNAVAILABLE;
import static com.termux.app.launcher.widget.HomeUninstallPolicy.decide;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Remove or keep greyed: only an uninstall nothing follows takes the icon off Home. */
public class HomeUninstallPolicyTest {
    @Test public void aRealUninstallRemoves() {
        assertEquals(REMOVE, decide(REMOVED, false, true, false, false, false));
    }

    @Test public void anUpdateKeeps() {
        assertEquals(KEEP, decide(REMOVED, true, true, false, false, false));
    }

    @Test public void aRemovalThatKeepsTheDataKeeps() {
        assertEquals(KEEP, decide(REMOVED, false, false, false, false, false));
    }

    @Test public void anArchivedAppKeeps() {
        assertEquals(KEEP, decide(REMOVED, false, true, true, false, false));
        assertEquals(KEEP, decide(STARTUP, false, true, true, false, false));
    }

    @Test public void anAppStillInstalledKeeps() {
        assertEquals(KEEP, decide(REMOVED, false, true, false, true, false));
        assertEquals(KEEP, decide(STARTUP, false, true, false, true, false));
    }

    @Test public void anAppOnUnmountedStorageKeeps() {
        assertEquals(KEEP, decide(REMOVED, false, true, false, false, true));
        assertEquals(KEEP, decide(STARTUP, false, true, false, false, true));
    }

    @Test public void changedAndUnavailableAlwaysKeep() {
        assertEquals(KEEP, decide(CHANGED, false, true, false, false, false));
        assertEquals(KEEP, decide(UNAVAILABLE, false, true, false, false, false));
    }

    @Test public void aPackageGoneAtStartupRemoves() {
        assertEquals(REMOVE, decide(STARTUP, false, true, false, false, false));
    }
}
