package com.termux.app.launcher.az;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The A–Z strip's Show modes and glass switch (editor-redesign §4). */
public class AzShowModeTest {

    @Test
    public void anUnknownOrMissingValueIsShown() {
        assertEquals(AzShowMode.SHOWN, AzShowMode.parse(null));
        assertEquals(AzShowMode.SHOWN, AzShowMode.parse("minimised"));
        assertEquals(AzShowMode.FAINT, AzShowMode.parse("faint"));
        assertEquals(AzShowMode.PULL_TAB, AzShowMode.parse("pull_tab"));
        assertEquals(AzShowMode.SHOWN, AzShowMode.of(null));
        assertFalse(AzShowMode.glassOf(null));
    }

    @Test
    public void onlyThePullTabFreesTheBand() {
        assertTrue(AzShowMode.SHOWN.claimsBand());
        assertTrue(AzShowMode.FAINT.claimsBand());
        assertFalse(AzShowMode.PULL_TAB.claimsBand());
    }

    @Test
    public void faintRestsAtAboutAThirdAndComesUpForTheScrub() {
        assertEquals(0.3f, AzShowMode.FAINT.restingAlpha(), 0f);
        assertEquals(1f, AzShowMode.FAINT.lettersAlpha(true), 0f);
        assertEquals(0.3f, AzShowMode.FAINT.lettersAlpha(false), 0f);
        assertEquals(1f, AzShowMode.SHOWN.lettersAlpha(false), 0f);
        assertEquals("the tab's letters are only out while held", 1f,
            AzShowMode.PULL_TAB.restingAlpha(), 0f);
    }
}
