package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Arrange's pose: the live Dock at its real size under the bar, the line under it, the sheet below. */
public class BoardPoseTest {

    private static final float DENSITY = 2.625f;

    private static int dp(int value) {
        return Math.round(value * DENSITY);
    }

    /** Pong-like: 1080 x 2400, status 63, navigation 63, the shell from y 63, a 56 dp bar. */
    private static MiniatureGeometry.Room phone() {
        return new MiniatureGeometry.Room(1080, 2400, 63, 63, 0, 63, 1080, 2274, dp(56), dp(64), DENSITY);
    }

    /** Where a point of the shell lands on screen under {@code pose}. */
    private static float screenX(MiniatureGeometry.Room room, MiniatureGeometry.Pose pose, float x) {
        return 0 + pose.pivotX + (x - pose.pivotX) * pose.scale + pose.translationX;
    }

    private static float screenY(MiniatureGeometry.Room room, MiniatureGeometry.Pose pose, float y) {
        return 63 + pose.pivotY + (y - pose.pivotY) * pose.scale + pose.translationY;
    }

    @Test
    public void aDockedDockStandsUnderTheBarAtItsRealSize() {
        MiniatureGeometry.Room room = phone();
        // A Docked Dock of three rows, inset by the gap on both sides, at the shell's bottom.
        int left = dp(8);
        int right = 1080 - dp(8);
        int top = 2274 - dp(170);
        int bottom = 2274 - dp(8);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(room, left, top, right, bottom);
        assertTrue(pose.board());
        assertEquals("the board is drawn at its real size", 1f, pose.scale, 0.0001f);
        int gap = dp(MiniatureGeometry.GAP_DP);
        // The Dock's own rect lands inside the hole, the gap round it, under the bar.
        assertEquals(pose.left + gap, screenX(room, pose, left), 1f);
        assertEquals(pose.top + gap, screenY(room, pose, top), 1f);
        assertEquals(pose.right - gap, screenX(room, pose, right), 1f);
        assertEquals(pose.bottom - gap, screenY(room, pose, bottom), 1f);
        assertTrue("under the bar", pose.top >= pose.barTop + dp(56));
        // The line under the board, then the sheet, which keeps at least its least card.
        assertTrue(pose.lineTop >= pose.bottom);
        assertTrue(pose.sheetTop >= pose.lineTop + dp(MiniatureGeometry.COLUMN_DP));
        assertTrue(pose.sheetBottom - pose.sheetTop >= dp(MiniatureGeometry.MIN_CARD_DP));
        assertEquals("no handle in Arrange", 0, pose.handleHeight);
        int lineEnd = pose.columnLeft + MiniatureGeometry.BOARD_BUTTONS * dp(MiniatureGeometry.COLUMN_DP);
        assertEquals("the buttons end at the hole's right, inside the window", Math.min(pose.right, 1080 - gap),
            lineEnd);
    }

    @Test
    public void aFloatingDockIsCentredAndKeepsItsSize() {
        MiniatureGeometry.Room room = phone();
        int left = dp(40);
        int right = 1080 - dp(40);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(room, left, 1900, right, 2100);
        assertEquals(1f, pose.scale, 0.0001f);
        assertEquals("centred", 1080 - pose.right, pose.left);
    }

    @Test
    public void aDockTooTallForTheRoomScalesOnlyAfterTheSheetGaveWay() {
        MiniatureGeometry.Room room = phone();
        // Four tall rows in a short window: the sheet first gives way to its least card.
        MiniatureGeometry.Room shortRoom = new MiniatureGeometry.Room(1080, 1200, 63, 63, 0, 63, 1080, 1074,
            dp(56), dp(64), DENSITY);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(shortRoom, 0, 300, 1080, 1074);
        assertTrue("scaled to fit", pose.scale < 1f);
        assertEquals("the sheet keeps exactly its least card", dp(MiniatureGeometry.MIN_CARD_DP),
            shortRoom.height - shortRoom.bottomInset - pose.sheetTop, 2f);
        // A Dock that fits leaves the sheet everything under the line.
        MiniatureGeometry.Pose fits = MiniatureGeometry.board(room, 0, 2000, 1080, 2274);
        assertEquals("an edge-to-edge Dock keeps its real size", 1f, fits.scale, 0.0001f);
        assertTrue("its line stays in the window", fits.columnLeft
            + MiniatureGeometry.BOARD_BUTTONS * dp(MiniatureGeometry.COLUMN_DP) <= 1080);
        assertTrue(room.height - fits.sheetTop > dp(MiniatureGeometry.MIN_CARD_DP));
    }

    @Test
    public void aWideWindowStandsTheBoardBesideTheSheet() {
        MiniatureGeometry.Room wide = new MiniatureGeometry.Room(2400, 1080, 63, 0, 0, 63, 2400, 1017,
            dp(56), dp(64), DENSITY);
        // A rail: the Dock is a column at the right edge.
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(wide, 2400 - dp(72), 63, 2400, 1017);
        assertTrue(pose.board());
        assertTrue("the sheet stands right of the line", pose.paneLeft
            >= pose.columnLeft + MiniatureGeometry.BOARD_BUTTONS * dp(MiniatureGeometry.COLUMN_DP));
        assertTrue("the board and its line fit the height", pose.lineTop + dp(MiniatureGeometry.COLUMN_DP)
            <= 1080);
        assertTrue(pose.columnLeft >= pose.left);
        assertFalse(MiniatureGeometry.pose(wide, false).board());
    }
}
