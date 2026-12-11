package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Drag;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Hold;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Kind;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Size;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Dock board's gestures: hold then carry, the bin, the corner handle's size, off-Dock drops. */
public class DockEditorBoardGesturesTest {

    /** One cell of the ten 40 px cells these geometries draw, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private final DockEditorGestures ltr = new DockEditorGestures(24f, 16f, 44f, false);
    private final DockEditorGestures rtl = new DockEditorGestures(24f, 16f, 44f, true);

    /**
     * Card 0,100 to 440,330; ten 40 px cells from x 20. Row 0 (y 110-210, two lines of 50) holds a
     * tall item at cell 0 (two lines) and a one-line item at cell 3; row 1 (y 215-265, one line) is empty,
     * row 2 (y 270-320) too.
     */
    private static Geometry geometry() {
        Item tall = new Item(DockEdit.Spot.of(0, 0, 0), new Box(20, 110, 60, 210), C, 2);
        Item one = new Item(DockEdit.Spot.of(0, 0, 3 * C), new Box(140, 110, 220, 160), 2 * C, 1);
        return new Geometry(new Box(0, 100, 440, 330), Arrays.asList(
            row(0, 110, 210, 2, tall, one), row(1, 215, 265, 1), row(2, 270, 320, 1)));
    }

    private static Row row(int index, int top, int bottom, int lines, Item... items) {
        return new Row(index, new Box(20, top, 420, bottom), 0, 1, Arrays.asList(items), lines);
    }

    // ------------------------------------------------------------------ hold then carry

    @Test
    public void aTouchThatMovesBeforeTheHoldCarriesNothingEver() {
        Hold hold = DockEditorGestures.holdMoved(Hold.PRESSED, true);
        assertEquals(Hold.SPENT, hold);
        // The timer firing late, and further travel, change nothing.
        assertEquals(Hold.SPENT, DockEditorGestures.holdFired(hold));
        assertEquals(Hold.SPENT, DockEditorGestures.holdMoved(hold, true));
        assertFalse(DockEditorGestures.releaseAdds(hold));
    }

    @Test
    public void movementWithinSlopKeepsThePressAndTheHold() {
        assertEquals(Hold.PRESSED, DockEditorGestures.holdMoved(Hold.PRESSED, false));
        Hold held = DockEditorGestures.holdFired(Hold.PRESSED);
        assertEquals(Hold.HELD, held);
        assertEquals(Hold.HELD, DockEditorGestures.holdMoved(held, false));
    }

    @Test
    public void aHoldReleasedStillAddsAndAHoldThenTravelCarries() {
        Hold held = DockEditorGestures.holdFired(Hold.PRESSED);
        assertTrue(DockEditorGestures.releaseAdds(held));
        Hold carrying = DockEditorGestures.holdMoved(held, true);
        assertEquals(Hold.CARRYING, carrying);
        assertFalse(DockEditorGestures.releaseAdds(carrying));
        assertEquals(Hold.CARRYING, DockEditorGestures.holdMoved(carrying, true));
        assertFalse(DockEditorGestures.releaseAdds(Hold.PRESSED));
    }

    @Test
    public void onlyAnItemUnderAHeldFingerIsCarried() {
        Geometry g = geometry();
        DockEditorGestures.Target item = ltr.hit(g, Selection.NONE, 180, 130);
        assertEquals(Drag.NONE, DockEditorGestures.dragOf(item, false));
        assertEquals(Drag.MOVE, DockEditorGestures.dragOf(item, true));
        DockEditorGestures.Target empty = ltr.hit(g, Selection.NONE, 300, 240);
        assertEquals(Drag.NONE, DockEditorGestures.dragOf(empty, true));
    }

    // ------------------------------------------------------------------ bin and drop target

