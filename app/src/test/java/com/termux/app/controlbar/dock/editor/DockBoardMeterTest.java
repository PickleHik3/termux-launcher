package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/** Arrange's meter: the free cells of the rows that show, from the layout's occupancy. */
public class DockBoardMeterTest {

    private static DockItem key(String key, int first) {
        return DockItem.button(DockButton.of(DockAct.key(key)), first);
    }

    @Test
    public void countsTheFreeCellsOfTheRowsThatShow() {
        DockLayout layout = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("a", 0), key("b", 1), key("c", 3))),
            DockRow.of(DockRow.Show.ALWAYS, false, new ArrayList<>()),
            DockRow.of(DockRow.Show.TYPING, false, Collections.singletonList(key("d", 0)))));
        int cells = layout.cells();
        // Keyboard down: the first row's free cells and the whole empty row; the typing row hides.
        assertEquals((cells - 3) + cells, DockBoardMeter.freeCells(layout, false, 0));
        // Typing: the typing row shows too.
        assertEquals((cells - 3) + cells + (cells - 1), DockBoardMeter.freeCells(layout, true, 0));
    }

    @Test
    public void aWideItemTakesEveryCellItSpans() {
        DockLayout layout = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(com.termux.app.controlbar.dock.DockBlock.READINGS, 0, 3)))));
        assertEquals(layout.cells() - 3, DockBoardMeter.freeCells(layout, false, 0));
    }

    /**
     * Arrange's row numbers stand in their own gutter left of the cells: at every row height (the
     * Dock's 6 dp side pad before cell 0, as ControlBarView lays it), no number's box reaches into
     * cell 0; each box is at least a target tall and as wide as the room left of the cells allows,
     * up to a target.
     */
    @Test
    public void noRowNumbersBoxReachesIntoCellZeroAtAnyRowHeight() {
        float density = 2.625f;
        float target = 44 * density;
        int cardLeft = Math.round(8 * density);
        int cell0 = cardLeft + Math.round(6 * density);
        for (int heightDp = 16; heightDp <= 120; heightDp += 4) {
            int h = Math.round(heightDp * density);
            java.util.List<DockEditorStage.Box> cells = new ArrayList<>();
            for (int c = 0; c < 10; c++) cells.add(new DockEditorStage.Box(cell0 + c * 100, 300, cell0 + (c + 1) * 100, 300 + h));
            DockEditorStage.Row row = new DockEditorStage.Row(0, new DockEditorStage.Box(cell0, 300, cell0 + 1000, 300 + h),
                0, 1, cells, Collections.<DockEditorStage.Item>emptyList());
            float[] box = new float[4];
            DockBoardMeter.numberBox(row, 0f, target, box);
            DockEditorStage.Box first = cells.get(0);
            boolean intersects = box[0] < first.right && first.left < box[2] && box[1] < first.bottom && first.top < box[3];
            org.junit.Assert.assertFalse("row " + heightDp + " dp: the number's box is clear of cell 0", intersects);
            org.junit.Assert.assertTrue("at least a target tall", box[3] - box[1] >= target - 0.5f);
            assertEquals("as wide as the room left of the cells", cell0, box[2] - box[0], 0.5f);
            assertEquals("centred on the row", 300 + h / 2f, (box[1] + box[3]) / 2f, 0.5f);
        }
        // With room, the box is a target wide and still ends at cell 0.
        java.util.List<DockEditorStage.Box> cells = Collections.singletonList(new DockEditorStage.Box(400, 0, 500, 100));
        DockEditorStage.Row row = new DockEditorStage.Row(0, new DockEditorStage.Box(400, 0, 500, 100), 0, 1, cells,
            Collections.<DockEditorStage.Item>emptyList());
        float[] box = new float[4];
        DockBoardMeter.numberBox(row, 0f, target, box);
        assertEquals(400f - target, box[0], 0.01f);
        assertEquals(400f, box[2], 0.01f);
    }

    // ---- the size tag: above or below the selected item, on the side that covers nothing ----

    private static final float[] BOARD = {0f, 0f, 400f, 300f};
    private static final float CLEAR = 4f;
    private static final float TAG_W = 40f;
    private static final float TAG_H = 20f;

    /** The selected item in the middle row: 100..140 across, 100..140 down. */
    private static final float[] FRAME = {100f, 100f, 140f, 140f};

    @Test
    public void theTagStandsAboveWhenNothingIsThere() {
        float[] out = new float[4];
        DockBoardMeter.placeTag(FRAME, BOARD, CLEAR, TAG_W, TAG_H, new float[0], 0, out);
        assertEquals(100f - CLEAR - TAG_H, out[1], 0.01f);
        assertEquals(100f, out[0], 0.01f);
    }

    /** A neighbour's text above (the status block's battery): the tag goes below, where nothing is. */
    @Test
    public void theTagGoesBelowWhenANeighbourIsAbove() {
        float[] others = {60f, 60f, 200f, 90f};
        float[] out = new float[4];
        DockBoardMeter.placeTag(FRAME, BOARD, CLEAR, TAG_W, TAG_H, others, 1, out);
        assertEquals("below the frame", 140f + CLEAR, out[1], 0.01f);
        assertEquals(140f + CLEAR + TAG_H, out[3], 0.01f);
    }

    /** Neighbours on both sides: it overlaps above, where it stood before. */
    @Test
    public void theTagStaysAboveWhenNeitherSideIsFree() {
        float[] others = {60f, 60f, 200f, 90f, 60f, 150f, 200f, 180f};
        float[] out = new float[4];
        DockBoardMeter.placeTag(FRAME, BOARD, CLEAR, TAG_W, TAG_H, others, 2, out);
        assertEquals(100f - CLEAR - TAG_H, out[1], 0.01f);
    }

    /** No room above in the board's drawn part and a neighbour below: it keeps the old rule (below). */
    @Test
    public void theTagKeepsInsideTheBoard() {
        float[] frame = {100f, 10f, 140f, 50f};
        float[] out = new float[4];
        DockBoardMeter.placeTag(frame, BOARD, CLEAR, TAG_W, TAG_H, new float[0], 0, out);
        assertEquals("below: no room above", 50f + CLEAR, out[1], 0.01f);
        // At the board's right edge it slides in, its right on the edge.
        float[] edge = {380f, 100f, 400f, 140f};
        DockBoardMeter.placeTag(edge, BOARD, CLEAR, TAG_W, TAG_H, new float[0], 0, out);
        assertEquals(400f, out[2], 0.01f);
    }
}
