package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.Windows;
import com.termux.app.tiling.desktop.PanePill;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class MinimisedPillsTest {

    private static final float D = 2f;

    @Test
    public void homeShowsItsMinimisedFloatsAsPills() {
        assertTrue(MinimisedPills.shownFor(ControlBarFront.home(2, 0)));
    }

    @Test
    public void theAiPageShowsNoPills() {
        // Review: the AI page's input stands on the Dock where the pills would, over Floats out of sight.
        assertFalse(MinimisedPills.shownFor(ControlBarFront.home(2, 0, true, true)));
        assertTrue("a Home page beside the AI page still shows them",
            MinimisedPills.shownFor(ControlBarFront.home(2, 0, true, false)));
    }

    @Test
    public void aWorkspaceShowsNoPillsWithOrWithoutWindows() {
        ControlBarFront marks = ControlBarFront.workspace(1, PaneKind.SHELL,
            Collections.singletonList(new ControlBarFront.Pane(1, PaneKind.SHELL, null, true)), 1);
        assertFalse(MinimisedPills.shownFor(marks));
        Windows.Shape one = new Windows.Shape(new long[] {2}, new float[] {0f, 0f, 1f, 1f}, 0.5f);
        assertFalse("the Dock's windows reach them", MinimisedPills.shownFor(marks.withWindows(Arrays.asList(one))));
    }

    @Test
    public void slotsStandCentredAndTheirPillsInTheirMiddle() {
        float width = 400f;
        float slot = MinimisedPills.SLOT_DP * D;
        assertEquals((width - 3 * slot) / 2f, MinimisedPills.slotLeft(0, 3, width, D), 1e-3f);
        float[] pill = new float[4];
        MinimisedPills.pill(1, 3, width, 56f, D, pill);
        assertEquals(width / 2f, (pill[0] + pill[2]) / 2f, 1e-3f);
        assertEquals(PanePill.WIDTH_DP * D, pill[2] - pill[0], 1e-3f);
        assertEquals(PanePill.HEIGHT_DP * D, pill[3] - pill[1], 1e-3f);
        assertEquals(28f, (pill[1] + pill[3]) / 2f, 1e-3f);
    }

    @Test
    public void aTouchFindsItsSlotAndNothingBesideTheRow() {
        float width = 400f;
        float left = MinimisedPills.slotLeft(0, 2, width, D);
        float slot = MinimisedPills.SLOT_DP * D;
        assertEquals(0, MinimisedPills.slotAt(left + 1f, 2, width, D));
        assertEquals(1, MinimisedPills.slotAt(left + slot + 1f, 2, width, D));
        assertEquals(-1, MinimisedPills.slotAt(left - 1f, 2, width, D));
        assertEquals(-1, MinimisedPills.slotAt(left + 2 * slot, 2, width, D));
        assertEquals(-1, MinimisedPills.slotAt(width / 2f, 0, width, D));
    }

    @Test
    public void onlyThePillsThatFitTheRowShow() {
        assertEquals(2, MinimisedPills.fitting(5, 2.5f * MinimisedPills.SLOT_DP * D, D));
        assertEquals(1, MinimisedPills.fitting(1, 400f, D));
    }

    @Test
    public void theBandStandsClearOfTheDockAndOfTheFoldedTabs() {
        assertEquals(100f + MinimisedPills.LIFT_DP * D, MinimisedPills.bottomAbovePx(100f, 0, D), 1e-3f);
        assertEquals(140f + MinimisedPills.LIFT_DP * D, MinimisedPills.bottomAbovePx(100f, 40, D), 1e-3f);
    }
}