    @Test
    public void theBinStandsCentredAboveTheCardAndBelowItWhenThereIsNoRoom() {
        Geometry g = geometry();
        Box bin = DockEditorGestures.binBox(g, 76, 44, 14, 440);
        assertEquals(new Box(182, 42, 258, 86), bin);
        // The card at the top of the view: no room above, so under it.
        Geometry high = new Geometry(new Box(0, 10, 440, 100), g.rows);
        assertEquals(new Box(182, 114, 258, 158), DockEditorGestures.binBox(high, 76, 44, 14, 440));
        // Kept inside a narrow view.
        Geometry left = new Geometry(new Box(0, 100, 40, 200), g.rows);
        assertEquals(0, DockEditorGestures.binBox(left, 76, 44, 14, 60).left);
    }

    @Test
    public void aFingerOverTheBinIsOverItAndAnywhereElseIsNot() {
        Box bin = DockEditorGestures.binBox(geometry(), 76, 44, 14, 440);
        assertTrue(DockEditorGestures.overBin(bin, 200, 60));
        assertFalse(DockEditorGestures.overBin(bin, 200, 95));
        assertFalse(DockEditorGestures.overBin(bin, 300, 60));
        assertFalse(DockEditorGestures.overBin(null, 200, 60));
    }

    @Test
    public void aDropOffTheDockIsRefusedNotARemoval() {
        Geometry g = geometry();
        Item one = g.item(DockEdit.Spot.of(0, 0, 3 * C));
        assertNull(DockEditorGestures.carryDrop(g, one, 3, 0, 200, 40));
        assertNull(DockEditorGestures.carryDrop(g, one, 3, 0, 500, 240));
        assertNull(DockEditorGestures.carryDrop(Geometry.EMPTY, one, 3, 0, 200, 240));
        DockEditorGestures.Drop on = DockEditorGestures.carryDrop(g, one, 3, 0, 300, 240);
        assertNotNull(on);
        assertEquals(1, on.row);
    }

    // ------------------------------------------------------------------ corner handle

    @Test
    public void theCornerHandleStandsAtTheBottomRightAndWinsOverTheBarAndTheBody() {
        Geometry g = geometry();
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        // Right edge x 220, bottom y 160. The corner's 44 px box wins over the right bar where they meet.
        assertEquals(Kind.HANDLE_CORNER, ltr.hit(g, one, 218, 150).kind);
        assertEquals(Kind.HANDLE_CORNER, ltr.hit(g, one, 235, 175).kind);
        // Higher up the right edge the bar keeps its box; the left edge is the left bar.
        assertEquals(Kind.HANDLE_RIGHT, ltr.hit(g, one, 218, 125).kind);
        assertEquals(Kind.HANDLE_LEFT, ltr.hit(g, one, 142, 140).kind);
        // The body away from the corner is the item.
        assertEquals(Kind.ITEM, ltr.hit(g, one, 180, 130).kind);
        // Nobody selected, or two selected: no corner.
        assertEquals(Kind.ITEM, ltr.hit(g, Selection.NONE, 215, 150).kind);
    }

    @Test
    public void theCornerMirrorsToTheBottomLeftInRtl() {
        Geometry g = geometry();
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        assertEquals(Kind.HANDLE_CORNER, rtl.hit(g, one, 142, 150).kind);
        assertEquals(Kind.HANDLE_RIGHT, rtl.hit(g, one, 215, 150).kind);
        assertTrue(rtl.rtl());
        assertFalse(ltr.rtl());
    }

    @Test
    public void aGesturesObjectWithoutACornerBoxHasNone() {
        DockEditorGestures plain = new DockEditorGestures(24f, 16f);
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        assertEquals(Kind.HANDLE_RIGHT, plain.hit(geometry(), one, 218, 150).kind);
    }

    @Test
    public void aTapOnTheCornerHandleIsATapOnTheItemUnderIt() {
        Geometry g = geometry();
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        // Selected alone, a tap on its own handle deselects, as the bars do.
        assertTrue(DockEditorGestures.tap(one, ltr.hit(g, one, 218, 150)).isEmpty());
        assertEquals(Drag.RESIZE_CORNER, DockEditorGestures.dragOf(ltr.hit(g, one, 218, 150), false));
    }

