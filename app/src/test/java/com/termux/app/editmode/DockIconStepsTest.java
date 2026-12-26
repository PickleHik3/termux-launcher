package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The Pinned apps item's Icon size slider and Spacing stepper. */
public class DockIconStepsTest {

    /** The slider ends at the last whole step the row holds, and a bigger stored size shows as that end. */
    @Test
    public void iconSizeEndsAtWhatTheRowHolds() {
        assertEquals(114, DockIconSteps.mostSize(115));
        assertEquals("never under today's size", 100, DockIconSteps.mostSize(80));
        assertEquals(120, DockIconSteps.shownSize(150, 120));
        assertEquals(104, DockIconSteps.shownSize(104, 120));
    }

    /** The slider's end means as big as fits, so the icons go on filling the Dock when what fits changes. */
    @Test
    public void theSlidersEndStoresTheMostThereIs() {
        assertEquals(200, DockIconSteps.storedSize(114, 115));
        assertEquals(112, DockIconSteps.storedSize(112, 115));
        assertEquals("shown at the new end", 162, DockIconSteps.shownSize(200, 162));
    }

    @Test
    public void spacingStepsFromAutoThroughTheLeastAndBackToAuto() {
        assertEquals(4, DockIconSteps.stepGap(EditSession.Bar.GAP_AUTO, 1));
        assertEquals(EditSession.Bar.GAP_AUTO, DockIconSteps.stepGap(EditSession.Bar.GAP_AUTO, -1));
        assertEquals(8, DockIconSteps.stepGap(4, 1));
        assertEquals(EditSession.Bar.GAP_AUTO, DockIconSteps.stepGap(4, -1));
        assertEquals(32, DockIconSteps.stepGap(32, 1));
    }
}
