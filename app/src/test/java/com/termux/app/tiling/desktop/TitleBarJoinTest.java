package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.PaneKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class TitleBarJoinTest {

    private static final int ROW = 0xFF2B2B2B;
    private static final int TINT = 0x99203040;
    private static final int INK = 0xFFEEEEEE;

    @Test public void aShellWithASolidRowWearsItWithNoFade() {
        assertEquals(ROW, TitleBarJoin.barColour(PaneKind.SHELL, ROW, TINT));
        assertFalse(TitleBarJoin.fades(PaneKind.SHELL, ROW));
    }

    @Test public void aShellWithNoRowIsAsToday() {
        assertEquals(TINT, TitleBarJoin.barColour(PaneKind.SHELL, 0, TINT));
        assertTrue(TitleBarJoin.fades(PaneKind.SHELL, 0));
        assertEquals(INK, TitleBarJoin.ink(PaneKind.SHELL, 0, INK));
    }

    @Test public void aClearRowIsNoRow() {
        assertFalse(TitleBarJoin.hasRow(0x00112233));
        assertEquals(TINT, TitleBarJoin.barColour(PaneKind.SHELL, 0x00112233, TINT));
    }

    @Test public void aLinuxWindowWithASolidRowWearsItAsAShellDoes() {
        assertTrue(TitleBarJoin.wearsRow(PaneKind.LINUX_APP, ROW));
        assertEquals(ROW, TitleBarJoin.barColour(PaneKind.LINUX_APP, ROW, TINT));
        assertFalse(TitleBarJoin.fades(PaneKind.LINUX_APP, ROW));
        assertEquals(TitleBarJoin.ink(PaneKind.SHELL, ROW, INK), TitleBarJoin.ink(PaneKind.LINUX_APP, ROW, INK));
        assertEquals(TitleBarJoin.INK_ON_DARK, TitleBarJoin.ink(PaneKind.LINUX_APP, 0xFF1E1E2E, INK));
        assertEquals(TitleBarJoin.INK_ON_LIGHT, TitleBarJoin.ink(PaneKind.LINUX_APP, 0xFFEFF1F5, INK));
    }

    @Test public void aLinuxWindowWithNoRowKeepsItsTintAndEndsStraight() {
        assertEquals(TINT, TitleBarJoin.barColour(PaneKind.LINUX_APP, 0, TINT));
        assertFalse(TitleBarJoin.fades(PaneKind.LINUX_APP, 0));
        assertEquals(INK, TitleBarJoin.ink(PaneKind.LINUX_APP, 0, INK));
    }

    @Test public void aDisplayNeverWearsARowAndAlwaysEndsStraight() {
        assertFalse(TitleBarJoin.readsRow(PaneKind.DISPLAY));
        assertEquals(TINT, TitleBarJoin.barColour(PaneKind.DISPLAY, ROW, TINT));
        assertFalse(TitleBarJoin.fades(PaneKind.DISPLAY, 0));
        assertFalse(TitleBarJoin.fades(PaneKind.DISPLAY, ROW));
        assertEquals(INK, TitleBarJoin.ink(PaneKind.DISPLAY, ROW, INK));
    }

    @Test public void onlyAShellAndALinuxWindowReadARow() {
        assertTrue(TitleBarJoin.readsRow(PaneKind.SHELL));
        assertTrue(TitleBarJoin.readsRow(PaneKind.LINUX_APP));
        assertFalse(TitleBarJoin.readsRow(PaneKind.ASSISTANT));
    }

    @Test public void anAssistantIsUnchanged() {
        assertEquals(TINT, TitleBarJoin.barColour(PaneKind.ASSISTANT, ROW, TINT));
        assertTrue(TitleBarJoin.fades(PaneKind.ASSISTANT, ROW));
    }

    @Test public void theInkIsLightOnDarkAndDarkOnLight() {
        assertEquals(TitleBarJoin.INK_ON_DARK, TitleBarJoin.ink(PaneKind.SHELL, 0xFF1E1E2E, INK));
        assertEquals(TitleBarJoin.INK_ON_LIGHT, TitleBarJoin.ink(PaneKind.SHELL, 0xFFEFF1F5, INK));
    }

    @Test public void aWornLinuxRowIsDrawnAtTheBodysOpacity() {
        assertEquals("whole at 100", ROW, TitleBarJoin.barColour(PaneKind.LINUX_APP, ROW, TINT, 100));
        int half = TitleBarJoin.barColour(PaneKind.LINUX_APP, ROW, TINT, 50);
        assertEquals(Math.round(255 * 0.5f), half >>> 24);
        assertEquals("the colour itself is the row's", ROW & 0xFFFFFF, half & 0xFFFFFF);
    }

    @Test public void aShellRowStaysOpaqueAtAnyOpacity() {
        assertEquals(ROW, TitleBarJoin.barColour(PaneKind.SHELL, ROW, TINT, 50));
        assertEquals("no row: the tint, whatever the opacity", TINT, TitleBarJoin.barColour(PaneKind.LINUX_APP, 0, TINT, 50));
    }
}
