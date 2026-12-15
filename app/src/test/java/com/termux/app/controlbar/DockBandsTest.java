package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockGrid;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The bands' heights: one policy the measure pass, the placing pass and the stage agree on. */
public class DockBandsTest {

    private static final ControlBarPlacement.Place HOME = ControlBarPlacement.Place.HOME;

    private static final float EPS = 1e-4f;

    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    private static DockItem block(DockBlock block, int first, int cells) {
        return DockItem.block(block, first * C, cells * C);
    }

    private static DockRow band(int lines, DockItem... items) {
        return new DockRow(Collections.singletonList(Arrays.asList(items)), DockRow.Show.ALWAYS, false, lines);
    }

    /** A line is as tall as its items' kinds ask, in every place: a button 44, a status item 32, the apps 68. */
    @Test
    public void aOneLineRowIsAsTallAsItsItemsKinds() {
        DockLayout layout = DockLayout.of(Collections.<DockRow>emptyList());
        assertEquals(DockBands.STANDARD_DP, DockBands.bandDp(band(1, key("esc", 0)), layout, HOME), EPS);
        assertEquals(44f, DockBands.STANDARD_DP, 0f);
        assertEquals(ControlBarPlacement.HOME_BOTTOM_ROW_DP,
            DockBands.bandDp(band(1, block(DockBlock.PINNED_APPS, 0, 6)), layout, HOME), EPS);
        assertEquals(68f, ControlBarPlacement.HOME_BOTTOM_ROW_DP, 0f);
        for (ControlBarPlacement.Place place : new ControlBarPlacement.Place[] {HOME, ControlBarPlacement.Place.WORKSPACE}) {
            assertEquals(32f, DockBands.bandDp(band(1, block(DockBlock.PLACE, 0, 2)), layout, place), EPS);
            assertEquals(32f, DockBands.bandDp(band(1, block(DockBlock.MARKS, 0, 2)), layout, place), EPS);
            assertEquals(32f, DockBands.bandDp(band(1, block(DockBlock.CPU, 0, 2)), layout, place), EPS);
        }
        assertEquals(56f, DockBands.bandDp(band(1, block(DockBlock.MEDIA, 0, 6)), layout, HOME), EPS);
        assertEquals(ControlBarPlacement.AZ_ROW_DP, DockBands.bandDp(band(1, block(DockBlock.AZ, 0, 10)), layout, HOME), EPS);
        assertEquals(24f, ControlBarPlacement.AZ_ROW_DP, 0f);
        // A smaller item beside a bigger one fills the line; an empty line is a standard item tall.
        assertEquals(44f, DockBands.bandDp(band(1, block(DockBlock.CPU, 0, 2), key("esc", 3)), layout, HOME), EPS);
        assertEquals(44f, DockBands.bandDp(band(1), layout, HOME), EPS);
    }

    @Test
    public void aBandOfLinesIsItsLinesAndNeverLessThanItsBlock() {
        DockLayout layout = DockLayout.of(Collections.<DockRow>emptyList());
        float gap = DockButtonRows.ROW_GAP_DP;
        assertEquals(2 * 44f + gap, DockBands.bandDp(band(2, key("esc", 0)), layout, HOME), EPS);
        assertEquals(3 * 44f + 2 * gap, DockBands.bandDp(band(3, key("esc", 0)), layout, HOME), EPS);
        assertEquals(Math.max(2 * 44f + gap, ControlBarPlacement.HOME_BOTTOM_ROW_DP),
            DockBands.bandDp(band(2, block(DockBlock.PINNED_APPS, 0, 6).withHeight(2)), layout, HOME), EPS);
    }

    /** The board keeps an empty row's cells and the page line; the miniature's Dock is the rows in use. */
    @Test
    public void offTheBoardAStagedDockIsTheRowsInUse() {
        DockRow empty = band(1);
        DockLayout layout = DockLayout.of(Arrays.asList(band(1, key("esc", 0)), empty, empty));
        DockButtonRows board = DockButtonRows.staged(layout, false, HOME);
        DockButtonRows miniature = DockButtonRows.stagedInUse(layout, layout, false, HOME);
        assertEquals(3, board.gridRows(false).size());
        assertEquals(1, miniature.gridRows(false).size());
        assertEquals(0, miniature.gridRowIndex(false, 0));
        // As thick as the Dock outside the editor, which the board exceeds by its empty rows and line.
        assertEquals(DockPlacement.gridDp(layout, false, HOME), miniature.layoutDp(false), EPS);
        assertEquals(miniature.layoutDp(false) + 2 * 44f + DockButtonRows.STAGE_LINE_DP,
            board.layoutDp(false), EPS);
    }

    @Test
    public void theMeasureAndThePlacingPassAgree() {
        DockRow apps = band(2, block(DockBlock.PINNED_APPS, 0, 6).withHeight(2), key("esc", 6),
            key("tab", 6).withLine(1));
        DockRow buttons = band(1, key("up", 0));
        DockLayout layout = DockLayout.of(Arrays.asList(buttons, apps));
        // Measure: the Dock's thickness.
        float measured = DockPlacement.gridDp(layout, false, HOME);
        // Place: the rows the staged grid stands, one after another.
        DockButtonRows staged = DockButtonRows.staged(layout, false);
        List<DockRow> grid = staged.gridRows(false);
        float placed = 2 * ControlBarPlacement.PAD_DP;
        for (int i = 0; i < grid.size(); i++) placed += staged.gridRowDp(false, i);
        assertEquals(measured, placed, EPS);
        assertEquals(measured + DockButtonRows.STAGE_LINE_DP, staged.layoutDp(false), EPS);
        // The two-line apps fills its band: the span the deck is placed in is the band's height.
        float bandDp = staged.gridRowDp(false, 1);
        DockGrid lines = DockButtonRows.lines(apps, 0f, bandDp, DockButtonRows.CELL_GAP_DP);
        assertEquals(bandDp, lines.to(0, 2) - lines.from(0), EPS);
        assertEquals(bandDp / 2f, lines.to(1, 1) - lines.from(1), EPS);
        assertEquals(bandDp / ControlBarPlacement.HOME_BOTTOM_ROW_DP, DockBands.appsScale(bandDp), EPS);
        assertEquals(1f, DockBands.appsScale(ControlBarPlacement.HOME_BOTTOM_ROW_DP), EPS);
    }

    @Test
    public void aOneLineDeckKeepsItsSizeAndATallOneGrows() {
        // One line: exactly 1 whatever span the deck is given, so it renders and holds today's art.
        assertEquals(1f, DockBands.appsScale(1, 120f), 0f);
        assertEquals(1f, DockBands.appsScale(1, ControlBarPlacement.HOME_BOTTOM_ROW_DP), 0f);
        // Two lines of 44 dp: the band against a one-line apps row.
        float band = 2 * 44f + DockButtonRows.ROW_GAP_DP;
        assertEquals(band / ControlBarPlacement.HOME_BOTTOM_ROW_DP, DockBands.appsScale(2, band), EPS);
        // Never smaller than today.
        assertEquals(1f, DockBands.appsScale(2, 40f), 0f);
        assertEquals(1f, DockBands.appsScale(2, 0f), 0f);
    }
}
