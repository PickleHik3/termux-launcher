package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppDrawerChromeLayoutTest {

    private static AppDrawerChromeLayout.Result resolve(float density, int width, boolean shown,
                                                        int switchHeight) {
        return resolve(density, width, shown, switchHeight, false, 0);
    }

    private static AppDrawerChromeLayout.Result resolve(float density, int width, boolean shown,
                                                        int switchHeight, boolean bottom,
                                                        int inset) {
        return AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(density, width, shown,
            switchHeight, bottom, inset));
    }

    /** Without the switch: the numbers the drawer had before it (12dp, 46dp, 10dp, 16dp). */
    @Test public void withoutTheSwitchEveryNumberIsToday() {
        for (float d : new float[] {1f, 1.5f, 2.625f, 2.75f, 3.5f}) {
            AppDrawerChromeLayout.Result r = resolve(d, 1080, false, 120);
            int top = Math.round(12f * d);
            int height = Math.round(46f * d);
            assertEquals(top, r.searchTopPx);
            assertEquals(height, r.searchHeightPx);
            assertEquals(top + height + Math.round(10f * d), r.contentTopPx);
            assertEquals(Math.round(12f * d), r.sideMarginPx);
            assertEquals(0, r.switchTopPx);
            assertEquals(0, r.switchHeightPx);
        }
    }

    @Test public void theSwitchTakesTheTopMarginAndPushesSearchAndContentDown() {
        float d = 2.625f;
        int switchHeight = Math.round(40f * d);
        AppDrawerChromeLayout.Result off = resolve(d, 1080, false, switchHeight);
        AppDrawerChromeLayout.Result on = resolve(d, 1080, true, switchHeight);
        assertEquals(off.searchTopPx, on.switchTopPx);
        assertEquals(on.switchTopPx + switchHeight + Math.round(8f * d), on.searchTopPx);
        // The content keeps its place relative to the search bar.
        assertEquals(off.contentTopPx - off.searchTopPx, on.contentTopPx - on.searchTopPx);
        assertEquals(on.searchTopPx - off.searchTopPx, on.contentTopPx - off.contentTopPx);
        assertTrue(on.contentTopPx > off.contentTopPx);
    }

    @Test public void maxWidthIsBetweenTheSideMargins() {
        AppDrawerChromeLayout.Result r = resolve(2f, 1000, true, 80);
        assertEquals(1000 - 2 * 24, r.switchMaxWidthPx);
        assertEquals(0, resolve(2f, 0, true, 80).switchMaxWidthPx);
    }

    @Test public void aPhoneBarIsACentredCapsuleNotEdgeToEdge() {
        // 360dp phone: 336dp between the margins, 78% of it.
        AppDrawerChromeLayout.Result r = resolve(3f, 360 * 3, false, 0);
        assertEquals(Math.round(336 * 3 * 0.78f), r.searchWidthPx);
        assertTrue(r.searchWidthPx < (360 - 24) * 3);
        assertEquals(0, (360 * 3 - r.searchWidthPx) % 2);
    }

    @Test public void aNarrowPaneKeepsTheMinimumWhileTheMarginsAllow() {
        // 250dp between the margins: 78% would be 195dp, the floor is 220dp.
        assertEquals(220 * 2, resolve(2f, (250 + 24) * 2, false, 0).searchWidthPx);
        // Narrower than the floor: the bar takes what the margins leave.
        assertEquals(200 * 2, resolve(2f, (200 + 24) * 2, false, 0).searchWidthPx);
    }

    @Test public void theBottomBarHasTheSameWidthAsTheTopOne() {
        for (int w : new int[] {280, 360, 411, 600, 900}) {
            assertEquals(resolve(2.75f, Math.round(w * 2.75f), true, 110).searchWidthPx,
                resolve(2.75f, Math.round(w * 2.75f), true, 110, true, 300).searchWidthPx);
        }
    }

    @Test public void wideScreenBarStopsAtMaxWidth() {
        AppDrawerChromeLayout.Result r = resolve(2f, 600 * 2, false, 0);
        assertEquals(360 * 2, r.searchWidthPx);
        // Centred: the same room on both sides.
        assertEquals(0, (1200 - r.searchWidthPx) % 2);
        assertEquals(1200 - 2 * 24, r.switchMaxWidthPx);
    }

    @Test public void topPlacementIgnoresTheInsetForTheBarAndKeepsToday() {
        for (float d : new float[] {1f, 2.625f, 3.5f}) {
            for (boolean shown : new boolean[] {false, true}) {
                AppDrawerChromeLayout.Result base = resolve(d, 1080, shown, 100);
                AppDrawerChromeLayout.Result up = resolve(d, 1080, shown, 100, false, 300);
                assertEquals(base.searchTopPx, up.searchTopPx);
                assertEquals(base.contentTopPx, up.contentTopPx);
                assertEquals(0, up.contentBottomPx);
                assertEquals(0, up.searchBottomMarginPx);
                assertEquals(300, up.innerBottomInsetPx);
            }
        }
    }

    @Test public void bottomBarSitsAboveTheInsetAndTheContentEndsAboveIt() {
        float d = 2.625f;
        int gap = Math.round(10f * d);
        int height = Math.round(46f * d);
        for (int inset : new int[] {0, 48, 400}) {
            AppDrawerChromeLayout.Result r = resolve(d, 1080, false, 0, true, inset);
            assertEquals(inset, r.searchBottomMarginPx);
            assertEquals(0, r.searchTopPx);
            assertEquals(inset + height + gap, r.contentBottomPx);
            assertEquals(0, r.innerBottomInsetPx);
            assertEquals(Math.round(12f * d), r.contentTopPx);
        }
    }

    @Test public void bottomWithTheSwitchKeepsTheSwitchOnTop() {
        float d = 2f;
        int switchHeight = Math.round(40f * d);
        AppDrawerChromeLayout.Result r = resolve(d, 1080, true, switchHeight, true, 100);
        assertEquals(Math.round(12f * d), r.switchTopPx);
        assertEquals(r.switchTopPx + switchHeight + Math.round(8f * d), r.contentTopPx);
        assertEquals(100, r.searchBottomMarginPx);
        AppDrawerChromeLayout.Result topBar = resolve(d, 1080, true, switchHeight);
        assertEquals(topBar.switchTopPx, r.switchTopPx);
    }

    @Test public void bottomBarWidthRuleIsTheSameAsOnTop() {
        assertEquals(resolve(2f, 1200, false, 0).searchWidthPx,
            resolve(2f, 1200, false, 0, true, 50).searchWidthPx);
    }

    private static AppDrawerChromeLayout.Result fold(boolean bottom, int inset, boolean atLeft,
                                                     boolean collapsed) {
        return AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(2f, 1080, false, 0,
            bottom, inset, 2000, atLeft, collapsed));
    }

    @Test public void theButtonKeepsTheBarsMarginsAndItsHeightAsDiameter() {
        AppDrawerChromeLayout.Result left = fold(false, 40, true, false);
        AppDrawerChromeLayout.Result right = fold(false, 40, false, false);
        int size = Math.round(46f * 2f);
        int side = Math.round(12f * 2f);
        assertEquals(size, left.buttonSizePx);
        assertEquals(side, left.buttonLeftPx);
        assertEquals(1080 - side - size, right.buttonLeftPx);
        // Bar on top: the larger of the inset and the side margin above the card's bottom.
        assertEquals(2000 - Math.max(40, side) - size, left.buttonTopPx);
        assertEquals(2000 - side - size, fold(false, 0, true, false).buttonTopPx);
        // Bar at the bottom: the bar's own margin.
        assertEquals(2000 - 40 - size, fold(true, 40, true, false).buttonTopPx);
    }

    @Test public void theBarsRestRectIsWhereItIsLaidOut() {
        AppDrawerChromeLayout.Result top = fold(false, 40, true, false);
        assertEquals((1080 - top.searchWidthPx) / 2, top.barLeftPx);
        assertEquals(top.searchTopPx, top.barTopPx);
        AppDrawerChromeLayout.Result bottom = fold(true, 40, true, false);
        assertEquals(2000 - 40 - bottom.searchHeightPx, bottom.barTopPx);
    }

    @Test public void morphEndsAreTheFullBarAndTheCircleInBothCorners() {
        for (boolean atLeft : new boolean[] {true, false}) {
            for (boolean bottom : new boolean[] {true, false}) {
                AppDrawerChromeLayout.Result r = fold(bottom, 40, atLeft, false);
                AppDrawerChromeLayout.Morph m = new AppDrawerChromeLayout.Morph();
                AppDrawerChromeLayout.morph(r, 0f, m);
                assertEquals(0f, m.translationX, 0f);
                assertEquals(0f, m.translationY, 0f);
                assertEquals(0f, m.drawnLeft, 0f);
                assertEquals(r.searchWidthPx, m.drawnRight, 0f);
                AppDrawerChromeLayout.morph(r, 1f, m);
                float left = r.barLeftPx + m.translationX + m.drawnLeft;
                float right = r.barLeftPx + m.translationX + m.drawnRight;
                float top = r.barTopPx + m.translationY;
                assertEquals(r.buttonLeftPx, left, 0.001f);
                assertEquals(r.buttonLeftPx + r.buttonSizePx, right, 0.001f);
                assertEquals(r.buttonTopPx, top, 0.001f);
                assertEquals(r.buttonSizePx, right - left, 0.001f);
            }
        }
    }

    @Test public void morphIsMonotoneAndClamped() {
        AppDrawerChromeLayout.Result r = fold(false, 40, true, false);
        AppDrawerChromeLayout.Morph a = new AppDrawerChromeLayout.Morph();
        AppDrawerChromeLayout.Morph b = new AppDrawerChromeLayout.Morph();
        AppDrawerChromeLayout.morph(r, 0.3f, a);
        AppDrawerChromeLayout.morph(r, 0.6f, b);
        assertTrue(b.drawnRight < a.drawnRight);
        assertTrue(b.translationY > a.translationY);
        AppDrawerChromeLayout.morph(r, 2f, a);
        AppDrawerChromeLayout.morph(r, 1f, b);
        assertEquals(b.drawnRight, a.drawnRight, 0f);
    }

    @Test public void pagesKeepTheirBandWhateverTheFold() {
        // No floor, and the pages' inset never follows the fold: the button overlays a page.
        for (boolean bottom : new boolean[] {false, true}) {
            assertEquals(fold(bottom, 40, true, false).restInsetPx,
                fold(bottom, 40, true, true).restInsetPx);
        }
        assertEquals(40, fold(false, 40, true, true).restInsetPx);
    }

    @Test public void aBarAtTheBottomHoldsABandTheListEndsAbove() {
        AppDrawerChromeLayout.Result r = fold(true, 40, true, false);
        int band = 40 + Math.round(46f * 2f) + Math.round(10f * 2f);
        // Today's unfolded rect: the content ends the band above the card's edge.
        assertEquals(band, r.contentBottomPx);
        // The list is laid out to the edge with the band as end padding; the capsule floats over it.
        assertEquals(band, r.foldBandPx);
        // End padding equals the button's clearance: the bar's own margin + diameter + gap.
        assertEquals(40 + r.buttonSizePx + Math.round(10f * 2f), r.foldBandPx);
        // The fold state does not change the answer: nothing is re-laid by it.
        assertEquals(band, fold(true, 40, true, true).foldBandPx);
    }

    @Test public void aBarOnTopHoldsNoBottomBand() {
        assertEquals(0, fold(false, 40, true, false).foldBandPx);
        assertEquals(0, fold(false, 40, true, true).foldBandPx);
    }

    @Test public void theListsTopBandIsWhereTheContentStartsWhateverTheFold() {
        // The list spans the card and rests its first row at contentTopPx: the capsule floats.
        assertEquals(fold(false, 40, true, false).contentTopPx,
            fold(false, 40, true, true).contentTopPx);
    }

    @Test public void aFoldedTopBarLeavesTheListRoomForTheButton() {
        AppDrawerChromeLayout.Result open = fold(false, 40, true, false);
        AppDrawerChromeLayout.Result folded = fold(false, 40, true, true);
        assertEquals(40, open.innerBottomInsetPx);
        assertTrue(folded.innerBottomInsetPx
            >= Math.round(12f * 2f) + folded.buttonSizePx + Math.round(10f * 2f));
        // The top band and the content's top never move with the fold.
        assertEquals(open.contentTopPx, folded.contentTopPx);
        // A bar at the bottom has its band already; nothing changes.
        assertEquals(fold(true, 40, true, false).innerBottomInsetPx,
            fold(true, 40, true, true).innerBottomInsetPx);
        assertEquals(fold(true, 40, true, false).contentBottomPx,
            fold(true, 40, true, true).contentBottomPx);
    }

    private static AppDrawerChromeLayout.Result sheet(boolean switchDown, boolean bottom) {
        return AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(2f, 1080, true,
            100, bottom, 40, 2000, false, false, switchDown));
    }

    /**
     * Terl's sheet: one capsule (56dp, 12dp from the sheet's edges) holds the search and the
     * switch, which stands inside it at its right end; the list ends 12dp above the capsule.
     */
    @Test public void theSheetsSwitchStandsInsideTheOneCapsule() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 2000, false, false,
                true, AppDrawerCapsuleLayout.NO_KEYBOARD, 300, false));
        assertTrue(r.capsule != null);
        assertEquals(112, r.searchHeightPx);
        assertEquals(1080 - 2 * 24, r.searchWidthPx);
        assertEquals("12dp from the sheet's bottom, whatever the old inset", 24,
            r.searchBottomMarginPx);
        assertEquals(24, r.barLeftPx);
        assertEquals(2000 - 24 - 112, r.barTopPx);
        assertEquals("the switch is 44dp tall", 88, r.switchHeightPx);
        assertEquals("centred in the capsule", 24 + 12, r.switchBottomMarginPx);
        assertEquals("6dp in from the capsule's right end", 24 + 12, r.switchRightMarginPx);
        assertEquals(Math.round(12f * 2f), r.contentTopPx);
        assertEquals(24 + 112 + 24, r.contentBottomPx);
        assertEquals(r.contentBottomPx, r.foldBandPx);
        assertEquals(300, r.capsule.controlRightPx - r.capsule.controlLeftPx);
        assertEquals(r.capsule.trailingReservePx(), 12 + 300 + 12);
    }

    /** The grid gains the old switch row: the band under it is smaller than the stack was. */
    @Test public void theSheetsBandIsSmallerThanTheStackedControls() {
        AppDrawerChromeLayout.Result stacked = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 32, 2000, false, false,
                false));
        AppDrawerChromeLayout.Result capsule = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 32, 2000, false, false,
                true));
        // The stack: inset, 46dp bar, 10dp, plus 40dp switch and 8dp above the bar.
        int oldBand = 32 + 92 + 20 + 80 + 16;
        assertTrue(capsule.contentBottomPx < oldBand);
        assertTrue(capsule.contentBottomPx <= stacked.contentBottomPx + 80);
    }

    /** A query puts the round clear button where the switch stood. */
    @Test public void aQueryPutsTheClearButtonInTheCapsule() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 2000, false, false,
                true, AppDrawerCapsuleLayout.NO_KEYBOARD, 300, true));
        assertEquals(AppDrawerCapsuleLayout.Control.CLEAR, r.capsule.control);
        assertEquals(88, r.capsule.controlRightPx - r.capsule.controlLeftPx);
    }

    /** Keyboard up: the capsule rides 12dp above the keyboard's top and the list ends above it. */
    @Test public void theSheetsCapsuleRidesTheKeyboardsTop() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 2000, false, false,
                true, 1200, 300, false));
        assertEquals(2000 - 1200 + 24, r.searchBottomMarginPx);
        assertEquals(1200 - 24 - 112, r.barTopPx);
        assertTrue(2000 - r.contentBottomPx < r.barTopPx);
    }

    /** Before the first layout the height is unknown: margins from the bottom are already right. */
    @Test public void theSheetsMarginsHoldBeforeTheFirstLayout() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 0, false, false,
                true, 500, 300, false));
        assertEquals(24, r.searchBottomMarginPx);
        assertEquals(24 + 112 + 24, r.contentBottomPx);
        assertEquals(0, r.barTopPx);
    }

    /** Without the bar at the bottom the switch stays at the top, as before. */
    @Test public void theSwitchStaysOnTopWithTheBarOnTop() {
        AppDrawerChromeLayout.Result r = sheet(true, false);
        assertEquals(Math.round(12f * 2f), r.switchTopPx);
        assertEquals(0, r.switchBottomMarginPx);
        AppDrawerChromeLayout.Result plain = sheet(false, true);
        assertEquals(0, plain.switchBottomMarginPx);
    }

    /**
     * Terl's capsule floats over its list as the bar at the bottom does, so rows show through its
     * glass: the list runs to the sheet's bottom and keeps the band as end padding, so its last
     * row rests above the capsule. (Round 3 had it end above the capsule; the developer asked for
     * true glass on 12-01.)
     */
    @Test public void terlsCapsuleFloatsOverItsList() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(
            2f, 1080, true, 100, true, 900, 2000, false, false, true));
        assertFalse(r.listClearsBand);
        assertEquals("to the sheet's bottom", 0, r.listBottomMarginPx);
        assertEquals("the band: the capsule, its edge and the gap above it",
            r.contentBottomPx, r.foldBandPx);
        assertTrue(r.foldBandPx >= r.searchBottomMarginPx + r.searchHeightPx);
        assertFalse("v1's bar at the bottom floats over its list", sheet(false, true).listClearsBand);
        assertFalse(sheet(true, false).listClearsBand);
    }

    /** The categories and a search's results show no switch; the list still runs under. */
    @Test public void terlsCapsuleFloatsInViewsWithNoSwitch() {
        AppDrawerChromeLayout.Result results = AppDrawerChromeLayout.resolve(new AppDrawerChromeLayout.Input(
            2f, 1080, false, 100, true, 40, 2000, false, false, true));
        assertFalse(results.listClearsBand);
        assertEquals(results.foldBandPx, results.contentBottomPx);
    }

    /** Keyboard up: the list ends at the keyboard's top, its band measured from there. */
    @Test public void terlsListEndsAtTheKeyboardsTop() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 2000, false, false,
                true, 1200, 300, false));
        assertEquals(2000 - 1200, r.listBottomMarginPx);
        assertEquals(r.contentBottomPx - r.listBottomMarginPx, r.foldBandPx);
        assertEquals(24 + 112 + 24, r.foldBandPx);
    }

    /**
     * The capsule folds in place into a centred pill: no slide, both ends narrowing, the folded
     * pill's own width at the fold's end.
     */
    @Test public void terlsCapsuleFoldsToACentredPill() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, false, 80, true, 40, 2000, false, false,
                true, AppDrawerCapsuleLayout.NO_KEYBOARD, 300, false, 220));
        AppDrawerChromeLayout.Morph m = new AppDrawerChromeLayout.Morph();
        AppDrawerChromeLayout.morph(r, 0f, m);
        assertEquals(0f, m.translationX, 0f);
        assertEquals(0f, m.translationY, 0f);
        assertEquals(0f, m.drawnLeft, 0f);
        assertEquals(r.searchWidthPx, m.drawnRight, 0f);

        AppDrawerChromeLayout.morph(r, 1f, m);
        assertEquals(0f, m.translationX, 0f);
        assertEquals(0f, m.translationY, 0f);
        assertEquals(220f, m.drawnRight - m.drawnLeft, 0f);
        float middle = r.barLeftPx + (m.drawnLeft + m.drawnRight) / 2f;
        assertEquals(1080 / 2f, middle, 1f);

        AppDrawerChromeLayout.morph(r, 0.5f, m);
        assertEquals((r.searchWidthPx - 220) / 2f, m.drawnRight - m.drawnLeft - 220, 1f);
    }

    /** The folded pill keeps the switch: its width is the lead, the gap, the switch, the padding. */
    @Test public void terlsCapsuleFoldsAroundItsSwitch() {
        AppDrawerChromeLayout.Result r = AppDrawerChromeLayout.resolve(
            new AppDrawerChromeLayout.Input(2f, 1080, true, 80, true, 40, 2000, false, false,
                true, AppDrawerCapsuleLayout.NO_KEYBOARD, 300, false, 220, 70));
        assertTrue(r.capsule.foldKeepsSwitch);
        AppDrawerChromeLayout.Morph m = new AppDrawerChromeLayout.Morph();
        AppDrawerChromeLayout.morph(r, 1f, m);
        assertEquals(70 + 12 + 300 + 12, m.drawnRight - m.drawnLeft, 0f);
        float middle = r.barLeftPx + (m.drawnLeft + m.drawnRight) / 2f;
        assertEquals(1080 / 2f, middle, 1f);
    }
}
