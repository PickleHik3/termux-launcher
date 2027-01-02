package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.block;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockLayout;

import org.junit.Test;

/** Where cells and pills land along a row's axis, in px. */
public class DockGridTest {

    private static final float DELTA = 0.001f;

    private static void assertSpan(float from, float to, DockGrid.Span span) {
        assertEquals(from, span.from, DELTA);
        assertEquals(to, span.to, DELTA);
    }

    @Test
    public void tenCellsAcrossAWidthWithGaps() {
        // 1000 px with a 10 px gap: nine gaps leave 910 px, 91 px a cell.
        DockGrid grid = new DockGrid(0f, 1000f, 10f, 10);
        assertEquals(91f, grid.cellSize(), DELTA);
        assertSpan(0f, 91f, grid.span(0, 1));
        assertSpan(101f, 192f, grid.span(1, 1));
        assertSpan(909f, 1000f, grid.span(9, 1));
        // A wide item takes the gaps inside it.
        assertSpan(0f, 192f, grid.span(0, 2));
        assertSpan(202f, 899f, grid.span(2, 7));
        assertSpan(0f, 1000f, grid.span(0, 10));
    }

    @Test
    public void aRowThatStartsAwayFromZeroOffsetsEveryCell() {
        DockGrid grid = new DockGrid(40f, 440f, 0f, 4);
        assertSpan(40f, 140f, grid.span(0, 1));
        assertSpan(240f, 440f, grid.span(2, 2));
    }

    @Test
    public void aRailIsTheSameGridDownTheAxis() {
        // A column 520 px from top to bottom: a wide button becomes a tall one.
        DockGrid rail = new DockGrid(100f, 620f, 8f, 10);
        float cell = (520f - 72f) / 10f;
        assertEquals(cell, rail.cellSize(), DELTA);
        assertSpan(100f, 100f + cell, rail.span(0, 1));
        assertSpan(100f, 100f + 3 * cell + 16f, rail.span(0, 3));
        assertSpan(620f - cell, 620f, rail.span(9, 1));
        assertTrue(rail.span(0, 3).length() > rail.span(0, 1).length());
    }

    @Test
    public void anItemHasItsOwnSpan() {
        DockGrid grid = new DockGrid(0f, 100f, 0f, DockLayout.UNITS);
        assertEquals(grid.span(3 * DockTestKit.C, 2 * DockTestKit.C), grid.span(block(DockBlock.MARKS, 3, 2)));
    }

    @Test
    public void noCellsAreSizeless() {
        DockGrid grid = new DockGrid(0f, 100f, 4f, 0);
        assertEquals(0f, grid.cellSize(), DELTA);
        assertEquals(0f, new DockGrid(0f, 10f, 4f, 5).cellSize(), DELTA);
    }

    @Test
    public void shortAxisKeepsSpansWithinBounds() {
        DockGrid grid = new DockGrid(0f, 20f, 4f, 10);
        for (int cell = 0; cell < 10; cell++) {
            DockGrid.Span span = grid.span(cell, 1);
            assertTrue(span.from >= 0f - DELTA);
            assertTrue(span.to <= 20f + DELTA);
        }
        assertTrue(grid.span(0, 10).to <= 20f + DELTA);
    }

    /** Least lengths: New window 40, a deck of six that gives, a pill of three tools at 40 each. */
    private static float[] newDeckPill() {
        return new float[] {40f, 0f, 0f, 0f, 0f, 0f, 0f, 40f, 40f, 40f};
    }

    @Test
    public void aShortRailColumnKeepsEachGlyphsRoomAndTheDeckGives() {
        // 10 cells in 300 px with no gaps: 30 px each, short of a 40 px glyph. The four tools keep
        // 40 px and the deck shares the 140 px left.
        DockGrid grid = DockGrid.squeezed(0f, 300f, 0f, newDeckPill(), new float[10]);
        assertEquals(0f, grid.from(0), 0.001f);
        assertEquals(40f, grid.to(0, 1), 0.001f);
        assertEquals(40f, grid.from(1), 0.001f);
        assertEquals(180f, grid.to(1, 6), 0.001f);
        assertEquals(180f, grid.from(7), 0.001f);
        assertEquals(300f, grid.to(7, 3), 0.001f);
        assertEquals(40f, grid.span(9, 1).length(), 0.001f);
    }

