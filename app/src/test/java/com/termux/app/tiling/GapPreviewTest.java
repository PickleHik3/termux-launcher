package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.Arrays;

/** A gap drag worked out once (review of terl-window-ops): which windows the gap moves, how, and how far. */
public class GapPreviewTest {

    private static final ScrollingLayoutPolicy.Viewport PORTRAIT =
        new ScrollingLayoutPolicy.Viewport(1000f, 2000f, 20f, false);

    private static int indexOf(GapPreview plan, long id) {
        for (int i = 0; i < plan.count(); i++) if (plan.ids[i] == id) return i;
        return -1;
    }

    private static ScrollingLayoutPolicy.State halves(int count) {
        ScrollingLayoutPolicy.State s = ScrollingLayoutPolicy.State.EMPTY;
        for (int id = 1; id <= count; id++) {
            s = ScrollingLayoutPolicy.open(s, PORTRAIT, id);
            s = ScrollingLayoutPolicy.setWidthPreset(s, PORTRAIT, id, 0.5f);
        }
        return s;
    }

    @Test
    public void aColumnGapMovesItsColumnsEdgeAndEverythingRightOfItOnly() {
        ScrollingLayoutPolicy.Layout layout = ScrollingLayoutPolicy.layout(halves(3), PORTRAIT);
        GapPreview plan = GapPreview.columnGap(layout, 1, 230f, 1000f);
        assertTrue(plan.sideways);
        assertEquals("the column left of the dragged one is not in the plan", -1, indexOf(plan, 1));
        int dragged = indexOf(plan, 2);
        int right = indexOf(plan, 3);
        assertEquals(490f - 100f, plan.widthAt(dragged, -100f), 0.01f);
        assertEquals(510f, plan.leftAt(dragged, -100f), 0.01f);
        assertEquals(1020f - 100f, plan.leftAt(right, -100f), 0.01f);
        assertEquals(490f, plan.widthAt(right, -100f), 0.01f);
        assertEquals("the gap's middle follows", 1010f - 100f, plan.centreAt(-100f), 0.01f);
        assertEquals("never under the minimum", 230f - 490f, plan.delta(-5000f, 0f), 0.01f);
        assertEquals("never over full", 1000f - 490f, plan.delta(5000f, 0f), 0.01f);
        assertEquals("a column gap takes only the sideways travel", -40f, plan.delta(-40f, 300f), 0.01f);
    }

    @Test
    public void aStackGapGrowsTheTopAndMovesAndShrinksTheBottom() {
        ScrollingLayoutPolicy.State s = halves(2);
        s = ScrollingLayoutPolicy.stackInto(s, PORTRAIT, 2, ScrollingLayoutPolicy.LEFT);
        GapPreview plan = GapPreview.stackGap(ScrollingLayoutPolicy.layout(s, PORTRAIT), 0, 396f);
        assertFalse(plan.sideways);
        int top = indexOf(plan, 1);
        int bottom = indexOf(plan, 2);
        assertEquals(990f + 50f, plan.heightAt(top, 50f), 0.01f);
        assertEquals(1010f + 50f, plan.topAt(bottom, 50f), 0.01f);
        assertEquals(990f - 50f, plan.heightAt(bottom, 50f), 0.01f);
        assertEquals(990f - 396f, plan.delta(0f, 5000f), 0.01f);
    }

}