    @Test
    public void theCornerGivesWholeCellsAndWholeLines() {
        Geometry g = geometry();
        Item tall = g.item(DockEdit.Spot.of(0, 0, 0));
        // Tall one (cell 0, two lines, line 0): dragged to the right edge of cell 2 and the second line.
        assertEquals(new Size(0, 3 * C, 2), DockEditorGestures.corner(g, tall, false, true, 138, 205));
        // Up to the first line: one line tall, whatever the width.
        assertEquals(new Size(0, 3 * C, 1), DockEditorGestures.corner(g, tall, false, true, 138, 130));
        // Past the row into the one under it: three lines (two of its own, one more).
        assertEquals(new Size(0, C, 3), DockEditorGestures.corner(g, tall, false, true, 60, 240));
        // A kind that is one line tall keeps its height, only the width follows.
        assertEquals(new Size(0, 3 * C, 2), DockEditorGestures.corner(g, tall, false, false, 138, 260));
        // Never less than the item's least width or a line tall.
        assertEquals(new Size(0, tall.least, 1), DockEditorGestures.corner(g, tall, false, true, 5, 100));
    }

    @Test
    public void theCornerReadsWithoutAllocatingGiveTheSameAnswerAsCorner() {
        Geometry g = geometry();
        Item tall = g.item(DockEdit.Spot.of(0, 0, 0));
        for (boolean left : new boolean[] {false, true}) {
            Size size = DockEditorGestures.corner(g, tall, left, true, 138, 205);
            assertTrue(size.is(DockEditorGestures.spanFirst(g, tall, left, 138),
                DockEditorGestures.spanWidth(g, tall, left, 138),
                DockEditorGestures.cornerHeight(g, tall, true, 205)));
        }
    }

    @Test
    public void aCarriedItemKeepsAllItsBoundsAboveTheFingerWhereverItWasGrabbed() {
        float gap = 16f;
        for (float height : new float[] {40f, 80f, 120f}) {
            for (float grab : new float[] {2f, height / 2f, height - 2f}) {
                float lift = DockEditorGestures.carryLift(height, grab, gap);
                float bottom = 500f - grab - lift + height;
                assertEquals("the item's bottom rides the named gap above the finger", 500f - gap, bottom, 0.001f);
            }
        }
    }

    @Test
    public void inRtlTheCornerMovesTheLeftEdge() {
        Geometry g = geometry();
        Item one = g.item(DockEdit.Spot.of(0, 0, 3 * C));
        // Cells 3-4 (x 140-220); the left edge dragged to x 100 (boundary 2): cells 2-4.
        Size size = DockEditorGestures.corner(g, one, true, true, 100, 155);
        assertEquals(2 * C, size.first);
        assertEquals(3 * C, size.width);
        assertEquals(1, size.height);
    }

    @Test
    public void heightAtCountsLinesThroughTheRowsBelow() {
        Geometry g = geometry();
        Item tall = g.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals(1, DockEditorGestures.heightAt(g, tall, 120));
        assertEquals(2, DockEditorGestures.heightAt(g, tall, 205));
        assertEquals(3, DockEditorGestures.heightAt(g, tall, 240));
        assertEquals(4, DockEditorGestures.heightAt(g, tall, 300));
        assertEquals(4, DockEditorGestures.heightAt(g, tall, 400));
        assertEquals(1, DockEditorGestures.heightAt(g, tall, 40));
    }

    @Test
    public void bottomOfFollowsHeightThroughTheRows() {
        Geometry g = geometry();
        Item tall = g.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals(160f, DockEditorGestures.bottomOf(g, tall, 1), 0.01f);
        assertEquals(210f, DockEditorGestures.bottomOf(g, tall, 2), 0.01f);
        assertEquals(265f, DockEditorGestures.bottomOf(g, tall, 3), 0.01f);
        assertEquals(320f, DockEditorGestures.bottomOf(g, tall, 4), 0.01f);
        assertEquals(320f, DockEditorGestures.bottomOf(g, tall, 9), 0.01f);
    }
}
