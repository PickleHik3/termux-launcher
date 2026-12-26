package com.termux.app.chrome;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class SurfaceDirtyLedgerTest {

    private static final SurfaceDirtyLedger.FrostRect PALETTE =
        SurfaceDirtyLedger.FrostRect.COMMAND_PALETTE;

    private final SurfaceDirtyLedger ledger = new SurfaceDirtyLedger();

    @Test
    public void theKeyboardsCropIsStaleUntilItIsCutAndEveryMarkIsCounted() {
        assertTrue(ledger.isKeyboardStale());
        ledger.keyboardCut();
        assertFalse(ledger.isKeyboardStale());
        long before = ledger.dirtyGeneration();
        ledger.markKeyboardStale();
        ledger.markFrostDirty();
        assertTrue(ledger.isKeyboardStale());
        assertEquals(before + 2, ledger.dirtyGeneration());
    }

    @Test
    public void aFrostsRectIsItsOwnAndCopied() {
        Rect rect = new Rect(0, 0, 100, 40);
        ledger.recordFrostRect(PALETTE, rect);
        assertTrue(ledger.matchesFrostRect(PALETTE, new Rect(0, 0, 100, 40)));
        assertFalse(ledger.matchesFrostRect(SurfaceDirtyLedger.FrostRect.TERMINAL_SHEET, rect));
        rect.offset(0, 40);
        assertFalse("not the caller's rect", ledger.matchesFrostRect(PALETTE, rect));
        ledger.clearFrostRect(PALETTE);
        assertTrue(ledger.matchesFrostRect(PALETTE, new Rect()));
    }
}
