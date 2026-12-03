package com.termux.app.editmode;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.termux.app.chrome.ChromePolicy;
import com.termux.app.place.PlaceLayout.KeyboardForm;

import org.junit.Test;

public class KeyboardCardRulesTest {

    @Test
    public void widthAndFloatingHeightStandOnlyForFloating() {
        for (KeyboardForm form : KeyboardForm.values()) {
            assertEquals(form.toString(), form == KeyboardForm.FLOATING,
                KeyboardCardRules.showsFloatingRows(form));
        }
        assertFalse(KeyboardCardRules.showsFloatingRows(null));
    }

    @Test
    public void splitGapStandsOnlyForSplit() {
        for (KeyboardForm form : KeyboardForm.values()) {
            assertEquals(form.toString(), form == KeyboardForm.SPLIT,
                KeyboardCardRules.showsSplitGap(form));
        }
        assertFalse(KeyboardCardRules.showsSplitGap(null));
    }

    @Test
    public void dockedShowsNeitherExtraRow() {
        assertFalse(KeyboardCardRules.showsFloatingRows(KeyboardForm.DOCKED));
        assertFalse(KeyboardCardRules.showsSplitGap(KeyboardForm.DOCKED));
    }

    @Test
    public void theFormRowOffersDockedFloatingSplit() {
        assertArrayEquals(new KeyboardForm[] {KeyboardForm.DOCKED, KeyboardForm.FLOATING,
            KeyboardForm.SPLIT}, KeyboardCardRules.forms());
        assertArrayEquals(KeyboardCardRules.forms(), KeyboardCardRules.forms(false));
    }

    @Test
    public void underTerlTheFormRowOffersDockedAndFloating() {
        assertArrayEquals(new KeyboardForm[] {KeyboardForm.DOCKED, KeyboardForm.FLOATING},
            KeyboardCardRules.forms(true));
    }

    @Test
    public void underTerlTheKeyboardWearsTheStoredFormExceptSplit() {
        assertEquals(KeyboardForm.DOCKED, KeyboardCardRules.worn(KeyboardForm.DOCKED, true));
        assertEquals(KeyboardForm.FLOATING, KeyboardCardRules.worn(KeyboardForm.FLOATING, true));
        assertEquals(KeyboardForm.DOCKED, KeyboardCardRules.worn(KeyboardForm.SPLIT, true));
        for (KeyboardForm stored : KeyboardForm.values()) {
            assertEquals(stored.toString(), stored, KeyboardCardRules.worn(stored, false));
        }
        assertEquals(KeyboardForm.DOCKED, KeyboardCardRules.worn(null, false));
    }

    @Test
    public void bottomPaddingHoldsZeroToFortyEightDp() {
        assertEquals(0, KeyboardCardRules.bottomPaddingDp(-5));
        assertEquals(0, KeyboardCardRules.bottomPaddingDp(0));
        assertEquals(20, KeyboardCardRules.bottomPaddingDp(20));
        assertEquals(48, KeyboardCardRules.bottomPaddingDp(48));
        assertEquals(48, KeyboardCardRules.bottomPaddingDp(500));
    }

    @Test
    public void bottomPaddingStandsOnTheInsetOnceNotTwice() {
        // The Docked host's own sum: the padding inside the slab plus the kept navigation foot.
        int foot = 48;
        for (int chin : new int[] {0, 16, 48}) {
            int padding = ChromePolicy.keyboardChinBottomPaddingPx(false, 0, chin) + foot;
            assertEquals(chin + foot, padding);
        }
    }

    @Test
    public void everyShapeRowStaysInsideItsStoredRange() {
        assertEquals(35, KeyboardCardRules.widthPercent(0));
        assertEquals(70, KeyboardCardRules.widthPercent(70));
        assertEquals(100, KeyboardCardRules.widthPercent(400));
        assertEquals(60, KeyboardCardRules.floatingHeightPercent(10));
        assertEquals(160, KeyboardCardRules.floatingHeightPercent(900));
        assertEquals(0, KeyboardCardRules.splitGapPercent(-1));
        assertEquals(45, KeyboardCardRules.splitGapPercent(99));
    }

    @Test
    public void theFormIsHomesUnderTerlAndThePagesOwnWithTerlOff() {
        for (com.termux.app.page.PageKind page : com.termux.app.page.PageKind.values()) {
            assertEquals(com.termux.app.page.PageKind.HOME, KeyboardCardRules.formPage(true, page));
            assertEquals(page, KeyboardCardRules.formPage(false, page));
        }
    }
}
