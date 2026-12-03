package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.items;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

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
    public void sixCellsAcrossTheSameRow() {
        DockGrid grid = new DockGrid(0f, 1000f, 10f, 6);
        assertEquals((1000f - 50f) / 6f, grid.cellSize(), DELTA);
        assertSpan(0f, grid.cellSize(), grid.span(0, 1));
        assertSpan(1000f - grid.cellSize(), 1000f, grid.span(5, 1));
        assertSpan(0f, 1000f, grid.span(0, 6));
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
        DockGrid grid = new DockGrid(0f, 100f, 0f, 10);
        assertEquals(grid.span(3, 2), grid.span(block(DockBlock.MARKS, 3, 2)));
    }

    @Test
    public void oneRunPerPillFromItsFirstItemToItsLast() {
        DockGrid grid = new DockGrid(0f, 1000f, 10f, 10);
        List<DockItem> page = items(
            block(DockBlock.PLACE, 0, 2),
            key("a", 2, 1, 1), key("b", 3, 1, 1),
            key("c", 5),
            key("d", 8, 1, 2), key("e", 9, 1, 2));
        // Items are sorted and pills numbered as DockRow keeps them.
        List<DockItem> kept = DockTestKit.row(DockRow.Show.ALWAYS, false, page.toArray(new DockItem[0])).itemsOf(0);
        List<DockGrid.Span> pills = grid.pills(kept);
        assertEquals(2, pills.size());
        assertSpan(grid.from(2), grid.to(3, 1), pills.get(0));
        assertSpan(grid.from(8), grid.to(9, 1), pills.get(1));
    }

    @Test
    public void aPillCoversTheGapsBetweenItsWideItems() {
        DockGrid grid = new DockGrid(0f, 100f, 0f, 10);
        List<DockGrid.Span> pills = grid.pills(items(key("a", 1, 2, 1), key("b", 3, 3, 1)));
        assertEquals(1, pills.size());
        assertSpan(10f, 60f, pills.get(0));
    }

    @Test
    public void noPillsGiveNoRuns() {
        DockGrid grid = new DockGrid(0f, 100f, 0f, 10);
        assertTrue(grid.pills(items(key("a", 0), key("b", 1))).isEmpty());
        assertTrue(grid.pills(items()).isEmpty());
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
}
