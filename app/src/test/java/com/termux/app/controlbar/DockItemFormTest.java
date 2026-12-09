package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.DockItemForm.Form;
import com.termux.app.controlbar.dock.DockBlock;

import org.junit.Test;

/** The size table of spec dock-items-by-size-2026-12-09, one row per step where the form changes. */
public class DockItemFormTest {

    @Test public void weatherByCellsAndLines() {
        assertEquals("one cell: glyph and temperature on one line", Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 1, 1));
        assertEquals(Form.GLYPH_LINE, DockItemForm.of(DockBlock.WEATHER, 3, 1));
        assertEquals(Form.WEATHER_LINE, DockItemForm.of(DockBlock.WEATHER, 4, 1));
        assertEquals(Form.STACK, DockItemForm.of(DockBlock.WEATHER, 1, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 2, 2));
        assertEquals(Form.BIG_STACK, DockItemForm.of(DockBlock.WEATHER, 3, 3));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 2));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 8, 2));
        assertEquals(Form.WEATHER_DETAIL, DockItemForm.of(DockBlock.WEATHER, 4, 3));
        assertEquals(Form.WEATHER_HOURS, DockItemForm.of(DockBlock.WEATHER, 5, 3));
    }

    @Test public void readingsByCellsAndLines() {
        for (DockBlock block : new DockBlock[] {DockBlock.CPU, DockBlock.MEMORY, DockBlock.GPU, DockBlock.BATTERY}) {
            assertEquals(Form.GLYPH_LINE, DockItemForm.of(block, 1, 1));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 2, 1));
            assertEquals(Form.METER_LINE, DockItemForm.of(block, 3, 1));
            assertEquals(Form.BARS_LINE, DockItemForm.of(block, 4, 1));
            assertEquals(Form.STACK, DockItemForm.of(block, 1, 3));
            assertEquals(Form.RING, DockItemForm.of(block, 2, 2));
            assertEquals(Form.RING, DockItemForm.of(block, 4, 3));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 2));
            assertEquals(Form.READING_DETAIL, DockItemForm.of(block, 5, 3));
        }
    }

    @Test public void theRestKeepTheirDrawingForNow() {
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.CLOCK, 4, 2));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.MEDIA, 5, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.NOTIFICATIONS, 1, 1));
        assertEquals(Form.PLAIN, DockItemForm.of(DockBlock.TEXT_SIZE, 1, 1));
    }
}
