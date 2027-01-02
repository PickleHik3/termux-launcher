package com.termux.app.controlbar.dock.editor;

import static org.junit.Assert.assertEquals;

import com.termux.app.controlbar.dock.model.DockAct;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockButton;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/** Arrange's meter: the free cells of the rows that show, from the layout's occupancy. */
public class DockBoardMeterTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static DockItem key(String key, int first) {
        return DockItem.button(DockButton.of(DockAct.key(key)), first * C, C);
    }

    @Test
    public void countsTheFreeRoomOfTheRowsThatShow() {
        DockLayout layout = DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("a", 0), key("b", 1), key("c", 3))),
            DockRow.of(DockRow.Show.ALWAYS, false, new ArrayList<>()),
            DockRow.of(DockRow.Show.TYPING, false, Collections.singletonList(key("d", 0)))));
        int cells = DockLayout.UNITS;
        // Keyboard down: the first row's free room and the whole empty row; the typing row hides.
        assertEquals((cells - 3 * C) + cells, DockBoardMeter.freeRoom(layout, false, 0));
        // Typing: the typing row shows too.
        assertEquals((cells - 3 * C) + cells + (cells - C), DockBoardMeter.freeRoom(layout, true, 0));
    }

    @Test
    public void aWideItemTakesEveryUnitItSpans() {
        DockLayout layout = DockLayout.of(Collections.singletonList(DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.CPU, 0, 3 * C)))));
        assertEquals(DockLayout.UNITS - 3 * C, DockBoardMeter.freeRoom(layout, false, 0));
    }
}
