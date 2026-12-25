package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.graphics.RectF;
import android.os.Build;

import com.termux.app.controlbar.dock.DockBlock;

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
}
