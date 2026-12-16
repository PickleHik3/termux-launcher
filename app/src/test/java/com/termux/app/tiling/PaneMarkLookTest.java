package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

import com.termux.app.terminal.WindowStateMark;

import org.junit.Test;

/** Where and how a pane's state badge (#488) stands: the board's sizes, the two marks apart. */
public class PaneMarkLookTest {

    private static final float EPS = 1e-3f;

    @Test
    public void theFramesBadgeStandsInItsTopRightCorner() {
        float[] out = new float[4];
        PaneMarkLook.frameBadge(300f, 0f, 2f, out);
        assertEquals("10 dp in from the right", 300f - 20f, out[2], EPS);
        assertEquals("8 dp down", 16f, out[1], EPS);
        assertEquals("22 dp tall", 44f, out[3] - out[1], EPS);
        assertEquals("a glyph and its padding wide", 2f * (13f + 2f * 7f), out[2] - out[0], EPS);
    }

    @Test
    public void theFramesBadgeStandsBelowABandAlongTheTop() {
        float[] out = new float[4];
        PaneMarkLook.frameBadge(300f, 30f, 1f, out);
        assertEquals(38f, out[1], EPS);
    }

    @Test
    public void aNarrowFrameKeepsItsBadgeInside() {
        float[] out = new float[4];
        PaneMarkLook.frameBadge(20f, 0f, 1f, out);
        assertEquals(0f, out[0], EPS);
    }

    @Test
    public void aTabsBadgeFollowsTheLabelCentredOnTheTab() {
        float[] out = new float[4];
        PaneMarkLook.tabBadge(100f, 36f, 1f, out);
        assertEquals(100f + PaneMarkLook.TAB_GAP_DP, out[0], EPS);
        assertEquals(18f, (out[1] + out[3]) / 2f, EPS);
        assertEquals(PaneMarkLook.tabRoomPx(1f), PaneMarkLook.TAB_GAP_DP + (out[2] - out[0]), EPS);
    }

    @Test
    public void aShortTabShrinksItsBadgeToFit() {
        float[] out = new float[4];
        PaneMarkLook.tabBadge(0f, 16f, 1f, out);
        assertEquals(16f - 2f * PaneMarkLook.TAB_INSET_DP, out[3] - out[1], EPS);
    }

    @Test
    public void aTitleLinesBadgeStandsJustBeforeThePillCentredOnTheLine() {
        float[] out = new float[4];
        PaneMarkLook.lineBadge(200f, 50f, 18f, 1f, out);
        assertEquals(200f - PaneMarkLook.TAB_GAP_DP, out[2], EPS);
        assertEquals(59f, (out[1] + out[3]) / 2f, EPS);
        assertEquals(18f - 2f * PaneMarkLook.TAB_INSET_DP, out[3] - out[1], EPS);
        assertEquals(true, out[0] < out[2]);
    }

    @Test
    public void theTwoMarksDifferInColourAndOnlyTheyDraw() {
        assertNotEquals(PaneMarkLook.fill(WindowStateMark.ATTENTION), PaneMarkLook.fill(WindowStateMark.FINISHED));
        assertNotEquals(PaneMarkLook.pipColour(WindowStateMark.ATTENTION),
            PaneMarkLook.pipColour(WindowStateMark.FINISHED));
        assertFalse(PaneMarkLook.pipSolid(WindowStateMark.FINISHED));
        assertEquals(true, PaneMarkLook.pipSolid(WindowStateMark.ATTENTION));
        assertFalse(PaneMarkLook.draws(WindowStateMark.NONE));
        assertEquals(true, PaneMarkLook.draws(WindowStateMark.FINISHED));
    }
}
