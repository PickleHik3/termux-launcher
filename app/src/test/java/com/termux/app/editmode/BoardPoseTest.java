package com.termux.app.editmode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Edit Dock's pose: the live Dock at the foot of the screen, the sheet between the bar and it. */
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
    public void aDockedDockStandsInThePanelScaledToItsWidth() {
        MiniatureGeometry.Room room = phone();
        // A Docked Dock of three rows, edge to edge, at the shell's bottom.
        int top = 2274 - dp(170);
        int bottom = 2274;
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(room, 0, top, 1080, bottom);
        assertTrue(pose.board());
        int margin = dp(MiniatureGeometry.BOARD_MARGIN_DP);
        // The panel stands at the foot, over the navigation bar, the margin in from the sides.
        assertEquals(margin, pose.left);
        assertEquals(1080 - margin, pose.right);
        assertEquals(2400 - 63 - dp(MiniatureGeometry.GAP_DP) / 2, pose.bottom);
        // The Dock fits the panel's inside: the margin round it on both sides, scaled once.
        assertEquals((1080f - 4 * margin) / 1080f, pose.scale, 0.001f);
        assertEquals(pose.left + margin, screenX(room, pose, 0), 1f);
        assertEquals(pose.right - margin, screenX(room, pose, 1080), 1f);
        assertEquals(pose.top + margin, screenY(room, pose, top), 1f);
        assertEquals(pose.bottom - margin, screenY(room, pose, bottom), 1f);
        // The sheet fills what is left between the bar and the panel, and hugs the panel.
        int gap = dp(MiniatureGeometry.GAP_DP);
        assertEquals(pose.barTop + dp(56) + gap, pose.sheetTop);
        assertEquals(pose.top - gap, pose.sheetBottom);
        assertEquals(gap, pose.paneLeft);
        assertEquals("the sheet ends over the Dock: nothing of the navigation bar is under it", 0,
            pose.cardBottomPadding(room, 0));
        assertEquals("one sheet height, no handle", 0, pose.handleHeight);
        assertEquals(dp(MiniatureGeometry.CORNER_DP), pose.radiusPx, 0.5f);
    }

    @Test
    public void aFloatingDockIsCentredAndKeepsItsSize() {
        MiniatureGeometry.Room room = phone();
        int left = dp(40);
        int right = 1080 - dp(40);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(room, left, 1900, right, 2100);
        assertEquals(1f, pose.scale, 0.0001f);
        assertEquals("centred in the panel", (pose.left + pose.right) / 2f,
            (screenX(room, pose, left) + screenX(room, pose, right)) / 2f, 1f);
    }

    @Test
    public void aDockTooTallForTheRoomScalesSoTheShelfKeepsItsLeastCard() {
        // Four tall rows in a short pane: the board gives way to the shelf's least card.
        MiniatureGeometry.Room shortRoom = new MiniatureGeometry.Room(1080, 1200, 63, 63, 0, 63, 1080, 1074,
            dp(56), dp(64), DENSITY);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(shortRoom, 0, 300, 1080, 1074);
        assertTrue("scaled to fit", pose.scale < 1f);
        assertEquals("the shelf keeps exactly its least card", dp(MiniatureGeometry.MIN_CARD_DP),
            pose.sheetBottom - pose.sheetTop, 2f);
    }

    @Test
    public void aWidePaneStandsTheBoardBesideTheShelf() {
        MiniatureGeometry.Room wide = new MiniatureGeometry.Room(2400, 1080, 63, 0, 0, 63, 2400, 1017,
            dp(56), dp(64), DENSITY);
        MiniatureGeometry.Pose pose = MiniatureGeometry.board(wide, 0, 700, 2400, 1017);
        assertTrue(pose.board());
        assertTrue("the shelf stands right of the panel", pose.paneLeft > pose.right);
        assertEquals("the sheet has the whole height under the bar", wide.height, pose.sheetBottom);
        assertTrue("the panel fits the height", pose.bottom <= 1080);
        assertFalse(MiniatureGeometry.pose(wide, false).board());
    }
}
