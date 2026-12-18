package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The drawer's chrome for every view type (the Apps / Categories switch is there for Default only)
 * with the search bar at the bottom and on top, the keyboard up and down, a query typed or not,
 * portrait and landscape: the bar is the one capsule inside the sheet, never under the keyboard,
 * with the switch inside it at both places.
 */
public class AppDrawerChromeMatrixTest {

    private static final float DENSITY = 2f;
    private static final int SWITCH_HEIGHT = 80;
    private static final int INSET = 32;
    /** Width x height of the sheet's content: portrait, and landscape (a shorter, wider sheet). */
    private static final int[][] SIZES = {{1080, 2000}, {2000, 900}};

    private static AppDrawerChromeLayout.Result resolve(boolean switchShown, boolean searchAtBottom,
            int width, int height, int keyboardTop, boolean query) {
        return AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(DENSITY, width,
            switchShown, SWITCH_HEIGHT, searchAtBottom, INSET, height, false, false,
            AppDrawerArrangement.capsule(), keyboardTop, 300, query));
    }

    @Test public void searchAtTopIsTheSameCapsuleAtTheSheetsTopWithTheContentUnderIt() {
        int edge = Math.round(AppDrawerCapsuleLayout.EDGE_DP * DENSITY);
        for (int[] size : SIZES) {
            for (boolean switchShown : new boolean[]{true, false}) {
                AppDrawerChromeLayout.Result top = resolve(switchShown, false, size[0], size[1],
                    AppDrawerCapsuleLayout.NO_KEYBOARD, false);
                AppDrawerChromeLayout.Result bottom = resolve(switchShown, true, size[0], size[1],
                    AppDrawerCapsuleLayout.NO_KEYBOARD, false);
                String where = size[0] + "x" + size[1] + " switch=" + switchShown;
                assertNotNull(where, top.capsule);
                // One row: the switch inside the capsule, as at the bottom.
                assertEquals(where, bottom.capsule.control, top.capsule.control);
                assertEquals(where, bottom.searchWidthPx, top.searchWidthPx);
                assertEquals(where, bottom.barLeftPx, top.barLeftPx);
                assertEquals(where, edge, top.barTopPx);
                assertEquals(where, top.barTopPx, top.searchTopPx);
                assertEquals(where, 0, top.searchBottomMarginPx);
                if (switchShown) {
                    assertTrue(where, top.switchTopPx >= top.barTopPx);
                    assertTrue(where, top.switchTopPx + top.switchHeightPx
                        <= top.barTopPx + top.searchHeightPx);
                    assertEquals(where, bottom.switchRightMarginPx, top.switchRightMarginPx);
                }
                // The content starts under the capsule and runs to the sheet's bottom.
                assertTrue(where, top.contentTopPx >= top.barTopPx + top.searchHeightPx);
                assertEquals(where, 0, top.contentBottomPx);
                assertEquals(where, 0, top.foldBandPx);
            }
        }
    }

    @Test public void searchAtBottomIsTheCapsuleWithTheSwitchInsideForDefaultOnly() {
        for (int[] size : SIZES) {
            AppDrawerChromeLayout.Result withSwitch = resolve(true, true, size[0], size[1],
                AppDrawerCapsuleLayout.NO_KEYBOARD, false);
            AppDrawerChromeLayout.Result without = resolve(false, true, size[0], size[1],
                AppDrawerCapsuleLayout.NO_KEYBOARD, false);
            assertNotNull(withSwitch.capsule);
            assertNotNull(without.capsule);
            assertEquals(AppDrawerCapsuleLayout.Control.SWITCH, withSwitch.capsule.control);
            assertEquals(AppDrawerCapsuleLayout.Control.NONE, without.capsule.control);
            // The bar is inside the sheet's floor, and the list's band stands above it.
            for (AppDrawerChromeLayout.Result r : new AppDrawerChromeLayout.Result[]{withSwitch, without}) {
                assertTrue(r.barTopPx + r.searchHeightPx <= size[1]);
                assertTrue(r.barTopPx >= r.contentTopPx);
                assertTrue(r.foldBandPx > 0);
            }
        }
    }

    @Test public void withTheKeyboardUpTheBarIsNeverUnderItAtTheTopOrTheBottom() {
        for (int[] size : SIZES) {
            int keyboardTop = size[1] * 55 / 100;
            for (boolean switchShown : new boolean[]{true, false}) {
                for (boolean searchAtBottom : new boolean[]{true, false}) {
                    AppDrawerChromeLayout.Result r = resolve(switchShown, searchAtBottom, size[0],
                        size[1], keyboardTop, false);
                    String where = size[0] + "x" + size[1] + " bottom=" + searchAtBottom
                        + " switch=" + switchShown;
                    assertTrue(where, r.barTopPx + r.searchHeightPx <= keyboardTop);
                    assertTrue(where, r.barTopPx >= 0);
                    if (searchAtBottom) {
                        // The list ends above the capsule, which rides on the keyboard.
                        assertTrue(where, size[1] - r.contentBottomPx <= r.barTopPx);
                        assertEquals(where, keyboardTop - r.barTopPx - r.searchHeightPx,
                            (int) (AppDrawerCapsuleLayout.EDGE_DP * DENSITY));
                    } else {
                        // On top the capsule stays put and the list ends at the keyboard.
                        assertEquals(where, size[1] - keyboardTop, r.contentBottomPx);
                    }
                }
            }
        }
    }

    @Test public void aQueryPutsTheClearButtonWhereTheSwitchStoodAtTheBottomAndOnTop() {
        for (boolean searchAtBottom : new boolean[]{true, false}) {
            AppDrawerChromeLayout.Result r = resolve(true, searchAtBottom, 1080, 2000,
                AppDrawerCapsuleLayout.NO_KEYBOARD, true);
            assertEquals(AppDrawerCapsuleLayout.Control.CLEAR, r.capsule.control);
        }
    }
}
