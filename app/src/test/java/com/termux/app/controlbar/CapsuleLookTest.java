package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The capsule material's numbers, held to the spec's ranges (control bar refinement, "Capsules"). */
public class CapsuleLookTest {

    @Test public void noSheenWhenItIsDropped() {
        for (CapsuleLook.Role role : CapsuleLook.Role.values()) {
            assertEquals(0, CapsuleLook.sheenAlpha(role, false));
        }
    }

    @Test public void batterySaverAndHighContrastDropTheSheenOnly() {
        assertTrue(CapsuleLook.sheenWanted(false, false, false));
        assertFalse(CapsuleLook.sheenWanted(true, false, false));
        assertFalse(CapsuleLook.sheenWanted(false, true, false));
        assertFalse(CapsuleLook.sheenWanted(false, false, true));
        assertFalse(CapsuleLook.sheenWanted(true, true, true));
    }

    @Test public void theSheenBandIsShortAndNeverPastTheCapsulesMiddle() {
        assertEquals(12f * 2f, CapsuleLook.sheenBandPx(96f, 2f), 0.001f);
        assertEquals(10f, CapsuleLook.sheenBandPx(20f, 2f), 0.001f);
        assertEquals(0f, CapsuleLook.sheenBandPx(0f, 2f), 0.001f);
    }

}
