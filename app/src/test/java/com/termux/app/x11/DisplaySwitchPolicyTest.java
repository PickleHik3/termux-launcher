package com.termux.app.x11;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;

/** The display needs Set up Linux apps whenever it lacks anything, set-up run before or not. */
public class DisplaySwitchPolicyTest {

    private static LinuxAppsNeeds.Missing missing(boolean addOn, String... packages) {
        return new LinuxAppsNeeds.Missing(java.util.Arrays.asList(packages), addOn, false);
    }

    @Test
    public void aMissingPackageOrAddOnNeedsSetUp() {
        assertTrue(DisplaySwitchPolicy.needsSetup(true, missing(false, "xwayland")));
        assertTrue(DisplaySwitchPolicy.needsSetup(true, missing(true)));
    }

    @Test
    public void nothingMissingOrNoAnswerOrNoGuideNeedsNone() {
        assertFalse(DisplaySwitchPolicy.needsSetup(true, new LinuxAppsNeeds.Missing(Collections.emptyList(), false, false)));
        assertFalse(DisplaySwitchPolicy.needsSetup(true, null));
        assertFalse(DisplaySwitchPolicy.needsSetup(false, missing(true, "xwayland")));
    }
}
