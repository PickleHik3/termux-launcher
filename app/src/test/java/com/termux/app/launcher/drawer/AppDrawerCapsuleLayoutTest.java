package com.termux.app.launcher.drawer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Terl's sheet's one capsule: search on the left, the switch or the clear button on the right. */
public class AppDrawerCapsuleLayoutTest {

    private static final float D = 2.75f;

    private static int px(float dp) {
        return Math.round(dp * D);
    }

    private static AppDrawerCapsuleLayout.Result solve(int width, int height, int keyboardTop,
                                                       AppDrawerCapsuleLayout.Control control,
                                                       int switchWidth) {
        return AppDrawerCapsuleLayout.resolve(new AppDrawerCapsuleLayout.Input(D, 0, 0, width,
            height, keyboardTop, px(56f), control, switchWidth));
    }

    /** The board: 56dp tall, 12dp from the sheet's sides and bottom. */
    @Test public void theCapsuleStands12dpInFromTheSheetsSidesAndBottom() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(px(12f), r.capsuleLeftPx);
        assertEquals(px(374f) - px(12f), r.capsuleRightPx);
        assertEquals(px(776f) - px(12f), r.capsuleBottomPx);
        assertEquals(px(56f), r.capsuleHeightPx());
    }

    /** The switch at the right end, 6dp in, 44dp tall and centred; the field runs up to it. */
    @Test public void theSwitchSitsAtTheRightEndAndTheFieldTakesTheRest() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(r.capsuleRightPx - px(6f), r.controlRightPx);
        assertEquals(px(170f), r.controlRightPx - r.controlLeftPx);
        assertEquals(px(44f), r.controlBottomPx - r.controlTopPx);
        assertEquals(r.capsuleTopPx + (px(56f) - px(44f)) / 2, r.controlTopPx);
        assertEquals(r.capsuleLeftPx, r.fieldLeftPx);
        assertEquals(r.controlLeftPx - px(6f), r.fieldRightPx);
    }

    /** While a query shows, the clear button takes the switch's place: a 44dp circle. */
    @Test public void aQueryPutsTheRoundClearButtonWhereTheSwitchWas() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.CLEAR, px(170f));
        assertEquals(px(44f), r.controlRightPx - r.controlLeftPx);
        assertEquals(px(44f), r.controlBottomPx - r.controlTopPx);
        assertEquals(r.capsuleRightPx - px(6f), r.controlRightPx);
        assertEquals(r.controlLeftPx - px(6f), r.fieldRightPx);
    }

    /** No sections and nothing typed: the field runs to the padding. */
    @Test public void withNoControlTheFieldRunsToThePadding() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.NONE, px(170f));
        assertEquals(r.controlLeftPx, r.controlRightPx);
        assertEquals(r.capsuleRightPx - px(6f), r.fieldRightPx);
    }

    /** The switch row is gone: the grid runs from the content top to 12dp above the capsule. */
    @Test public void theGridRunsFromTheTopToAboveTheCapsule() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(px(12f), r.gridTopPx);
        assertEquals(r.capsuleTopPx - px(12f), r.gridBottomPx);
        // What the two stacked controls (46dp bar, 8dp, 40dp switch, 10dp, 16dp inset) held.
        int stacked = px(16f) + px(46f) + px(10f) + px(40f) + px(8f);
        assertTrue("the grid gains the switch row's height",
            px(776f) - r.gridBottomPx < stacked);
    }

    /** Keyboard up: the capsule stands 12dp above its top, never under it; the grid ends above. */
    @Test public void theKeyboardsTopIsTheFloorTheCapsuleStandsOn() {
        int keyboardTop = px(500f);
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f), keyboardTop,
            AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(keyboardTop - px(12f), r.capsuleBottomPx);
        assertTrue(r.capsuleBottomPx <= keyboardTop);
        assertTrue(r.gridBottomPx < r.capsuleTopPx);
        assertTrue("the grid above keeps room to scroll", r.gridBottomPx - r.gridTopPx > px(200f));
    }

    /** A keyboard below the sheet's bottom (the sheet already shortened) changes nothing. */
    @Test public void aKeyboardBelowTheSheetLeavesTheCapsuleAtTheSheetsBottom() {
        AppDrawerCapsuleLayout.Result down = solve(px(374f), px(420f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.CLEAR, 0);
        AppDrawerCapsuleLayout.Result up = solve(px(374f), px(420f), px(428f),
            AppDrawerCapsuleLayout.Control.CLEAR, 0);
        assertEquals(down.capsuleBottomPx, up.capsuleBottomPx);
        assertEquals(px(420f) - px(12f), up.capsuleBottomPx);
    }

    /** Keyboard down again: back at the sheet's bottom. */
    @Test public void keyboardDownReturnsTheCapsuleToTheSheetsBottom() {
        AppDrawerCapsuleLayout.Result up = solve(px(374f), px(776f), px(500f),
            AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        AppDrawerCapsuleLayout.Result down = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertTrue(up.capsuleBottomPx < down.capsuleBottomPx);
        assertEquals(px(776f) - px(12f), down.capsuleBottomPx);
    }

    /** A sheet with an offset origin keeps every edge relative to it. */
    @Test public void theSheetsBoundsAreTheFrame() {
        AppDrawerCapsuleLayout.Result r = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 100, 200, 100 + px(374f), 200 + px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f),
                AppDrawerCapsuleLayout.Control.SWITCH, px(170f)));
        assertEquals(100 + px(12f), r.capsuleLeftPx);
        assertEquals(200 + px(776f) - px(12f), r.capsuleBottomPx);
        assertEquals(200 + px(12f), r.gridTopPx);
    }

    /** A sheet too short for the capsule keeps it inside, at the top. */
    @Test public void aTinySheetKeepsTheCapsuleInside() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(40f), px(20f),
            AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(px(12f), r.capsuleTopPx);
        assertTrue(r.gridBottomPx >= r.gridTopPx);
    }

    /**
     * 360dp phone (the sheet 8dp in on each side) at 1.3x font: the switch's labels grow, the cap
     * keeps the field at least 120dp, and the parts never overlap or leave the capsule.
     */
    @Test public void fitsAt360dpAnd13xFontScale() {
        int sheet = px(344f);
        // "Apps" and "Categories" at 14sp x 1.3 with 14dp padding each side, measured generously.
        int natural = px(6f + 48f + 28f + 110f + 28f);
        AppDrawerCapsuleLayout.Result r = solve(sheet, px(700f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, natural);
        assertTrue(r.fieldRightPx - r.fieldLeftPx >= px(120f) - 1);
        assertTrue(r.controlLeftPx > r.fieldRightPx);
        assertTrue(r.controlLeftPx >= r.capsuleLeftPx);
        assertTrue(r.controlRightPx <= r.capsuleRightPx);
        assertEquals(AppDrawerCapsuleLayout.switchMaxWidthPx(r.capsuleWidthPx(), D),
            r.controlRightPx - r.controlLeftPx);
    }

    /** The cap leaves the field its minimum, the gap and the right padding. */
    @Test public void switchCapIsTheWidthLessTheFieldsMinimum() {
        int width = px(320f);
        assertEquals(width - px(120f) - px(6f) - px(6f),
            AppDrawerCapsuleLayout.switchMaxWidthPx(width, D));
        assertEquals(0, AppDrawerCapsuleLayout.switchMaxWidthPx(px(100f), D));
    }

    /** No results: the line stands above the capsule. */
    @Test public void theNoResultsLineStandsAboveTheCapsule() {
        AppDrawerCapsuleLayout.Result r = solve(px(374f), px(776f), px(500f),
            AppDrawerCapsuleLayout.Control.CLEAR, 0);
        assertEquals(r.capsuleTopPx - px(28f), r.noResultsBottomPx);
    }

    /** A few results rest on the capsule; a long list starts at the top and scrolls. */
    @Test public void resultsRestOnTheCapsuleUntilTheyFillTheGrid() {
        int list = 1000;
        assertEquals(1000 - 2 * 250,
            AppDrawerCapsuleLayout.resultsTopPaddingPx(list, 30, 0, 2, 250f));
        assertEquals(1000 - 10 - 250,
            AppDrawerCapsuleLayout.resultsTopPaddingPx(list, 30, 10, 1, 250f));
        assertEquals(30, AppDrawerCapsuleLayout.resultsTopPaddingPx(list, 30, 0, 9, 250f));
        assertEquals(30, AppDrawerCapsuleLayout.resultsTopPaddingPx(list, 30, 0, 4, 250f));
        assertEquals("no rows: the empty grid keeps nothing to rest",
            1000, AppDrawerCapsuleLayout.resultsTopPaddingPx(list, 30, 0, 0, 250f));
    }

    /**
     * Browsing folds the capsule into a pill centred on it, as tall as it and as wide as its folded
     * content; never narrower than a circle, never wider than the capsule. With no switch the
     * content is the magnifier and the short hint.
     */
    @Test public void theFoldedPillIsCentredOnTheCapsuleAndAsTallAsIt() {
        AppDrawerCapsuleLayout.Result r = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(374f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.NONE,
                0, px(110f)));
        assertEquals(px(110f), r.foldedRightPx - r.foldedLeftPx);
        assertEquals(r.foldedLeftPx - r.capsuleLeftPx, r.capsuleRightPx - r.foldedRightPx, 1);
        assertFalse(r.foldKeepsSwitch);

        AppDrawerCapsuleLayout.Result none = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(374f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.NONE,
                0, 0));
        assertEquals("a circle at least", px(56f), none.foldedRightPx - none.foldedLeftPx);

        AppDrawerCapsuleLayout.Result wide = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(374f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.NONE,
                0, px(600f)));
        assertEquals("the capsule at most", wide.capsuleLeftPx, wide.foldedLeftPx);
        assertEquals(wide.capsuleRightPx, wide.foldedRightPx);
    }

    /**
     * With the section switch the folded pill keeps it: the magnifier's lead, the gap, the switch
     * and the padding, centred; the short hint's width plays no part.
     */
    @Test public void theFoldedPillKeepsTheSwitch() {
        AppDrawerCapsuleLayout.Result r = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(374f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.SWITCH,
                px(170f), px(110f), px(36f)));
        assertTrue(r.foldKeepsSwitch);
        assertEquals(px(36f) + px(6f) + px(170f) + px(6f), r.foldedRightPx - r.foldedLeftPx);
        assertEquals(r.foldedLeftPx - r.capsuleLeftPx, r.capsuleRightPx - r.foldedRightPx, 1);
        // The switch, ridden in by the capsule's right edge, ends the padding inside the pill.
        int shift = r.foldedRightPx - r.capsuleRightPx;
        assertEquals(r.foldedRightPx - px(6f), r.controlRightPx + shift);
        assertEquals(r.foldedLeftPx + px(36f) + px(6f), r.controlLeftPx + shift);

        AppDrawerCapsuleLayout.Result tooWide = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(200f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.SWITCH,
                px(400f), px(110f), px(36f)));
        // The switch is capped to leave the field its least, so the folded pill keeps the capped one.
        assertEquals("the capped switch", px(36f) + px(6f)
                + (tooWide.controlRightPx - tooWide.controlLeftPx) + px(6f),
            tooWide.foldedRightPx - tooWide.foldedLeftPx);
        assertTrue(tooWide.foldedRightPx - tooWide.foldedLeftPx < tooWide.capsuleWidthPx());

        AppDrawerCapsuleLayout.Result clear = AppDrawerCapsuleLayout.resolve(
            new AppDrawerCapsuleLayout.Input(D, 0, 0, px(374f), px(776f),
                AppDrawerCapsuleLayout.NO_KEYBOARD, px(56f), AppDrawerCapsuleLayout.Control.CLEAR,
                px(170f), px(110f), px(36f)));
        assertFalse("a query's clear button is never folded in", clear.foldKeepsSwitch);
    }

    /**
     * The list runs to the sheet's floor so rows pass under the capsule's glass; the last row
     * rests 12dp above it. With the keyboard up the floor is the keyboard's top.
     */
    @Test public void theListRunsUnderTheCapsuleToTheSheetsFloor() {
        AppDrawerCapsuleLayout.Result down = solve(px(374f), px(776f),
            AppDrawerCapsuleLayout.NO_KEYBOARD, AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals(px(776f), down.listBottomPx);
        assertTrue(down.listBottomPx > down.capsuleBottomPx);
        assertEquals(down.capsuleTopPx - px(12f), down.gridBottomPx);

        AppDrawerCapsuleLayout.Result up = solve(px(374f), px(776f), px(420f),
            AppDrawerCapsuleLayout.Control.SWITCH, px(170f));
        assertEquals("never under the keyboard", px(420f), up.listBottomPx);
        assertEquals(up.capsuleTopPx - px(12f), up.gridBottomPx);
    }

    private static float capsuleR(float sheetDp) {
        return AppDrawerCapsuleLayout.capsuleRadiusPx(sheetDp * D, 56f * D, D) / D;
    }

    private static float controlR(float sheetDp) {
        return AppDrawerCapsuleLayout.controlRadiusPx(sheetDp * D, 44f * D, D) / D;
    }

    private static float segmentR(float sheetDp) {
        return AppDrawerCapsuleLayout.segmentRadiusPx(controlR(sheetDp) * D, 3f * D, 38f * D, D) / D;
    }

    /** The capsule's corner is the sheet's less the 12dp gap, floored at 4dp, up to a pill. */
    @Test public void theCapsuleFollowsTheSheetsCorner() {
        assertEquals(12f, capsuleR(24f), 0.01f);
        assertEquals(4f, capsuleR(12f), 0.01f);
        assertEquals(28f, capsuleR(48f), 0.01f);
        assertEquals("a square sheet floors at 4dp", 4f, capsuleR(0f), 0.01f);
        assertEquals("never rounder than a pill", 28f, capsuleR(200f), 0.01f);
    }

    /** The switch and the clear button are the capsule's corner less the 6dp padding. */
    @Test public void theControlsAreConcentricWithTheCapsule() {
        assertEquals(6f, controlR(24f), 0.01f);
        assertEquals(4f, controlR(12f), 0.01f);
        assertEquals(22f, controlR(48f), 0.01f);
        assertEquals(4f, controlR(0f), 0.01f);
    }

    /** A segment is the switch's corner less its 3dp inset, floored at 4dp. */
    @Test public void theSegmentIsConcentricWithTheSwitch() {
        assertEquals(4f, segmentR(24f), 0.01f);
        assertEquals(19f, segmentR(48f), 0.01f);
        assertEquals(4f, segmentR(0f), 0.01f);
    }
}
