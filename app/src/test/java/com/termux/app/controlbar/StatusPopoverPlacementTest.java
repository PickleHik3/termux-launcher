package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusPopoverPlacement.Box;
import com.termux.app.controlbar.StatusPopoverPlacement.Direction;
import com.termux.app.controlbar.StatusPopoverPlacement.Result;

import org.junit.Test;

/** The status popover opens away from the bar, stays in the safe area and never covers the keyboard (#494). */
public class StatusPopoverPlacementTest {

    /** A 412 x 919 phone: status bar 24, gesture bar 30. */
    private static final Box SAFE = new Box(0, 24, 412, 889);
    private static final int GAP = 8;
    private static final int MARGIN = 8;

    private static Result place(Box anchor, int keyboardTop, int w, int h, boolean top) {
        return StatusPopoverPlacement.place(anchor, SAFE, keyboardTop, w, h, top, GAP, MARGIN);
    }

    @Test public void aBottomDockOpensUpwardEightAboveTheBarRightAlignedToTheGroup() {
        Box group = new Box(200, 770, 401, 814);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 300, 320, false);
        assertEquals(Direction.UP, r.direction);
        assertEquals(762, r.box.bottom);
        assertEquals(442, r.box.top);
        assertEquals(401, r.box.right);
        assertEquals(101, r.box.left);
    }

    @Test public void aTopBarOpensDownwardBelowTheGroup() {
        Box group = new Box(200, 30, 401, 74);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 300, 320, true);
        assertEquals(Direction.DOWN, r.direction);
        assertEquals(82, r.box.top);
        assertEquals(402, r.box.bottom);
    }

    @Test public void aGroupNearTheLeftEdgeIsClampedInsideTheSafeArea() {
        Box group = new Box(10, 770, 120, 814);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 300, 320, false);
        assertEquals(MARGIN, r.box.left);
        assertEquals(308, r.box.right);
    }

    @Test public void aPopoverWiderThanTheScreenIsNarrowedToTheSafeArea() {
        Box group = new Box(200, 770, 401, 814);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 500, 320, false);
        assertEquals(MARGIN, r.box.left);
        assertEquals(412 - MARGIN, r.box.right);
    }

    @Test public void aTopBarWithTheKeyboardUpNeverReachesTheKeyboard() {
        Box group = new Box(200, 30, 401, 74);
        int keyboardTop = 500;
        Result r = place(group, keyboardTop, 300, 320, true);
        assertTrue("bottom " + r.box.bottom, r.box.bottom <= keyboardTop);
        assertEquals(Direction.DOWN, r.direction);
    }

    @Test public void aTopBarWithLittleRoomAboveTheKeyboardIsShortenedNotLaidOverIt() {
        Box group = new Box(200, 30, 401, 74);
        int keyboardTop = 300;
        Result r = place(group, keyboardTop, 300, 320, true);
        assertEquals(Direction.DOWN, r.direction);
        assertEquals(keyboardTop, r.box.bottom);
        assertEquals(82, r.box.top);
    }

    @Test public void aDockRidingTheKeyboardOpensUpAboveIt() {
        int keyboardTop = 560;
        Box group = new Box(200, 500, 401, 544);
        Result r = place(group, keyboardTop, 300, 320, false);
        assertEquals(Direction.UP, r.direction);
        assertEquals(492, r.box.bottom);
        assertTrue(r.box.bottom <= keyboardTop);
    }

    @Test public void aDockAnchorUnderTheKeyboardStillEndsAboveTheKeyboard() {
        int keyboardTop = 560;
        Box group = new Box(200, 770, 401, 814);
        Result r = place(group, keyboardTop, 300, 320, false);
        assertEquals(keyboardTop, r.box.bottom);
    }

    @Test public void aBottomDockWithNoRoomAboveOpensDownwardWhereThereIsMore() {
        Box group = new Box(200, 60, 401, 104);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 300, 320, false);
        assertEquals(Direction.DOWN, r.direction);
        assertEquals(112, r.box.top);
    }

    @Test public void tooLittleRoomBothWaysShortensItInsideTheSafeArea() {
        Box safe = new Box(0, 24, 412, 400);
        Box group = new Box(200, 200, 401, 244);
        Result r = StatusPopoverPlacement.place(group, safe, StatusPopoverPlacement.NO_KEYBOARD,
            300, 320, false, GAP, MARGIN);
        assertEquals(Direction.UP, r.direction);
        assertEquals(24, r.box.top);
        assertEquals(192, r.box.bottom);
    }

    @Test public void theMotionIsTheBoardsMenuTimings() {
        assertEquals(180L, StatusPopoverPlacement.OPEN_MS);
        assertEquals(120L, StatusPopoverPlacement.CLOSE_MS);
    }

    @Test public void theGapIsKeptFromTheDocksDrawnTopNotTheReadingCells() {
        // The dock's drawn top (762) stands 9 above its reading cell (771): the popover ends 8 above 762.
        Box group = new Box(200, StatusPopoverPlacement.anchorTop(771, 762, false), 401, 814);
        Result r = place(group, StatusPopoverPlacement.NO_KEYBOARD, 300, 320, false);
        assertEquals(754, r.box.bottom);
    }

    @Test public void aRailKeepsTheCellAsItsAnchor() {
        assertEquals(771, StatusPopoverPlacement.anchorTop(771, 762, true));
    }
}