    @Test
    public void whenTheGlyphsAloneDoNotFitTheyShareTheRailAndNothingGives() {
        // The Terminal only row: the place chip (one glyph across two cells), marks that give, New
        // pane and the pill, in 150 px: the 200 px of glyph room is scaled to fit, the marks get none.
        float[] min = {20f, 20f, 0f, 0f, 0f, 0f, 40f, 40f, 40f, 40f};
        DockGrid grid = DockGrid.squeezed(0f, 150f, 0f, min, new float[10]);
        assertEquals(30f, grid.span(0, 2).length(), 0.001f);
        assertEquals(0f, grid.span(2, 4).length(), 0.001f);
        assertEquals(30f, grid.span(6, 1).length(), 0.001f);
        assertEquals(150f, grid.to(7, 3), 0.001f);
    }

    /** An app's icon is as big as its cell, a tool's glyph is not: only the glyphs close up. */
    @Test
    public void cellsCloseUpTowardTheirLeastAndNeverUnderIt() {
        float[] ask = {28f, 28f, 28f, 28f, 0f};
        float[] least = {28f, 20f, 20f, 20f, 0f};
        DockGrid grid = DockGrid.squeezed(0f, 100f, 0f, ask, least);
        assertEquals("the app keeps its size", 28f, grid.span(0, 1).length(), 0.001f);
        for (int cell = 1; cell < 4; cell++) assertEquals(24f, grid.span(cell, 1).length(), 0.001f);
        assertEquals("nothing is left to give", 0f, grid.span(4, 1).length(), 0.001f);
        assertEquals(100f, grid.to(0, 5), 0.001f);
    }

    @Test
    public void aSqueezedGridIsEvenWhenTheCellsAreLongEnoughOrAskNothing() {
        assertEquals(new DockGrid(0f, 600f, 4f, 10).span(7, 3), DockGrid.squeezed(0f, 600f, 4f, newDeckPill(), new float[10]).span(7, 3));
        assertEquals(new DockGrid(0f, 300f, 4f, 10).span(7, 3), DockGrid.squeezed(0f, 300f, 4f, new float[10], new float[10]).span(7, 3));
    }

    @Test
    public void aHoledRowLaysTheCellsBeforeTheSplitBeforeTheGapAndTheRestAfterIt() {
        // Ten cells, a gap from 400 to 600 split after cell 4: four cells in 0..400, six in 600..1000.
        DockGrid grid = DockGrid.holed(0f, 1000f, 0f, 10, 400f, 600f, 4);
        assertEquals(4, grid.splitCell());
        assertSpan(0f, 100f, grid.span(0, 1));
        assertSpan(300f, 400f, grid.span(3, 1));
        assertSpan(600f, 600f + 400f / 6f, grid.span(4, 1));
        assertSpan(1000f - 400f / 6f, 1000f, grid.span(9, 1));
        // A run on either side keeps to its side.
        assertSpan(0f, 400f, grid.span(0, 4));
        assertSpan(600f, 1000f, grid.span(4, 6));
    }

    @Test
    public void aHoledRowsPartsStartAndEndAtTheGapAsAtItsEnds() {
        DockGrid grid = DockGrid.holed(0f, 1000f, 0f, 10, 400f, 600f, 4);
        assertTrue(grid.startsPart(0f));
        assertTrue(grid.startsPart(600f));
        assertTrue(!grid.startsPart(100f));
        assertTrue(grid.endsPart(400f));
        assertTrue(grid.endsPart(1000f));
        assertTrue(!grid.endsPart(900f));
        // A row without a gap has one part, as it always had.
        DockGrid plain = new DockGrid(0f, 1000f, 0f, 10);
        assertEquals(-1, plain.splitCell());
        assertTrue(plain.startsPart(0f));
        assertTrue(!plain.startsPart(600f));
        assertTrue(!plain.endsPart(400f));
    }

    @Test
    public void aSplitAtEitherEndPutsEveryCellOnTheOtherSide() {
        DockGrid after = DockGrid.holed(0f, 1000f, 0f, 10, 0f, 200f, 0);
        assertSpan(200f, 280f, after.span(0, 1));
        assertSpan(200f, 1000f, after.span(0, 10));
        DockGrid before = DockGrid.holed(0f, 1000f, 0f, 10, 800f, 1000f, 10);
        assertSpan(0f, 80f, before.span(0, 1));
        assertSpan(0f, 800f, before.span(0, 10));
    }
}
