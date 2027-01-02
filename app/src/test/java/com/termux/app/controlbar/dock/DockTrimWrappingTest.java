package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockDivider;
import com.termux.app.controlbar.dock.model.DockGroup;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockTrim;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A trim after items left its page: plates wrap what is left, dividers need an item each side. */
public class DockTrimWrappingTest {

    private static final int C = DockLayout.UNITS / 10;

    private static DockItem block(DockBlock block, int first, int width) {
        return DockItem.block(block, first * C, width * C);
    }

    private static final DockTrim PLATE = DockTrim.of(
        Collections.singletonList(new DockGroup(0, 7 * C, 1, 3 * C)),
        Collections.singletonList(new DockDivider(0, 8 * C)));

    @Test
    public void allItemsStillThereLeaveTheTrimAsItWas() {
        List<DockItem> items = Arrays.asList(block(DockBlock.CPU, 7, 1), block(DockBlock.WEATHER, 8, 2));
        assertSame(PLATE, PLATE.wrapping(items));
    }

    @Test
    public void theItemRightOfTheDividerGoneShrinksThePlateAndDropsTheDivider() {
        DockTrim left = PLATE.wrapping(Collections.singletonList(block(DockBlock.CPU, 7, 1)));
        assertEquals(Collections.singletonList(new DockGroup(0, 7 * C, 1, C)), left.groups());
        assertTrue(left.dividers().isEmpty());
    }

    @Test
    public void nothingLeftOnThePlateTakesItAway() {
        assertTrue(PLATE.wrapping(Collections.singletonList(block(DockBlock.MARKS, 0, 4))).isEmpty());
    }
}
