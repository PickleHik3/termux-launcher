package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The miniature screen's geometry (edit-mode-miniature spec, "The screen"). */
public class MiniatureGeometryTest {

    private static final float DENSITY = 2.625f;

    /** A phone like pong: 1080 x 2400, the shell under the status bar and over the navigation bar. */
    private static MiniatureGeometry.Room phone() {
        return new MiniatureGeometry.Room(1080, 2400, 63, 63, 0, 63, 1080, 2274,
            dp(56), dp(64), DENSITY);
    }

    private static int dp(int value) {
        return Math.round(value * DENSITY);
    }

    @Test
    public void restKeepsTheSheetItsShareAndTheScaleInRange() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose rest = MiniatureGeometry.pose(room, false);
        assertTrue(rest.scale <= MiniatureGeometry.REST_SCALE);
        assertTrue(rest.scale >= MiniatureGeometry.MIN_SCALE);
        assertTrue("the sheet keeps its share at rest: " + (rest.sheetBottom - rest.sheetTop),
            rest.sheetBottom - rest.sheetTop >= Math.round(2400 * MiniatureGeometry.REST_SHEET_SHARE) - 1);
        // The sheet reaches the bottom edge; its scroll ends above the navigation bar.
        assertEquals(2400, rest.sheetBottom);
        assertEquals(63, rest.cardBottomPadding(room, 0));
        assertEquals(0, rest.cardBottomPadding(room, 900));
    }

    @Test
    public void raisedShrinksTheMiniatureButNeverBelowTheFloor() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose rest = MiniatureGeometry.pose(room, false);
        MiniatureGeometry.Pose raised = MiniatureGeometry.pose(room, true);
        assertTrue(raised.scale < rest.scale);
        assertTrue(raised.scale >= MiniatureGeometry.MIN_SCALE);
        assertTrue("the raised sheet is taller", raised.sheetBottom - raised.sheetTop
            > rest.sheetBottom - rest.sheetTop);
    }

    @Test
    public void stacksBarMiniatureStripHandleAndSheet() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, false);
        int gap = dp(MiniatureGeometry.GAP_DP);
        assertEquals(63 + gap / 2, pose.barTop);
        assertEquals(pose.barTop + dp(56) + gap, pose.top);
        assertEquals(pose.bottom + gap, pose.stripTop);
        assertEquals(pose.stripTop + dp(64), pose.handleTop);
        assertEquals(pose.handleTop + dp(MiniatureGeometry.HANDLE_DP), pose.sheetTop);
        assertEquals(Math.round(2274 * pose.scale), pose.bottom - pose.top);
    }

    @Test
    public void centresTheMiniatureWithTheColumnAtTheWindowsLeftEdge() {
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(phone(), false);
        assertTrue(Math.abs(pose.left - (1080 - pose.right)) <= 1);
        assertEquals(dp(MiniatureGeometry.GAP_DP), pose.columnLeft);
        assertTrue("the column stands left of the miniature",
            pose.columnLeft + dp(MiniatureGeometry.COLUMN_DP) <= pose.left);
        assertEquals(pose.top, pose.columnTop);
    }

    @Test
    public void theColumnStaysLeftOfTheMiniatureWhenTheSheetIsRaised() {
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(phone(), true);
        assertEquals(dp(MiniatureGeometry.GAP_DP), pose.columnLeft);
        assertTrue(pose.columnLeft + dp(MiniatureGeometry.COLUMN_DP) <= pose.left);
    }

    @Test
    public void theTransformPutsTheShellsTopCentreOnTheMiniatures() {
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(phone(), true);
        assertEquals(0f, pose.pivotY, 0f);
        assertEquals(pose.top, 63 + pose.translationY, 0.01f);
        assertEquals((pose.left + pose.right) / 2f, 0 + pose.pivotX + pose.translationX, 1f);
    }

    @Test
    public void aTallWindowRestsAtTheRestScale() {
        MiniatureGeometry.Room room = new MiniatureGeometry.Room(1600, 3200, 48, 48, 0, 48, 1600, 2400,
            112, 128, 2f);
        assertEquals(MiniatureGeometry.REST_SCALE, MiniatureGeometry.pose(room, false).scale, 0f);
    }

    @Test
    public void shortWindowKeepsControlsReachable() {
        // A tall window that is short (a narrow split-screen half): at the floor the miniature
        // would leave the card nothing, so it gives way below the floor and the card keeps its
        // least height in both heights.
        MiniatureGeometry.Room room = new MiniatureGeometry.Room(1080, 1100, 63, 63, 0, 63, 1080, 974,
            dp(56), dp(64), DENSITY);
        int least = dp(MiniatureGeometry.MIN_CARD_DP);
        for (boolean raised : new boolean[] {false, true}) {
            MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, raised);
            assertTrue("the miniature gives way: " + pose.scale, pose.scale < MiniatureGeometry.MIN_SCALE);
            assertTrue("a usable card: " + pose.cardHeight(room, 0), pose.cardHeight(room, 0) >= least);
            assertTrue(pose.handleTop + dp(MiniatureGeometry.HANDLE_DP) <= pose.sheetTop);
            // The search field's keyboard up: the card still keeps its least height.
            assertTrue(pose.cardHeight(room, 500) >= least);
            assertTrue(pose.cardTop(room, 500) >= 63);
        }
    }

    @Test
    public void aWindowTooShortForTheMiniatureHidesItAndKeepsTheControls() {
        // A split-screen half: no room for a miniature one target tall over the card.
        MiniatureGeometry.Room room = new MiniatureGeometry.Room(700, 800, 0, 0, 0, 0, 700, 800,
            dp(56), dp(64), DENSITY);
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, true);
        assertFalse(pose.shown());
        assertEquals(pose.top, pose.stripTop);
        assertTrue(pose.cardHeight(room, 0) >= dp(MiniatureGeometry.MIN_CARD_DP));
    }

    /** A card typed into stands whole above the keyboard where it fits there, at rest and on the board. */
    @Test
    public void aCardTypedIntoStandsWholeAboveTheKeyboardWhereItFits() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose[] poses = {MiniatureGeometry.pose(room, false),
            MiniatureGeometry.board(room, 0, 2000, 1080, 2274, dp(48))};
        int ime = 1100;
        int whole = dp(300);
        for (MiniatureGeometry.Pose pose : poses) {
            assertEquals(whole, pose.cardHeight(room, ime) < whole
                ? pose.cardBottom(room, ime) - pose.cardTop(room, ime, whole) : whole);
            assertEquals("its bottom stays at the keyboard", 2400 - ime, pose.cardBottom(room, ime));
            assertEquals("no keyboard: the sheet's own top", pose.cardTop(room, 0), pose.cardTop(room, 0, whole));
            int underBar = pose.barTop + room.barHeight + dp(MiniatureGeometry.GAP_DP);
            assertEquals("a card too tall to stand whole takes the room under the bar",
                underBar, pose.cardTop(room, ime, 2400));
            assertEquals("the table being searched as well", underBar, pose.cardTop(room, ime, Integer.MAX_VALUE));
        }
    }

    /** A card typed into that would stand whole only under the edit bar stops under it and scrolls. */
    @Test
    public void aCardTypedIntoNeverStandsUnderTheBar() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, false);
        int ime = 1100;
        int underBar = pose.barTop + room.barHeight + dp(MiniatureGeometry.GAP_DP);
        int bottom = pose.cardBottom(room, ime);
        int justUnder = bottom - underBar;
        assertEquals("whole just below the bar", underBar, pose.cardTop(room, ime, justUnder));
        assertEquals("taller stops under it", underBar, pose.cardTop(room, ime, justUnder + 1));
    }

    @Test
    public void theSystemKeyboardShortensTheCardThenLiftsIt() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, false);
        assertEquals(pose.sheetTop, pose.cardTop(room, 0));
        assertEquals(pose.sheetBottom - pose.sheetTop, pose.cardHeight(room, 0));
        int small = 2400 - pose.sheetBottom + 10;
        assertEquals(pose.sheetTop, pose.cardTop(room, small));
        assertEquals(2400 - small, pose.cardBottom(room, small));
        int tall = 1400;
        assertEquals(dp(MiniatureGeometry.MIN_CARD_DP), pose.cardHeight(room, tall));
        assertEquals(2400 - tall, pose.cardBottom(room, tall));
    }

    /** The same phone turned: 2400 x 1080, the shell under the status bar. */
    private static MiniatureGeometry.Room landscape() {
        return new MiniatureGeometry.Room(2400, 1080, 63, 0, 0, 63, 2400, 1017,
            dp(56), dp(64), DENSITY);
    }

    @Test
    public void aWideWindowLaysTheMiniatureLeftAndTheSheetRightAtOneHeight() {
        MiniatureGeometry.Room room = landscape();
        MiniatureGeometry.Pose rest = MiniatureGeometry.pose(room, false);
        MiniatureGeometry.Pose raised = MiniatureGeometry.pose(room, true);
        int gap = dp(MiniatureGeometry.GAP_DP);
        assertTrue("the miniature is drawn", rest.shown());
        assertTrue("never above the rest scale", rest.scale <= MiniatureGeometry.REST_SCALE);
        assertEquals("on the left", gap, rest.left);
        assertEquals("under the bar", rest.barTop + dp(56) + gap, rest.top);
        assertTrue("fitted to the height under the bar", rest.bottom <= 1080);
        assertEquals("the column beside it", rest.right + gap, rest.columnLeft);
        assertEquals("the strip and the sheet right of the column",
            rest.columnLeft + dp(MiniatureGeometry.COLUMN_DP) + gap, rest.paneLeft);
        assertEquals("the strip starts level with the miniature", rest.top, rest.stripTop);
        assertEquals("the sheet takes the height under the strip", rest.stripTop + dp(64) + gap, rest.sheetTop);
        assertEquals(1080, rest.sheetBottom);
        assertEquals("no handle", 0, rest.handleHeight);
        assertTrue("the strip and sheet keep their share of the width",
            2400 - rest.paneLeft >= Math.round(2400 * MiniatureGeometry.SIDE_SHEET_SHARE) - 1);
        assertTrue("one height: raising changes nothing", rest.sameAs(raised));
        assertTrue("a usable card", rest.cardHeight(room, 0) >= dp(MiniatureGeometry.MIN_CARD_DP));
    }

    @Test
    public void aTallWindowKeepsItsPortraitNumbersAndAHandle() {
        MiniatureGeometry.Room room = phone();
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, false);
        assertEquals(dp(MiniatureGeometry.GAP_DP), pose.paneLeft);
        assertEquals(dp(MiniatureGeometry.HANDLE_DP), pose.handleHeight);
        assertEquals(Math.round(2274 * pose.scale), pose.bottom - pose.top);
    }
}
