package com.termux.app.terminal.inappkeyboard.places;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.termux.app.terminal.inappkeyboard.places.PlacesDockModel.Cell;
import com.termux.app.terminal.inappkeyboard.places.PlacesDockModel.Input;
import com.termux.app.terminal.inappkeyboard.places.PlacesDockModel.Place;

import org.junit.Test;

import java.util.Arrays;

public class PlacesDockLayoutTest {

    @Test public void capacityIsWholeCellsAboveTheGlyphRow() {
        // 400 tall, 10 padding top and bottom, 50 per cell: 380 inside, one is the glyph row.
        assertEquals(6, PlacesDockLayout.capacity(400f, 50f, 10f));
        assertEquals(0, PlacesDockLayout.capacity(60f, 50f, 10f));
        assertEquals(0, PlacesDockLayout.capacity(10f, 50f, 10f));
        assertEquals(0, PlacesDockLayout.capacity(400f, 0f, 10f));
    }

    @Test public void heightForRoundTripsThroughCapacity() {
        float h = PlacesDockLayout.heightFor(5, 48f, 8f);
        assertEquals(5, PlacesDockLayout.capacity(h, 48f, 8f));
    }

    @Test public void cellsStandInFourEvenColumnsFromTheBottom() {
        PlacesDockLayout layout = new PlacesDockLayout(400f, 300f, 50f, 10f);
        assertEquals(95f, layout.columnWidth(), 0.001f);
        assertEquals(10f, layout.left(0), 0.001f);
        assertEquals(105f, layout.left(1), 0.001f);
        assertEquals(240f, layout.top(0), 0.001f);
        assertEquals(190f, layout.top(1), 0.001f);
    }

    @Test public void hitTestFindsGlyphWindowsAndNothing() {
        Input in = new Input();
        in.homePageIds = Arrays.asList(1);
        in.terminalPageId = 3;
        in.terminalWindowLabels = Arrays.asList("zsh", "vim");
        in.currentPlace = Place.HOME;
        in.currentPageId = 1;
        PlacesDockModel model = PlacesDockModel.build(in);
        PlacesDockLayout layout = new PlacesDockLayout(400f, 300f, 50f, 10f);

        Cell glyph = layout.cellAt(model, 150f, 260f);
        assertSame(model.column(Place.TERMINAL).glyph, glyph);
        Cell first = layout.cellAt(model, 150f, 210f);
        assertSame(model.column(Place.TERMINAL).cells.get(0), first);
        Cell second = layout.cellAt(model, 150f, 160f);
        assertSame(model.column(Place.TERMINAL).cells.get(1), second);
        // Above the column's last cell, over another column with no window cells, the padding and
        // outside the dock.
        assertNull(layout.cellAt(model, 150f, 100f));
        assertNull(layout.cellAt(model, 50f, 210f));
        assertNull(layout.cellAt(model, 150f, 295f));
        assertNull(layout.cellAt(model, 5f, 260f));
        assertNull(layout.cellAt(model, 150f, -5f));
        assertSame(model.column(Place.HOME).glyph, layout.cellAt(model, 20f, 245f));
    }

    @Test public void rowAndColumnOfACell() {
        Input in = new Input();
        in.terminalWindowLabels = Arrays.asList("zsh", "vim");
        PlacesDockModel model = PlacesDockModel.build(in);
        Cell vim = model.column(Place.TERMINAL).cells.get(1);
        assertEquals(1, PlacesDockLayout.columnOf(vim));
        assertEquals(2, PlacesDockLayout.rowOf(model, vim));
        assertEquals(0, PlacesDockLayout.rowOf(model, model.column(Place.TERMINAL).glyph));
    }
}
