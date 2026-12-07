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
    public void centresTheMiniatureWithTheColumnBesideIt() {
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(phone(), false);
        assertTrue(Math.abs(pose.left - (1080 - pose.right)) <= 1);
        assertEquals(pose.right + dp(MiniatureGeometry.GAP_DP), pose.columnLeft);
        assertTrue(pose.columnLeft + dp(MiniatureGeometry.COLUMN_DP) <= 1080);
        assertEquals(pose.top, pose.columnTop);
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
        // Landscape on a phone: at the floor the miniature would leave the card nothing, so it
        // gives way below the floor and the card keeps its least height in both heights.
        MiniatureGeometry.Room room = new MiniatureGeometry.Room(2400, 1080, 63, 0, 0, 63, 2400, 1017,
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
        MiniatureGeometry.Room room = new MiniatureGeometry.Room(1080, 800, 0, 0, 0, 0, 1080, 800,
            dp(56), dp(64), DENSITY);
        MiniatureGeometry.Pose pose = MiniatureGeometry.pose(room, true);
        assertFalse(pose.shown());
        assertEquals(pose.top, pose.stripTop);
        assertTrue(pose.cardHeight(room, 0) >= dp(MiniatureGeometry.MIN_CARD_DP));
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
}
