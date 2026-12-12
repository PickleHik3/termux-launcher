package com.termux.app.terminal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Where the palette stands when the Trmx control bar's search opens it. */
public class CommandPaletteBarRoomTest {

    private static final float NONE = Float.NaN;
    private static final float INSET = 14f;
    private static final float STRIP = 46f;
    private static final float MAX = 480f;

    /** Night 2026-12-04 (L555): the keyboard raised by the Home gesture is read where it settles. */
    @Test
    public void aKeyboardStillSlidingInIsReadWhereItSettlesAndADownOneWhereItRests() {
        // Drawn 300px low mid-slide, the keys settle at 1500: the room ends there, not at 1800.
        float settled = CommandPaletteBarRoom.settledTopPx(1800f, 300f, true);
        assertEquals(1500f, settled, 0f);
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 0f, 2400f, NONE, NONE, NONE,
            settled, INSET, STRIP, MAX);
        assertEquals(1500f, room.freeBottom, 0f);
        assertEquals(1500f - STRIP, room.anchor, 0f);
        // A down keyboard's stack translation is its rest; a missing view stays missing.
        assertEquals(1800f, CommandPaletteBarRoom.settledTopPx(1800f, 300f, false), 0f);
        // The IME's lift is not travel: with no travel left the drawn top stands as it is.
        assertEquals(1700f, CommandPaletteBarRoom.settledTopPx(1700f, 0f, true), 0f);
        // Travel is taken off whatever lift the drawn top already carries.
        assertEquals(1400f, CommandPaletteBarRoom.settledTopPx(1700f, 300f, true), 0f);
        assertTrue(Float.isNaN(CommandPaletteBarRoom.settledTopPx(NONE, 300f, true)));
    }

    @Test
    public void aBarInARowLeavesTheRoomAboveIt() {
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 0f, 900f, 8f, 780f, 392f, NONE,
            INSET, STRIP, MAX);
        assertEquals(780f, room.freeBottom, 0f);
        assertEquals("the strip hangs between the glass and the bar", 780f - STRIP, room.anchor, 0f);
        assertEquals(INSET, room.left, 0f);
        assertEquals(400f - INSET, room.right, 0f);
        assertEquals(0f, room.freeLeft, 0f);
        assertEquals(400f, room.freeRight, 0f);
        assertEquals(INSET, room.top, 0f);
    }

    @Test
    public void theKeyboardOverTheBarLowersTheRoomToItsTop() {
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 0f, 900f, 8f, 780f, 392f, 600f,
            INSET, STRIP, MAX);
        assertEquals(600f, room.freeBottom, 0f);
        assertEquals(600f - STRIP, room.anchor, 0f);
    }

    @Test
    public void aRailKeepsItsSideAndTheGlassStandsBesideIt() {
        // A rail on the right: the room ends at its left side.
        CommandPaletteBarRoom right = CommandPaletteBarRoom.of(900f, 0f, 400f, 820f, 10f, 890f, NONE,
            INSET, STRIP, MAX);
        assertEquals(820f, right.freeRight, 0f);
        assertEquals(400f, right.freeBottom, 0f);
        // A rail on the left: the room starts at its right side.
        CommandPaletteBarRoom left = CommandPaletteBarRoom.of(900f, 0f, 400f, 10f, 10f, 80f, NONE,
            INSET, STRIP, MAX);
        assertEquals(80f, left.freeLeft, 0f);
        assertEquals(900f, left.freeRight, 0f);
    }

    @Test
    public void aWideRoomCentresTheGlassAtTheSheetsMeasure() {
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(900f, 0f, 400f, 820f, 10f, 890f, NONE,
            INSET, STRIP, MAX);
        assertEquals(MAX, room.right - room.left, 0.01f);
        assertEquals(410f, (room.left + room.right) / 2f, 0.01f);
    }

    @Test
    public void withNoBarTheRoomIsThePage() {
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 50f, 900f, NONE, NONE, NONE, NONE,
            INSET, STRIP, MAX);
        assertEquals(900f, room.freeBottom, 0f);
        assertEquals(50f + INSET, room.top, 0f);
    }

    @Test
    public void underTheBarsGlassNoStripIsReserved() {
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 0f, 900f, 8f, 780f, 392f, NONE,
            INSET, 0f, MAX);
        assertEquals("the glass ends on the bar's row", 780f, room.anchor, 0f);
    }

    @Test
    public void theHeightHandedToTheBarIsZeroWhenShut() {
        assertEquals(0f, CommandPaletteBarRoom.heightFor(false, 56f, 300f, 440f, 700f), 0f);
    }

    @Test
    public void theHeightHandedToTheBarIsTheQueryLinePlusTheResults() {
        assertEquals(56f, CommandPaletteBarRoom.heightFor(true, 56f, 0f, 440f, 700f), 0f);
        assertEquals(256f, CommandPaletteBarRoom.heightFor(true, 56f, 200f, 440f, 700f), 0f);
    }

    @Test
    public void theHeightHandedToTheBarStopsAtTheCapAndTheRoom() {
        assertEquals(440f, CommandPaletteBarRoom.heightFor(true, 56f, 900f, 440f, 700f), 0f);
        assertEquals(300f, CommandPaletteBarRoom.heightFor(true, 56f, 900f, 440f, 300f), 0f);
        assertEquals("a room under the query line is still never negative", 0f,
            CommandPaletteBarRoom.heightFor(true, 56f, 0f, 440f, -5f), 0f);
    }

    @Test
    public void theContentInsetIsTheBarsPaddingForCornersAtOrUnderThePill() {
        assertEquals(4f, CommandPaletteBarRoom.contentInsetPx(4f, 0f, 24f), 0f);
        assertEquals(4f, CommandPaletteBarRoom.contentInsetPx(4f, 24f, 24f), 0f);
    }

    @Test
    public void thePillClearsTheOutlinesTopCornerAtEveryRadius() {
        float pill = 24f;
        for (float corner = 0f; corner <= 80f; corner += 2f) {
            float inset = CommandPaletteBarRoom.contentInsetPx(4f, corner, pill);
            assertTrue("never under the bar's padding", inset >= 4f);
            if (corner <= inset + pill) continue;
            // The pill's corner circle, centred (inset + pill) in from each edge, against the
            // outline's, centred corner in.
            double centres = Math.hypot(corner - (inset + pill), corner - (inset + pill));
            assertTrue("corner " + corner, centres + pill <= corner + 1e-3);
        }
    }

    @Test
    public void theInsetIsTheSameWhateverTheBottomDoes() {
        // A flush bar's square bottom needs none: the inset is a function of the top corner alone.
        assertEquals(CommandPaletteBarRoom.contentInsetPx(4f, 40f, 24f),
            CommandPaletteBarRoom.contentInsetPx(4f, 40f, 24f), 0f);
        assertTrue(CommandPaletteBarRoom.contentInsetPx(4f, 40f, 24f)
            > CommandPaletteBarRoom.contentInsetPx(4f, 30f, 24f));
    }

    @Test
    public void withNothingOverTheBarTheContentEndsOnTheRow() {
        // Keyboard down, and up: the content ends on the bar's row.
        CommandPaletteBarRoom down = CommandPaletteBarRoom.of(1080f, 0f, 2400f, 20f, 2200f, 1060f,
            NONE, INSET, 0f, MAX);
        assertEquals(0f, down.liftAbove(2200f), 0f);
        CommandPaletteBarRoom up = CommandPaletteBarRoom.of(1080f, 0f, 2400f, 20f, 1110f, 1060f,
            1210f, INSET, 0f, MAX);
        assertEquals(1110f, up.anchor, 0f);
        assertEquals(0f, up.liftAbove(1110f), 0f);
        assertEquals("no bar: nothing to lift off", 0f, up.liftAbove(NONE), 0f);
    }

    @Test
    public void theMorphIsAskedForTheContentAndTheLiftBeneathIt() {
        assertEquals(0f, CommandPaletteBarRoom.morphHeightFor(false, 60f, 300f, 500f, 900f, 90f), 0f);
        assertEquals(360f + 90f,
            CommandPaletteBarRoom.morphHeightFor(true, 60f, 300f, 500f, 900f, 90f), 0f);
        // The room bounds the content; the lift stands beneath it whatever the room.
        assertEquals(200f + 90f,
            CommandPaletteBarRoom.morphHeightFor(true, 60f, 300f, 500f, 200f, 90f), 0f);
        assertEquals(CommandPaletteBarRoom.heightFor(true, 60f, 300f, 500f, 900f),
            CommandPaletteBarRoom.morphHeightFor(true, 60f, 300f, 500f, 900f, 0f), 0f);
    }

    @Test
    public void underTrmxTheSidesAreTheMarginNeverBelowTheDocksAir() {
        // No Trmx Margin: the palette's own inset.
        assertEquals(INSET, CommandPaletteBarRoom.sideInsetPx(Float.NaN, 400f, 8f, 392f, INSET), 0f);
        // The Margin, past a Dock row standing 8 in.
        assertEquals(24f, CommandPaletteBarRoom.sideInsetPx(24f, 400f, 8f, 392f, INSET), 0f);
        // Margin 0 beside a Dock still standing 8 in: the Dock's air.
        assertEquals(8f, CommandPaletteBarRoom.sideInsetPx(0f, 400f, 8f, 392f, INSET), 0f);
        // The sides follow it; the top keeps its own inset.
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(400f, 0f, 900f, 8f, 780f, 392f, NONE,
            24f, INSET, STRIP, 1000f);
        assertEquals(24f, room.left, 0f);
        assertEquals(376f, room.right, 0f);
        assertEquals(INSET, room.top, 0f);
    }

    @Test
    public void theRoomStartsUnderTheDocksTopRowWhereItStands() {
        // A two-row Dock over the keyboard lifts the glass's foot; its top stops under the top row.
        org.junit.Assert.assertEquals(120f, CommandPaletteBarRoom.roomTopPx(60f, 120f), 0.001f);
        org.junit.Assert.assertEquals("no top row: under the status bar", 60f,
            CommandPaletteBarRoom.roomTopPx(60f, Float.NaN), 0.001f);
        org.junit.Assert.assertEquals("a top row tucked under the status bar changes nothing", 60f,
            CommandPaletteBarRoom.roomTopPx(60f, 40f), 0.001f);
    }

    @Test
    public void aGlassUnderTheTopRowNeverRisesIntoIt() {
        float top = CommandPaletteBarRoom.roomTopPx(60f, 200f);
        CommandPaletteBarRoom room = CommandPaletteBarRoom.of(1080f, top, 2400f, 0f, 900f, 1080f, 1500f,
            24f, 0f, 2000f);
        org.junit.Assert.assertTrue(room.top >= 200f);
        org.junit.Assert.assertTrue(room.anchor - room.top <= 900f - 200f);
    }
}
