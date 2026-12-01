package com.termux.app.tiling;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;

import com.termux.app.terminal.WindowStateMark;

import org.junit.Test;

/** Where and how a window's state badge (#488) stands: the board's sizes, the two marks apart. */
public class WindowMarkLookTest {

    private static final float EPS = 1e-3f;

    @Test
    public void theFramesBadgeStandsInItsTopRightCorner() {
        float[] out = new float[4];
        WindowMarkLook.frameBadge(300f, 0f, 2f, out);
        assertEquals("10 dp in from the right", 300f - 20f, out[2], EPS);
        assertEquals("8 dp down", 16f, out[1], EPS);
        assertEquals("22 dp tall", 44f, out[3] - out[1], EPS);
        assertEquals("a glyph and its padding wide", 2f * (13f + 2f * 7f), out[2] - out[0], EPS);
    }

    @Test
    public void theFramesBadgeStandsBelowABandAlongTheTop() {
        float[] out = new float[4];
        WindowMarkLook.frameBadge(300f, 30f, 1f, out);
        assertEquals(38f, out[1], EPS);
    }

    @Test
    public void aNarrowFrameKeepsItsBadgeInside() {
        float[] out = new float[4];
        WindowMarkLook.frameBadge(20f, 0f, 1f, out);
        assertEquals(0f, out[0], EPS);
    }

    @Test
    public void aTabsBadgeFollowsTheLabelCentredOnTheTab() {
        float[] out = new float[4];
        WindowMarkLook.tabBadge(100f, 36f, 1f, out);
        assertEquals(100f + WindowMarkLook.TAB_GAP_DP, out[0], EPS);
        assertEquals(18f, (out[1] + out[3]) / 2f, EPS);
        assertEquals(WindowMarkLook.tabRoomPx(1f), WindowMarkLook.TAB_GAP_DP + (out[2] - out[0]), EPS);
    }

    @Test
    public void aShortTabShrinksItsBadgeToFit() {
        float[] out = new float[4];
        WindowMarkLook.tabBadge(0f, 16f, 1f, out);
        assertEquals(16f - 2f * WindowMarkLook.TAB_INSET_DP, out[3] - out[1], EPS);
    }

    @Test
    public void theTwoMarksDifferInColourAndOnlyTheyDraw() {
        assertNotEquals(WindowMarkLook.fill(WindowStateMark.ATTENTION), WindowMarkLook.fill(WindowStateMark.FINISHED));
        assertNotEquals(WindowMarkLook.pipColour(WindowStateMark.ATTENTION),
            WindowMarkLook.pipColour(WindowStateMark.FINISHED));
        assertFalse(WindowMarkLook.pipSolid(WindowStateMark.FINISHED));
        assertEquals(true, WindowMarkLook.pipSolid(WindowStateMark.ATTENTION));
        assertFalse(WindowMarkLook.draws(WindowStateMark.NONE));
        assertEquals(true, WindowMarkLook.draws(WindowStateMark.FINISHED));
    }
}
