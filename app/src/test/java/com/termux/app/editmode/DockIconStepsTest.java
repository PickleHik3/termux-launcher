package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The Pinned apps item's Icon size and Spacing steppers. */
public class DockIconStepsTest {

    @Test
    public void iconSizeStepsByTensAndStopsAtWhatTheRowHolds() {
        assertEquals(110, DockIconSteps.stepSize(100, 1, 120));
        assertEquals(120, DockIconSteps.stepSize(110, 1, 120));
        assertEquals(120, DockIconSteps.stepSize(120, 1, 120));
        // A row that holds 115 % stops at the last whole step under it.
        assertEquals(110, DockIconSteps.stepSize(110, 1, 115));
        assertEquals(70, DockIconSteps.stepSize(70, -1, 120));
    }

    @Test
    public void aSizeTheRowNoLongerHoldsShowsAndStepsFromWhatIsDrawn() {
        // 150 % stored, a row that holds 120: the stepper reads 120 and a step down gives 110.
        assertEquals(120, DockIconSteps.shownSize(150, 120));
        assertEquals(110, DockIconSteps.stepSize(150, -1, 120));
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
