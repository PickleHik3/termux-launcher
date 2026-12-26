package com.termux.app.sound;

import static org.junit.Assert.assertEquals;

import com.termux.app.AppEdition;
import com.termux.app.sound.SoundAddOn.Step;

import org.junit.Test;

public class SoundAddOnTest {

    private static final String LISTED = "17.0+tl.1";

    private static Step next(boolean had, boolean present, String installed, boolean busy,
                             boolean online, boolean resting) {
        return SoundAddOn.next(AppEdition.TERMUX, had, present, installed, LISTED, busy, online, resting);
    }

    @Test public void aServerInstalledWithPkgGetsTheFix() {
        assertEquals(Step.INSTALL, next(false, false, "17.0-4", false, true, false));
    }

    @Test public void oneTheUserRemovedStaysRemoved() {
        assertEquals(Step.NOTHING, next(true, false, "17.0-4", false, true, false));
    }

    @Test public void oneLeftBehindByAServerUpgradeIsBroughtUpToIt() {
        assertEquals(Step.INSTALL, next(true, true, "17.0-4", false, true, false));
    }

    @Test public void nothingIsDownloadedThatTheServerCouldNotLoad() {
        assertEquals(Step.NOTHING, next(false, false, "18.0-1", false, true, false));
        assertEquals(Step.NOTHING, SoundAddOn.next(AppEdition.TERMUX, false, false, "17.0-4", null, false, true, false));
        assertEquals("built for com.termux only", Step.NOTHING,
            SoundAddOn.next(AppEdition.VAJ, false, false, "17.0-4", LISTED, false, true, false));
    }

    @Test public void anInstallUnderWayIsWaitedFor() {
        assertEquals("the package manager has not recorded the server yet", Step.SOON,
            next(false, false, null, false, true, false));
        assertEquals("the launcher's own install may bring it", Step.SOON,
            next(false, false, "17.0-4", true, true, false));
    }

    @Test public void offlineOrAfterAFailureItWaitsForTheNextNeed() {
        assertEquals(Step.LATER, next(false, false, "17.0-4", false, false, false));
        assertEquals(Step.LATER, next(false, false, "17.0-4", false, true, true));
    }
}
