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

    /** Ten 40 px cells from x 20; row 0 at y 110-160 holds Esc at 0 and a two-cell item at 3; row 2 at 165-215 is empty. */
    static Geometry geometry() {
        return new Geometry(new Box(0, 100, 440, 220), Arrays.asList(
            row(0, 110, 160, item(0, 0, 1, 110, 160), item(0, 3, 2, 110, 160)),
            row(2, 165, 215)));
    }

    static Row row(int index, int top, int bottom, Item... items) {
        List<Box> cells = new ArrayList<>();
        for (int i = 0; i < 10; i++) cells.add(new Box(20 + i * 40, top, 20 + (i + 1) * 40, bottom));
        return new Row(index, new Box(20, top, 420, bottom), 0, 1, cells, Arrays.asList(items));
    }

    static Item item(int row, int first, int width, int top, int bottom) {
        return new Item(DockEdit.Spot.of(row, 0, first), new Box(20 + first * 40, top, 20 + (first + width) * 40, bottom), width);
    }

    private final DockEditorGestures gestures = new DockEditorGestures(24f, 16f);

    @Test
    public void findsItemsCellsRowHandlesAndOutside() {
        Geometry g = geometry();
        Target esc = gestures.hit(g, Selection.NONE, 45, 130);
        assertEquals(Kind.ITEM, esc.kind);
        assertEquals(DockEdit.Spot.of(0, 0, 0), esc.item.spot);
        Target wide = gestures.hit(g, Selection.NONE, 185, 130);
        assertEquals(DockEdit.Spot.of(0, 0, 3), wide.item.spot);
        assertEquals(4, wide.cell);
        Target empty = gestures.hit(g, Selection.NONE, 300, 190);
        assertEquals(Kind.EMPTY_CELL, empty.kind);
        assertEquals(2, empty.row);
        assertEquals(7, empty.cell);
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
        Selection one = Selection.item(DockEdit.Spot.of(0, 0, 3));
        assertEquals(Kind.HANDLE_LEFT, gestures.hit(g, one, 142, 130).kind);
        assertEquals(Kind.HANDLE_RIGHT, gestures.hit(g, one, 215, 130).kind);
        // Two selected: no handles.
        Selection two = Selection.items(Arrays.asList(DockEdit.Spot.of(0, 0, 3), DockEdit.Spot.of(0, 0, 0)));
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
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 3)), DockEditorGestures.tap(one, wide));
        Selection two = DockEditorGestures.addTo(one, wide);
        assertEquals(2, two.items.size());
        assertEquals(Selection.item(DockEdit.Spot.of(0, 0, 3)), DockEditorGestures.tap(two, wide));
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
        assertEquals(Arrays.asList(DockEdit.Spot.of(0, 0, 0), DockEdit.Spot.of(0, 0, 3)),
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
        Selection wide = Selection.item(DockEdit.Spot.of(0, 0, 3));
        assertEquals(Drag.RESIZE_RIGHT, DockEditorGestures.dragOf(gestures.hit(g, wide, 215, 130), false));
    }

    @Test
    public void dropsKeepTheGrabOffsetAndStayInTheGrid() {
        Geometry g = geometry();
        Item wide = g.item(DockEdit.Spot.of(0, 0, 3));
        // Grabbed by its second cell, let go over cell 8 of row 2: lands at 7.
        assertEquals("Drop{2/0/7}", DockEditorGestures.drop(g, wide, 4, 355, 190).toString());
        // Past the right end: kept inside (8 is the last first cell for two cells).
        assertEquals("Drop{2/0/8}", DockEditorGestures.drop(g, wide, 3, 430, 190).toString());
        // Below every row: the nearest row.
        assertEquals(2, DockEditorGestures.drop(g, wide, 3, 100, 400).row);
        assertNull(DockEditorGestures.drop(Geometry.EMPTY, wide, 3, 100, 100));
    }

    @Test
    public void aTallItemLandsWithTheLineItWasHeldByUnderTheFinger() {
        // Row 0: two lines at 110-210 holding a two-line item at cell 0; row 1: two lines at 215-315.
        List<Box> upper = new ArrayList<>();
        List<Box> lower = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            upper.add(new Box(20 + i * 40, 110, 20 + (i + 1) * 40, 210));
            lower.add(new Box(20 + i * 40, 215, 20 + (i + 1) * 40, 315));
        }
        Item tall = new Item(DockEdit.Spot.of(0, 0, 0), new Box(20, 110, 60, 210), 1, 2);
        Geometry g = new Geometry(new Box(0, 100, 440, 320), Arrays.asList(
            new Row(0, new Box(20, 110, 420, 210), 0, 1, upper, Arrays.asList(tall), 2),
            new Row(1, new Box(20, 215, 420, 315), 0, 1, lower, Arrays.<Item>asList(), 2)));
        // Held by its lower line, let go over the lower line: its top lands on the first line.
        DockEditorGestures.Drop drop = DockEditorGestures.drop(g, tall, 0, 1, 145, 290);
        assertEquals(1, drop.row);
        assertEquals(3, drop.first);
        assertEquals(0, drop.line);
        // Held by its upper line over the lower line: its top lands there (the model refuses it).
        assertEquals(1, DockEditorGestures.drop(g, tall, 0, 0, 145, 290).line);
        // Never above the row's first line.
        assertEquals(0, DockEditorGestures.drop(g, tall, 0, 1, 145, 230).line);
        assertEquals("Drop{1/0/3 line 1}", DockEditorGestures.drop(g, tall, 0, 0, 145, 290).toString());
    }

    @Test
    public void aHeldButtonLandsOnTheCellUnderTheFinger() {
        Geometry g = geometry();
        // Over cell 7 of row 2 (x 300 is cell 7): that cell, whether or not the model will accept it.
        assertEquals("Drop{2/0/7}", DockEditorGestures.place(g, 1, 320, 190).toString());
        // Over an occupied cell: still that cell (the model says no or swaps).
        assertEquals("Drop{0/0/0}", DockEditorGestures.place(g, 1, 45, 130).toString());
        // Two cells wide at the right end: kept inside the grid.
        assertEquals("Drop{2/0/8}", DockEditorGestures.place(g, 2, 415, 190).toString());
        // Between the rows' bounds but inside the card: the nearest row.
        assertEquals(0, DockEditorGestures.place(g, 1, 100, 105).row);
    }

    @Test
    public void aHeldButtonOutsideTheDockLandsNowhere() {
        Geometry g = geometry();
        assertNull(DockEditorGestures.place(g, 1, 200, 50));
        assertNull(DockEditorGestures.place(g, 1, 500, 130));
        assertNull(DockEditorGestures.place(Geometry.EMPTY, 1, 200, 130));
    }

    @Test
    public void barHandlesGiveWholeCells() {
        Geometry g = geometry();
        Item wide = g.item(DockEdit.Spot.of(0, 0, 3));
        assertEquals("Span{3+4}", DockEditorGestures.resize(g, wide, false, 283).toString());
        assertEquals("Span{3+1}", DockEditorGestures.resize(g, wide, false, 20).toString());
        assertEquals("Span{1+4}", DockEditorGestures.resize(g, wide, true, 62).toString());
        assertEquals("Span{4+1}", DockEditorGestures.resize(g, wide, true, 400).toString());
    }

    @Test
    public void rowHandlesDropOnTheNearestRow() {
        Geometry g = geometry();
        assertEquals(2, DockEditorGestures.rowAt(g, 0, 300));
        assertEquals(0, DockEditorGestures.rowAt(g, 2, 120));
        assertEquals(0, DockEditorGestures.rowAt(Geometry.EMPTY, 0, 120));
    }
}
