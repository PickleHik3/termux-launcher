package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.termux.app.tiling.WindowKind;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class TitleBarJoinTest {

    private static final int ROW = 0xFF2B2B2B;
    private static final int TINT = 0x99203040;
    private static final int INK = 0xFFEEEEEE;

    @Test public void aShellWithASolidRowWearsItWithNoFade() {
        assertEquals(ROW, TitleBarJoin.barColour(WindowKind.SHELL, ROW, TINT));
        assertFalse(TitleBarJoin.fades(WindowKind.SHELL, ROW));
    }

    @Test public void aShellWithNoRowIsAsToday() {
        assertEquals(TINT, TitleBarJoin.barColour(WindowKind.SHELL, 0, TINT));
        assertTrue(TitleBarJoin.fades(WindowKind.SHELL, 0));
        assertEquals(INK, TitleBarJoin.ink(WindowKind.SHELL, 0, INK));
    }

    @Test public void aClearRowIsNoRow() {
        assertFalse(TitleBarJoin.hasRow(0x00112233));
        assertEquals(TINT, TitleBarJoin.barColour(WindowKind.SHELL, 0x00112233, TINT));
    }

    @Test public void linuxAndDisplayKeepTheirTintAndEndStraight() {
        for (WindowKind kind : new WindowKind[] {WindowKind.LINUX_APP, WindowKind.DISPLAY}) {
            assertEquals(TINT, TitleBarJoin.barColour(kind, ROW, TINT));
            assertFalse(TitleBarJoin.fades(kind, 0));
            assertFalse(TitleBarJoin.fades(kind, ROW));
            assertEquals(INK, TitleBarJoin.ink(kind, ROW, INK));
        }
    }

    @Test public void anAssistantIsUnchanged() {
        assertEquals(TINT, TitleBarJoin.barColour(WindowKind.ASSISTANT, ROW, TINT));
        assertTrue(TitleBarJoin.fades(WindowKind.ASSISTANT, ROW));
    }

    @Test public void theInkIsLightOnDarkAndDarkOnLight() {
        assertEquals(TitleBarJoin.INK_ON_DARK, TitleBarJoin.ink(WindowKind.SHELL, 0xFF1E1E2E, INK));
        assertEquals(TitleBarJoin.INK_ON_LIGHT, TitleBarJoin.ink(WindowKind.SHELL, 0xFFEFF1F5, INK));
    }
}
