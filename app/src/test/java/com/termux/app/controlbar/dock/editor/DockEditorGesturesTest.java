package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockEdit;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Drag;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Kind;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Selection;
import com.termux.app.controlbar.dock.editor.DockEditorGestures.Target;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Box;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Geometry;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Item;
import com.termux.app.controlbar.dock.editor.DockEditorStage.Row;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DockEditorGesturesTest {

    /** One cell of the ten 40 px cells these geometries draw, in units. */
    static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    /** Ten 40 px cells from x 20; row 0 at y 110-160 holds Esc at 0 and a two-cell item at 3; row 2 at 165-215 is empty. */
    static Geometry geometry() {
        return new Geometry(new Box(0, 100, 440, 220), Arrays.asList(
            row(0, 110, 160, item(0, 0, 1, 110, 160), item(0, 3, 2, 110, 160)),
            row(2, 165, 215)));
    }

    static Row row(int index, int top, int bottom, Item... items) {
        return new Row(index, new Box(20, top, 420, bottom), 0, 1, Arrays.asList(items));
    }

    static Item item(int row, int first, int width, int top, int bottom) {
        return new Item(DockEdit.Spot.of(row, 0, first * C), new Box(20 + first * 40, top, 20 + (first + width) * 40, bottom), width * C);
    }

    private final DockEditorGestures gestures = new DockEditorGestures(24f, 16f);

    @Test
    public void findsItemsCellsRowHandlesAndOutside() {
        Geometry g = geometry();
        Target esc = gestures.hit(g, Selection.NONE, 45, 130);
        assertEquals(Kind.ITEM, esc.kind);
        assertEquals(DockEdit.Spot.of(0, 0, 0), esc.item.spot);
        Target wide = gestures.hit(g, Selection.NONE, 185, 130);
        assertEquals(DockEdit.Spot.of(0, 0, 3 * C), wide.item.spot);
        assertEquals(DockEditorGestures.cellAt(g.row(0), 185), wide.cell);
        assertTrue("the unit is in the item", wide.cell >= 3 * C && wide.cell < 5 * C);
        Target empty = gestures.hit(g, Selection.NONE, 300, 190);
        assertEquals(Kind.EMPTY_CELL, empty.kind);
        assertEquals(2, empty.row);
        assertEquals(DockEditorGestures.cellAt(g.row(2), 300), empty.cell);
        assertTrue(empty.cell >= 7 * C && empty.cell < 8 * C);
        assertEquals(Kind.ROW_HANDLE, gestures.hit(g, Selection.NONE, 8, 190).kind);
        assertEquals(2, gestures.hit(g, Selection.NONE, 8, 190).row);
        assertEquals(Kind.CARD, gestures.hit(g, Selection.NONE, 200, 105).kind);
        assertEquals(Kind.OUTSIDE, gestures.hit(g, Selection.NONE, 200, 50).kind);
        assertEquals(Kind.OUTSIDE, gestures.hit(Geometry.EMPTY, Selection.NONE, 200, 130).kind);
    }

    @Test
    public void aNarrowSelectedItemsBodyStaysItsOwnBetweenItsEdgeBoxes() {
        // Boxes of 48 px reach 24 px each side of an edge: on a 40 px item they would cover the body.
        DockEditorGestures wide = new DockEditorGestures(48f, 16f);
        Geometry g = geometry();
        Selection esc = Selection.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals("the middle is the body: a hold there carries", Kind.ITEM, wide.hit(g, esc, 40, 130).kind);
        assertEquals(Kind.HANDLE_LEFT, wide.hit(g, esc, 24, 130).kind);
        assertEquals(Kind.HANDLE_RIGHT, wide.hit(g, esc, 56, 130).kind);
        assertEquals("outside the item the box still reaches", Kind.HANDLE_LEFT, wide.hit(g, esc, 5, 130).kind);
    }

    @Test
    public void aSmallSelectedItemsBodyWinsTheCentreOverTheCornerBox() {
        DockEditorGestures full = new DockEditorGestures(48f, 16f, 44f, false);
        Geometry g = geometry();
        Selection esc = Selection.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals("a press on the body low in the item carries", Kind.ITEM, full.hit(g, esc, 40, 150).kind);
        assertEquals("the corner itself resizes", Kind.HANDLE_CORNER, full.hit(g, esc, 58, 158).kind);
        assertEquals("out past the corner still does", Kind.HANDLE_CORNER, full.hit(g, esc, 75, 175).kind);
    }

    @Test
    public void theSelectedItemsHandlesComeFirst() {
        Geometry g = geometry();
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        assertEquals(Kind.HANDLE_LEFT, gestures.hit(g, one, 142, 130).kind);
        assertEquals(Kind.HANDLE_RIGHT, gestures.hit(g, one, 215, 130).kind);
        // Two selected: no handles.
        Selection two = Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 3 * C), DockEdit.Spot.of(0, 0, 0)));
        assertEquals(Kind.ITEM, gestures.hit(g, two, 142, 130).kind);
    }

    @Test
    public void tapsSelectAddDeselectAndClear() {
        Geometry g = geometry();
        Target esc = gestures.hit(g, Selection.NONE, 45, 130);
        Target wide = gestures.hit(g, Selection.NONE, 185, 130);
        Selection one = DockEditorGestures.tap(Selection.NONE, esc);
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 0)), one);
        // A tap on another item moves the selection to it alone.
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 3 * C)), DockEditorGestures.tap(one, wide));
        Selection two = DockEditorGestures.addTo(one, wide);
        assertEquals(2, two.items.size());
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 3 * C)), DockEditorGestures.tap(two, wide));
        assertTrue(DockEditorGestures.tap(one, esc).isEmpty());
        assertTrue(DockEditorGestures.tap(one, gestures.hit(g, one, 300, 190)).isEmpty());
        Selection row = DockEditorGestures.tap(one, gestures.hit(g, one, 8, 190));
        assertEquals(Selection.row(2), row);
        assertTrue(DockEditorGestures.tap(row, gestures.hit(g, row, 8, 190)).isEmpty());
        assertEquals(one, DockEditorGestures.tap(one, gestures.hit(g, one, 200, 50)));
    }

    @Test
    public void aLongPressAddsAnItemOnlyWhileItemsAreSelected() {
        Geometry g = geometry();
        Target esc = gestures.hit(g, Selection.NONE, 45, 130);
        Target wide = gestures.hit(g, Selection.NONE, 185, 130);
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 3 * C)),
            DockEditorGestures.addTo(one, wide).items);
        assertEquals(one, DockEditorGestures.addTo(one, esc));
        assertEquals(Selection.NONE, DockEditorGestures.addTo(Selection.NONE, wide));
        assertEquals(Selection.row(2), DockEditorGestures.addTo(Selection.row(2), wide));
        assertEquals(one, DockEditorGestures.addTo(one, gestures.hit(g, one, 300, 190)));
    }

    @Test
    public void anItemIsCarriedOnlyOnceHeldWhateverTheSelection() {
        Geometry g = geometry();
        Target esc = gestures.hit(g, Selection.NONE, 45, 130);
        // Without the hold a drag on an item, selected or not, moves nothing.
        assertEquals(Drag.NONE, DockEditorGestures.dragOf(esc, false));
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 0));
        assertEquals(Drag.NONE, DockEditorGestures.dragOf(gestures.hit(g, one, 45, 130), false));
        assertEquals(Drag.MOVE, DockEditorGestures.dragOf(esc, true));
        assertEquals(Drag.MOVE_ROW, DockEditorGestures.dragOf(gestures.hit(g, Selection.NONE, 8, 130), false));
        Selection wide = Selection.item(DockEdit.Spot.of(0, 0, 3 * C));
        assertEquals(Drag.RESIZE_RIGHT, DockEditorGestures.dragOf(gestures.hit(g, wide, 215, 130), false));
    }

    /** Where unit {@code unit} stands across the geometry's rows, px. */
    private static float px(int unit) {
        return 20 + unit * 400f / com.termux.app.controlbar.dock.DockLayout.UNITS;
    }

    @Test
    public void dropsKeepTheGrabOffsetAndStayInTheLine() {
        Geometry g = geometry();
        Item wide = g.item(DockEdit.Spot.of(0, 0, 3 * C));
        // Grabbed one cell in, with the finger over the middle of cell 8 of row 2: the item's first
        // unit is the finger's less the grab's offset, wherever in the unit grid that falls.
        DockEditorGestures.Drop drop = DockEditorGestures.drop(g, wide, 4 * C, px(8 * C + C / 2), 190);
        assertEquals(2, drop.row);
        assertEquals(g.row(2).unitAt(px(8 * C + C / 2)) - (4 * C - 3 * C), drop.first, SNAP);
        // Past the right end: kept inside the line.
        assertEquals(com.termux.app.controlbar.dock.DockLayout.UNITS - wide.width,
            DockEditorGestures.drop(g, wide, 3 * C, 430, 190).first);
        // Below every row: the nearest row.
        assertEquals(2, DockEditorGestures.drop(g, wide, 3 * C, 100, 400).row);
        assertNull(DockEditorGestures.drop(Geometry.EMPTY, wide, 3 * C, 100, 100));
    }

    /** How far from its place an edge may be moved by a click to its neighbour. */
    private static final int SNAP = DockEditorGestures.SNAP_UNITS;

    @Test
    public void anEdgeWithinTheSnapDistanceOfANeighbourLandsFlushAndOneBeyondItDoesNot() {
        Geometry g = geometry();
        Row row = g.row(0);
        int width = C;
        int wideStart = 3 * C;
        int wideEnd = 5 * C;
        // The left edge a little past the neighbour's end clicks to it.
        assertEquals(wideEnd, DockEditorGestures.settle(g, row, 0, 1, wideEnd + SNAP - 1, width, null));
        // The right edge a little short of the neighbour's start clicks to it.
        assertEquals(wideStart - width, DockEditorGestures.settle(g, row, 0, 1, wideStart - width - SNAP + 1, width, null));
        // One unit further it stays where it is put.
        assertEquals(wideEnd + SNAP + 1, DockEditorGestures.settle(g, row, 0, 1, wideEnd + SNAP + 1, width, null));
        // The line's ends and the edges of items in other rows click too.
        int units = com.termux.app.controlbar.dock.DockLayout.UNITS;
        assertEquals(units - width, DockEditorGestures.settle(g, row, 0, 1, units - width - SNAP + 1, width, null));
        assertEquals(0, DockEditorGestures.settle(g, row, 0, 1, 40, width, null));
        Row empty = g.row(2);
        assertEquals("flush with the item above", wideEnd, DockEditorGestures.settle(g, empty, 0, 1, wideEnd + 20, width, null));
        assertEquals("flush with the item above", wideStart - width,
            DockEditorGestures.settle(g, empty, 0, 1, wideStart - width - 20, width, null));
    }

    @Test
    public void anItemDroppedOnOthersSlidesIntoTheNearestFreeRoomItFits() {
        Geometry g = geometry();
        Row row = g.row(0);
        // Esc 0..C and the wide item 3C..5C: free are C..3C and 5C..the end. 1.7 cells wide, put
        // over the wide item's near half, it goes to the room before it (flush to its start)...
        int width = 17 * C / 10;
        assertEquals(3 * C - width, DockEditorGestures.settle(g, row, 0, 1, 2 * C + C / 2, width, null));
        // ...and put over its far half, to the room after it.
        assertEquals(5 * C, DockEditorGestures.settle(g, row, 0, 1, 4 * C - C / 2, width, null));
    }

    @Test
    public void anItemDroppedOnOneItemAsWideSwapsOntoIt() {
        Geometry g = geometry();
        Row row = g.row(0);
        int wide = 2 * C;
        // Well off the snap distance of its edges, but over the wide item and nothing else.
        assertEquals(3 * C, DockEditorGestures.settle(g, row, 0, 1, 3 * C + C / 2, wide, null));
        // An item not as wide does not swap: it slides to free room instead.
        int narrower = C + C / 2;
        int landed = DockEditorGestures.settle(g, row, 0, 1, 3 * C + C / 2, narrower, null);
        assertTrue(landed + narrower <= 3 * C || landed >= 5 * C);
    }

    /** Whether free room of {@code width} units starts within {@code width} of {@code at}. */
    private static boolean roomNear(Row row, int at, int width) {
        int units = com.termux.app.controlbar.dock.DockLayout.UNITS;
        for (int p = Math.max(0, at - width); p <= Math.min(units - width, at + width); p++) {
            boolean clear = true;
            for (Item item : row.items) {
                if (p < item.end() && item.spot.first < p + width) clear = false;
            }
            if (clear) return true;
        }
        return false;
    }

    @Test
    public void nothingLandsOnAnotherItemWhereFreeRoomFits() {
        Geometry g = geometry();
        Row row = g.row(0);
        int units = com.termux.app.controlbar.dock.DockLayout.UNITS;
        for (int width : new int[] {com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH, C, 3 * C / 2, 2 * C + 3, 4 * C}) {
            for (int first = -C; first <= units; first += 13) {
                int landed = DockEditorGestures.settle(g, row, 0, 1, first, width, null);
                assertTrue(width + "@" + first + " -> " + landed, landed >= 0 && landed + width <= units);
                for (Item item : row.items) {
                    boolean swap = item.width == width && landed == item.spot.first;
                    // An item with no free room within its own width stays where it was put and
                    // the edit is refused; that is the only way two may overlap here.
                    boolean overlaps = landed < item.end() && item.spot.first < landed + width;
                    if (!swap && overlaps && roomNear(row, landed, width)) {
                        throw new AssertionError(width + "@" + first + " -> " + landed + " lands on " + item.spot);
                    }
                }
            }
        }
    }

    @Test
    public void aHeldButtonLandsCentredUnderTheFingerAndSettled() {
        Geometry g = geometry();
        int width = C;
        // Over free room of row 2 (x of unit 7.5 cells): centred on the finger.
        DockEditorGestures.Drop drop = DockEditorGestures.place(g, width, px(7 * C + C / 2), 190);
        assertEquals(2, drop.row);
        assertEquals(7 * C + C / 2 - width / 2, drop.first, 3);
        // Over an occupied place it slides to the free room beside it, never onto the item.
        DockEditorGestures.Drop over = DockEditorGestures.place(g, width, px(3 * C + 80), 130);
        assertEquals(0, over.row);
        assertTrue(over.first >= C && over.first + width <= 3 * C);
        // Between the rows' bounds but inside the card: the nearest row.
        assertEquals(0, DockEditorGestures.place(g, width, 100, 105).row);
    }

    @Test
    public void aHeldButtonOutsideTheDockLandsNowhere() {
        Geometry g = geometry();
        assertNull(DockEditorGestures.place(g, C, 200, 50));
        assertNull(DockEditorGestures.place(g, C, 500, 130));
        assertNull(DockEditorGestures.place(Geometry.EMPTY, C, 200, 130));
    }

    @Test
    public void aBarHandleFollowsTheFingerAndNeverGoesUnderTheLeastNorPastANeighbourOrTheLineEnd() {
        Geometry g = geometry();
        int units = com.termux.app.controlbar.dock.DockLayout.UNITS;
        int least = com.termux.app.controlbar.dock.DockLayout.LEAST_WIDTH;
        Item wide = g.item(DockEdit.Spot.of(0, 0, 3 * C));
        Item esc = g.item(DockEdit.Spot.of(0, 0, 0));
        // Dragged far past its far end the right edge stops at the least width.
        DockEditorGestures.Span narrow = DockEditorGestures.resize(g, wide, false, px(0));
        assertEquals(3 * C, narrow.first);
        assertEquals(least, narrow.width);
        // Dragged far right it stops at the line's end (nothing stands to its right).
        assertEquals(units - 3 * C, DockEditorGestures.resize(g, wide, false, 600).width);
        // Esc's right edge stops at the wide item's start.
        assertEquals(3 * C, DockEditorGestures.resize(g, esc, false, 600).width);
        // The left edge stops at Esc's end, and at the least width the other way.
        assertEquals(C, DockEditorGestures.resize(g, wide, true, px(0)).first);
        DockEditorGestures.Span far = DockEditorGestures.resize(g, wide, true, 600);
        assertEquals(5 * C - least, far.first);
        assertEquals(least, far.width);
        // Within the snap distance of a neighbour's edge the edge clicks flush to it.
        assertEquals(C, DockEditorGestures.resize(g, wide, true, px(C + SNAP / 2)).first);
        // Free between: the edge follows the finger to the unit.
        int to = 2 * C - 17;
        DockEditorGestures.Span free = DockEditorGestures.resize(g, wide, true, px(to));
        assertEquals(g.row(0).unitAt(px(to)), free.first);
        assertEquals(5 * C - free.first, free.width);
    }

    @Test
    public void aTallItemLandsWithTheLineItWasHeldByUnderTheFinger() {
        // Row 0: two lines at 110-210 holding a two-line item at cell 0; row 1: two lines at 215-315.
        Item tall = new Item(DockEdit.Spot.of(0, 0, 0), new Box(20, 110, 60, 210), C, 2);
        Geometry g = new Geometry(new Box(0, 100, 440, 320), Arrays.asList(
            new Row(0, new Box(20, 110, 420, 210), 0, 1, Arrays.asList(tall), 2),
            new Row(1, new Box(20, 215, 420, 315), 0, 1, Arrays.<Item>asList(), 2)));
        // Held by its lower line, let go over the lower line: its top lands on the first line.
        DockEditorGestures.Drop drop = DockEditorGestures.drop(g, tall, 0, 1, 145, 290);
        assertEquals(1, drop.row);
        assertEquals(g.row(1).unitAt(145), drop.first, SNAP);
        assertEquals(0, drop.line);
        // Held by its upper line over the lower line: its top lands there (the model refuses it).
        assertEquals(1, DockEditorGestures.drop(g, tall, 0, 0, 145, 290).line);
        // Never above the row's first line.
        assertEquals(0, DockEditorGestures.drop(g, tall, 0, 1, 145, 230).line);
        assertEquals(1, DockEditorGestures.drop(g, tall, 0, 0, 145, 290).line);
    }

    @Test
    public void rowHandlesDropOnTheNearestRow() {
        Geometry g = geometry();
        assertEquals(2, DockEditorGestures.rowAt(g, 0, 300));
        assertEquals(0, DockEditorGestures.rowAt(g, 2, 120));
        assertEquals(0, DockEditorGestures.rowAt(Geometry.EMPTY, 0, 120));
    }
}
