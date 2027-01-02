package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** Status items on a group's plate keep clear of its round ends (CPU, memory and weather grouped). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class)
public class StatusItemCellsPlateTest {

    private static final float DELTA = 0.001f;
    private static final float PLATE = 38f;

    @Test
    public void itemsAtThePlatesEndsDrawInFromItsCorner() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.CPU, 0f, 0f, 50f, 40f);
        cells.add(DockBlock.MEMORY, 52f, 0f, 102f, 40f);
        cells.add(DockBlock.WEATHER, 104f, 0f, 154f, 40f);
        List<RectF> pills = new ArrayList<>();
        pills.add(new DockPlate(0f, 0f, 154f, 40f, 1, 2f));

        cells.padOnPlates(0, pills, 0, PLATE);

        float pad = DockPlate.endPadPx(PLATE / 2f);
        assertEquals(PLATE / 4f, pad, DELTA);
        assertEquals("the first item clears the start", pad, cells.get(0).drawn.left, DELTA);
        assertEquals(50f, cells.get(0).drawn.right, DELTA);
        assertEquals("the middle item keeps its cells", 52f, cells.get(1).drawn.left, DELTA);
        assertEquals(102f, cells.get(1).drawn.right, DELTA);
        assertEquals("the last item clears the end", 154f - pad, cells.get(2).drawn.right, DELTA);
        assertEquals("touch keeps the whole cell", 0f, cells.get(0).rect.left, DELTA);
    }

    /** The top row's last group: "100%" ran into its plate's round end. */
    @Test
    public void theLastItemInTheRowClearsAPlateThatStopsShortOfIt() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.MEMORY, 0f, 0f, 50f, 40f);
        cells.add(DockBlock.BATTERY, 52f, 0f, 106f, 40f);
        List<RectF> pills = new ArrayList<>();
        pills.add(new DockPlate(0f, 0f, 102f, 40f, 1, 2f));

        cells.padOnPlates(0, pills, 0, PLATE);

        assertEquals(102f - DockPlate.endPadPx(PLATE / 2f), cells.get(1).drawn.right, DELTA);
    }

    @Test
    public void anItemOffAnyPlateKeepsItsCells() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.CPU, 200f, 0f, 250f, 40f);
        List<RectF> pills = new ArrayList<>();
        pills.add(new DockPlate(0f, 0f, 154f, 40f, 1, 2f));

        cells.padOnPlates(0, pills, 0, PLATE);

        assertEquals(200f, cells.get(0).drawn.left, DELTA);
        assertEquals(250f, cells.get(0).drawn.right, DELTA);
    }

    /** A lone item on a plate wants both pads; one whose line is full takes only what it can spare. */
    @Test
    public void aFullItemTakesOnlyThePadItsRoomSpares() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.CPU, 0f, 0f, 40f, 40f);
        List<RectF> pills = new ArrayList<>();
        pills.add(new DockPlate(0f, 0f, 40f, 40f, 1, 2f));
        cells.padOnPlates(0, pills, 0, PLATE);
        StatusItemCells.Cell cell = cells.get(0);
        float pad = DockPlate.endPadPx(PLATE / 2f);
        assertEquals("alone on its plate: both ends", pad, cell.padStart, DELTA);
        assertEquals(pad, cell.padEnd, DELTA);

        assertEquals("the pad comes first: drawn clear of both ends", pad, cell.drawn.left, DELTA);
        assertEquals(40f - pad, cell.drawn.right, DELTA);
        assertEquals("its cells keep the whole span for touch", 0f, cell.rect.left, DELTA);
    }

    @Test
    public void aReadingOffAnyPlateGetsADisplayAndKeepsClearOfItsEdge() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.CPU, 0f, 0f, 50f, 40f);
        cells.add(DockBlock.CLOCK, 200f, 2f, 300f, 80f);
        cells.sizeLast(DockItem.block(DockBlock.CLOCK, 0, 1).withHeight(2), 1f);
        List<RectF> pills = new ArrayList<>();
        pills.add(new DockPlate(0f, 0f, 154f, 40f, 1, 2f));

        cells.placeWindows(0, pills, 0, 2f, 2f, false);
        cells.shapeWindows(PLATE, 12f, 6f);

        assertEquals("a grouped one stands on its group's", new RectF(), cells.get(0).window);
        RectF window = cells.get(1).window;
        assertEquals("as wide as its cells", 200f, window.left, DELTA);
        assertEquals(300f, window.right, DELTA);
        assertEquals(12f, cells.get(1).windowCorner, DELTA);
        RectF drawn = cells.get(1).drawn;
        assertEquals(200f + DockPlate.endPadPx(12f), drawn.left, DELTA);
        assertEquals(window.top + 6f, drawn.top, DELTA);
        assertEquals(window.bottom - 6f, drawn.bottom, DELTA);

        cells.shapeWindows(PLATE, 18f, 6f);
        assertEquals("the bar's corner is known after it is placed", 18f, cells.get(1).windowCorner, DELTA);
        assertEquals(200f + DockPlate.endPadPx(18f), cells.get(1).drawn.left, DELTA);
    }

    @Test
    public void downARailADisplayFillsItsColumn() {
        StatusItemCells cells = new StatusItemCells();
        cells.add(DockBlock.CLOCK, 0f, 0f, 90f, 200f);
        cells.sizeLast(DockItem.block(DockBlock.CLOCK, 0, 1).withHeight(2), 1f);
        cells.add(DockBlock.CPU, 90f, 0f, 134f, 200f);
        cells.sizeLast(DockItem.block(DockBlock.CPU, 0, 1), 1f);

        cells.placeWindows(0, new ArrayList<>(), 0, 0f, 2f, true);
        cells.shapeWindows(PLATE, 12f, 6f);

        StatusItemCells.Cell clock = cells.get(0);
        assertEquals("both its lines, and half a gap free at each side", new RectF(1f, 0f, 89f, 200f), clock.window);
        assertEquals("what fills them stands in from the glass's edge", 7f, clock.drawn.left, DELTA);
        assertEquals(83f, clock.drawn.right, DELTA);
        StatusItemCells.Cell cpu = cells.get(1);
        assertEquals("a gap from the next column's", new RectF(91f, 0f, 133f, 200f), cpu.window);
        assertEquals("a number keeps its whole cell to fit in", cpu.rect, cpu.drawn);
    }
}
