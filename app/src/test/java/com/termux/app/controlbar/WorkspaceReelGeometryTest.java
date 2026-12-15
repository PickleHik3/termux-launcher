package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The reel's numbers against the prototypes' formulas, worked by hand: R sin(49 d), the 170
 * perspective at depth R (cos - 1), opacity max(0, 1 - |d| / 1.8) ^ 1.25, 27 px per station, end
 * resistance 0.18 and 0.21 per 60 Hz frame.
 */
public class WorkspaceReelGeometryTest {
    private static final float EPS = 1e-3f;

    @Test
    public void shapeFollowsTheBlocksCellsAndLines() {
        assertEquals(WorkspaceReelGeometry.Shape.SQUARE, WorkspaceReelGeometry.shapeOf(41f, 1));
        assertEquals(WorkspaceReelGeometry.Shape.WIDE, WorkspaceReelGeometry.shapeOf(82f, 1));
        assertEquals("with room for words the place in front is named", WorkspaceReelGeometry.Shape.NAME, WorkspaceReelGeometry.shapeOf(110f, 1));
        assertEquals(WorkspaceReelGeometry.Shape.NAME, WorkspaceReelGeometry.shapeOf(400f, 1));
        assertTrue("the named reel turns up and down too", WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.NAME, false));
        assertEquals("at rest a line shows no neighbour", 0f, WorkspaceReelGeometry.neighbourShare(2f), 0f);
        assertEquals("in a turn it shows them", 1f, WorkspaceReelGeometry.neighbourShare(2.5f), 0f);
        assertEquals(0.4f, WorkspaceReelGeometry.neighbourShare(1.9f), 1e-4f);
        assertTrue(WorkspaceReelGeometry.oneLine(WorkspaceReelGeometry.Shape.SQUARE));
        assertTrue(!WorkspaceReelGeometry.oneLine(WorkspaceReelGeometry.Shape.TALL));
        assertEquals(WorkspaceReelGeometry.Shape.TALL, WorkspaceReelGeometry.shapeOf(164f, 2));
        assertEquals(WorkspaceReelGeometry.Shape.COLUMN, WorkspaceReelGeometry.shapeOf(41f, 3));
        assertEquals(WorkspaceReelGeometry.Shape.COLUMN, WorkspaceReelGeometry.shapeOf(123f, 4));
        assertEquals(WorkspaceReelGeometry.Shape.TALL, WorkspaceReelGeometry.shapeOf(41f, 2));
        assertEquals(WorkspaceReelGeometry.Shape.TALL, WorkspaceReelGeometry.shapeOf(123f, 2));
    }

    @Test
    public void designSizesAndRadii() {
        assertEquals(40f, WorkspaceReelGeometry.Shape.SQUARE.width, 0f);
        assertEquals(76f, WorkspaceReelGeometry.Shape.WIDE.width, 0f);
        assertEquals(40f, WorkspaceReelGeometry.Shape.WIDE.height, 0f);
        assertEquals(76f, WorkspaceReelGeometry.Shape.TALL.height, 0f);
        assertEquals(23f, WorkspaceReelGeometry.Shape.SQUARE.radius, 0f);
        assertEquals("turning up and down as the square one", 23f, WorkspaceReelGeometry.Shape.WIDE.radius, 0f);
        assertEquals(34f, WorkspaceReelGeometry.Shape.TALL.radius, 0f);
    }

    @Test
    public void unitScalesBySideAndNeverOutgrowsTheRoom() {
        assertEquals(1f, WorkspaceReelGeometry.unitPx(WorkspaceReelGeometry.Shape.SQUARE, 40f, 40f), EPS);
        // 80 px tall line: twice the design; the wide reel needs 152 px of room for it.
        assertEquals(2f, WorkspaceReelGeometry.unitPx(WorkspaceReelGeometry.Shape.WIDE, 200f, 80f), EPS);
        assertEquals(1f, WorkspaceReelGeometry.unitPx(WorkspaceReelGeometry.Shape.WIDE, 76f, 80f), EPS);
        assertEquals(0.5f, WorkspaceReelGeometry.unitPx(WorkspaceReelGeometry.Shape.TALL, 20f, 500f), EPS);
    }

    @Test
    public void axisByShape() {
        assertTrue(WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.TALL, true));
        assertTrue("the wide reel turns up and down too", WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.WIDE, false));
        assertTrue(WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.SQUARE, false));
        assertFalse(WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.SQUARE, true));
    }

    @Test
    public void cylinderNumbersAtOneStation() {
        // sin 49 = 0.754710, cos 49 = 0.656059
        assertEquals(0f, WorkspaceReelGeometry.offset(0f, 23f), EPS);
        assertEquals(17.358f, WorkspaceReelGeometry.offset(1f, 23f), EPS);
        assertEquals(-17.358f, WorkspaceReelGeometry.offset(-1f, 23f), EPS);
        assertEquals(25.660f, WorkspaceReelGeometry.offset(1f, 34f), EPS);
        // 170 / (170 + 23 * (1 - cos 49))
        assertEquals(0.95554f, WorkspaceReelGeometry.depthScale(1f, 23f), EPS);
        assertEquals(1f, WorkspaceReelGeometry.depthScale(0f, 23f), 0f);
        assertEquals(0.62690f, WorkspaceReelGeometry.alongScale(1f, 23f), EPS);
        assertEquals(WorkspaceReelGeometry.depthScale(1f, 34f), WorkspaceReelGeometry.crossScale(1f, 34f), 0f);
    }

    @Test
    public void opacityFadesAndHidesPastOnePointEight() {
        assertEquals(1f, WorkspaceReelGeometry.alpha(0f), 0f);
        assertEquals(0.36279f, WorkspaceReelGeometry.alpha(1f), EPS);
        assertEquals(WorkspaceReelGeometry.alpha(1f), WorkspaceReelGeometry.alpha(-1f), 0f);
        assertEquals(0f, WorkspaceReelGeometry.alpha(1.8f), EPS);
        assertEquals(0f, WorkspaceReelGeometry.alpha(2.5f), 0f);
        assertTrue(WorkspaceReelGeometry.visible(1.8f));
        assertFalse(WorkspaceReelGeometry.visible(1.81f));
        assertFalse(WorkspaceReelGeometry.visible(-1.81f));
    }

    @Test
    public void edgeFadeCoversTheOuterTwentyThreePercent() {
        assertEquals(0f, WorkspaceReelGeometry.edgeFade(0f), 0f);
        assertEquals(0.5f, WorkspaceReelGeometry.edgeFade(0.115f), EPS);
        assertEquals(1f, WorkspaceReelGeometry.edgeFade(0.23f), EPS);
        assertEquals(1f, WorkspaceReelGeometry.edgeFade(0.5f), 0f);
        assertEquals(0.5f, WorkspaceReelGeometry.edgeFade(0.885f), EPS);
        assertEquals(0f, WorkspaceReelGeometry.edgeFade(1f), 0f);
    }

    @Test
    public void tapHitsTheFrontAndNeighboursOnly() {
        float r = 23f;
        float half = WorkspaceReelGeometry.STATION_HEIGHT / 2f;
        assertEquals(2, WorkspaceReelGeometry.stationAt(0f, 2f, 7, r, half, 1));
        // the next station's centre is 17.358 below, its box 14 * 0.6269 = 8.78 half
        assertEquals(3, WorkspaceReelGeometry.stationAt(17.358f, 2f, 7, r, half, 1));
        assertEquals(1, WorkspaceReelGeometry.stationAt(-17.358f, 2f, 7, r, half, 1));
        // mirrored order: the next station is on the other side
        assertEquals(3, WorkspaceReelGeometry.stationAt(-17.358f, 2f, 7, r, half, -1));
        assertEquals(-1, WorkspaceReelGeometry.stationAt(40f, 2f, 7, r, half, 1));
        // no station before Home
        assertEquals(-1, WorkspaceReelGeometry.stationAt(-17.358f, 0f, 7, r, half, 1));
    }

    @Test
    public void dragMovesTwentySevenPxPerStationWithEndResistance() {
        assertEquals(2f, WorkspaceReelGeometry.dragPosition(1f, -27f, 7, 1), EPS);
        assertEquals(0.5f, WorkspaceReelGeometry.dragPosition(1f, 13.5f, 7, 1), EPS);
        // mirrored: the same travel goes the other way
        assertEquals(1.5f, WorkspaceReelGeometry.dragPosition(1f, 13.5f, 7, -1), EPS);
        // past Home: one station of finger is 0.18 of a station
        assertEquals(-0.18f, WorkspaceReelGeometry.dragPosition(0f, 27f, 7, 1), EPS);
        // past the last of seven (index 6): two stations over are 0.36
        assertEquals(6.36f, WorkspaceReelGeometry.dragPosition(6f, -54f, 7, 1), EPS);
        assertEquals(0, WorkspaceReelGeometry.release(-0.18f, 7));
        assertEquals(6, WorkspaceReelGeometry.release(6.36f, 7));
        assertEquals(3, WorkspaceReelGeometry.release(2.6f, 7));
        assertEquals(0, WorkspaceReelGeometry.release(0.4f, 1));
    }

    @Test
    public void settleTakesTwentyOnePercentPerSixtyHertzFrame() {
        float frame = WorkspaceReelGeometry.FRAME_MS;
        assertEquals(0.21f, WorkspaceReelGeometry.settle(0f, 1f, frame), EPS);
        // two frames of 60 Hz are one frame of 30 Hz: the same distance
        float twice = WorkspaceReelGeometry.settle(WorkspaceReelGeometry.settle(0f, 1f, frame), 1f, frame);
        assertEquals(twice, WorkspaceReelGeometry.settle(0f, 1f, 2f * frame), EPS);
        assertEquals(1f - 0.79f * 0.79f, twice, EPS);
        // no time, no move; lands exactly when close
        assertEquals(0f, WorkspaceReelGeometry.settle(0f, 1f, 0f), 0f);
        assertEquals(1f, WorkspaceReelGeometry.settle(0.9995f, 1f, 1f), 0f);
        // backwards too
        assertEquals(0.79f, WorkspaceReelGeometry.settle(1f, 0f, frame), EPS);
    }

    @Test
    public void motionSettlesAndStopsAskingForFrames() {
        WorkspaceReelMotion motion = new WorkspaceReelMotion();
        motion.setCount(4);
        motion.front(1, true);
        assertFalse(motion.moving());
        motion.front(3, false);
        assertTrue(motion.moving());
        int frames = 0;
        while (motion.settle(WorkspaceReelGeometry.FRAME_MS)) frames++;
        assertTrue(frames > 5 && frames < 80);
        assertEquals(3f, motion.position(), 0f);
        assertFalse(motion.moving());
    }

    @Test
    public void motionDragChangesThePlaceOnlyOnRelease() {
        WorkspaceReelMotion motion = new WorkspaceReelMotion();
        motion.setCount(4);
        motion.front(1, true);
        motion.dragStart();
        motion.dragTo(-30f, 1);
        assertEquals(1f + 30f / 27f, motion.position(), EPS);
        // nothing is chosen while the finger is down
        assertEquals(1, motion.target());
        motion.front(1, true);
        assertEquals(1f + 30f / 27f, motion.position(), EPS);
        assertEquals(2, motion.release());
        assertTrue(motion.moving());
        while (motion.settle(WorkspaceReelGeometry.FRAME_MS)) { }
        assertEquals(2f, motion.position(), 0f);
    }

    @Test
    public void motionCountShrinkKeepsThePositionInside() {
        WorkspaceReelMotion motion = new WorkspaceReelMotion();
        motion.setCount(6);
        motion.front(5, true);
        motion.setCount(2);
        assertEquals(1, motion.target());
        assertEquals(1f, motion.position(), 0f);
        motion.setCount(0);
        assertEquals(1, motion.count());
        assertEquals(0f, motion.position(), 0f);
    }

    @Test
    public void motionCancelReturnsToTheFront() {
        WorkspaceReelMotion motion = new WorkspaceReelMotion();
        motion.setCount(5);
        motion.front(2, true);
        motion.dragStart();
        motion.dragTo(-60f, 1);
        motion.cancel(2);
        assertEquals(2, motion.target());
        assertTrue(motion.moving());
        motion.snap();
        assertEquals(2f, motion.position(), 0f);
    }

    @org.junit.Test public void aFlatRowOrColumnSharesItsLengthAlike() {
        assertEquals(0, WorkspaceReelGeometry.flatStationAt(0f, 300f, 3));
        assertEquals(0, WorkspaceReelGeometry.flatStationAt(99f, 300f, 3));
        assertEquals(1, WorkspaceReelGeometry.flatStationAt(100f, 300f, 3));
        assertEquals(2, WorkspaceReelGeometry.flatStationAt(300f, 300f, 3));
        assertEquals(-1, WorkspaceReelGeometry.flatStationAt(-1f, 300f, 3));
        assertEquals(-1, WorkspaceReelGeometry.flatStationAt(301f, 300f, 3));
        assertEquals(-1, WorkspaceReelGeometry.flatStationAt(10f, 300f, 0));
        org.junit.Assert.assertTrue(WorkspaceReelGeometry.Shape.ROW.flat());
        org.junit.Assert.assertFalse(WorkspaceReelGeometry.Shape.TALL.flat());
        org.junit.Assert.assertFalse(WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.ROW, false));
        org.junit.Assert.assertTrue(WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.COLUMN, true));
        org.junit.Assert.assertFalse("the square reel turns sideways under Beside",
            WorkspaceReelGeometry.vertical(WorkspaceReelGeometry.Shape.SQUARE, true));
    }
}
