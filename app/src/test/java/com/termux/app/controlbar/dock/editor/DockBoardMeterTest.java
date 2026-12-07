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
}
