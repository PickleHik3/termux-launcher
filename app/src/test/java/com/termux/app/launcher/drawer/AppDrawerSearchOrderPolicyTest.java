package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDrawerSearchOrderPolicyTest {

    @Test
    public void bottomRowWithQueryAnchorsToBottom() {
        assertTrue(AppDrawerSearchOrderPolicy.anchorsToBottom(true, true,
            AppDrawerViewType.VERTICAL));
        assertTrue(AppDrawerSearchOrderPolicy.anchorsToBottom(true, true,
            AppDrawerViewType.CATEGORIES));
    }

    @Test
    public void topRowNoQueryAndPagerKeepTheirOrder() {
        assertFalse(AppDrawerSearchOrderPolicy.anchorsToBottom(false, true,
            AppDrawerViewType.VERTICAL));
        assertFalse(AppDrawerSearchOrderPolicy.anchorsToBottom(true, false,
            AppDrawerViewType.VERTICAL));
        assertFalse(AppDrawerSearchOrderPolicy.anchorsToBottom(true, true,
            AppDrawerViewType.HORIZONTAL));
    }

    @Test
    public void labelSitsOnAShortBlockAndStaysAtTheTopWhenItFills() {
        // list 1000, bottom band 100, 3 rows of 100, band 24, resting top 50: block top 600.
        assertEquals(526, AppDrawerSearchOrderPolicy.labelShiftPx(1000, 100, 300, 24, 50));
        assertEquals(0, AppDrawerSearchOrderPolicy.labelShiftPx(1000, 100, 900, 24, 50));
        assertEquals(0, AppDrawerSearchOrderPolicy.labelShiftPx(1000, 100, 2000, 24, 50));
        assertEquals(0, AppDrawerSearchOrderPolicy.labelShiftPx(1000, 100, 0, 24, 50));
    }

    @Test
    public void upMovesToWeakerRowsOnlyWhenReversed() {
        assertEquals(-1, AppDrawerSearchOrderPolicy.upRowStep(false));
        assertEquals(1, AppDrawerSearchOrderPolicy.upRowStep(true));
    }
}
