package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
import java.util.List;

/** The Dock's pages, pure: which rows turn, how many pages, where a swipe settles. */
public class DockPagesTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = DockLayout.UNITS / 10;

    private static List<DockItem> keys(String... names) {
        List<DockItem> items = new ArrayList<>();
        for (int i = 0; i < names.length; i++) items.add(DockItem.button(DockButton.of(DockAct.key(names[i])), i * C, C));
        return items;
    }

    private static DockRow turning(int pages) {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, keys("esc"));
        for (int p = 1; p < pages; p++) row = row.withPage(p, keys("f" + p));
        return row;
    }

    @Test public void rowsMarkedEveryPageAndBlockRowsStay() {
        assertTrue(DockPages.turns(turning(2)));
        assertFalse(DockPages.turns(turning(2).withEveryPage(true)));
        DockRow deck = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 10 * C)));
        assertFalse(DockPages.turns(deck));
        assertEquals(0, DockPages.rowPage(turning(2).withEveryPage(true), 1));
        assertEquals(1, DockPages.rowPage(turning(2), 1));
    }

    @Test public void thePageCountIsTheMostAnyTurningRowHas() {
        DockRow stays = turning(4).withEveryPage(true);
        DockLayout layout = DockLayout.of(Arrays.asList(stays, turning(3), turning(1)));
        assertEquals(3, DockPages.pageCount(layout));
        assertEquals(1, DockPages.pageCount(DockLayout.of(Collections.singletonList(stays))));
        assertEquals(1, DockPages.pageCount(null));
        // A one-page layout takes no swipe; nor one whose shown rows all stay.
        assertFalse(DockPages.swipes(Collections.singletonList(turning(1)), 1));
        assertFalse(DockPages.swipes(Collections.singletonList(stays), 3));
        assertTrue(DockPages.swipes(Arrays.asList(stays, turning(1)), 3));
    }

    @Test public void onlyRowsThatShowInTheStateAddPages() {
        DockRow down = turning(3).withShow(DockRow.Show.KEYBOARD_DOWN);
        DockRow typing = turning(1).withShow(DockRow.Show.TYPING);
        DockLayout layout = DockLayout.of(Arrays.asList(down, typing));
        assertEquals(3, DockPages.pageCount(layout, false));
        assertEquals(1, DockPages.pageCount(layout, true));
        assertEquals(1, DockPages.pageCount(null, true));
        // A row shown always counts in both.
        DockLayout both = DockLayout.of(Arrays.asList(down, turning(2)));
        assertEquals(3, DockPages.pageCount(both, false));
        assertEquals(2, DockPages.pageCount(both, true));
    }

    @Test public void aPageThatNoLongerExistsGoesBackToTheFirst() {
        assertEquals(1, DockPages.pageOf(1, 2));
        assertEquals(0, DockPages.pageOf(2, 2));
        assertEquals(0, DockPages.pageOf(-1, 2));
    }

    @Test public void aSwipeSettlesAsTheDecksDoes() {
        float span = 300f;
        // A fifth of the span leftward turns to the next page; a short slow drag stays.
        assertEquals(1, DockPages.settle(0, -0.25f * span, span, 600L, 8f, 3));
        assertEquals(0, DockPages.settle(0, -20f, span, 600L, 8f, 3));
        // A quick flick past the slop turns.
        assertEquals(1, DockPages.settle(0, -20f, span, 100L, 8f, 3));
        // Never past the ends.
        assertEquals(0, DockPages.settle(0, 200f, span, 100L, 8f, 3));
        assertEquals(2, DockPages.settle(2, -200f, span, 100L, 8f, 3));
        // The rows follow the finger, held at the ends.
        assertEquals(0.5f, DockPages.dragPosition(0, -150f, span, 3), 1e-4f);
        assertEquals(0f, DockPages.dragPosition(0, 150f, span, 3), 1e-4f);
        // Page 2's cells stand a span to the right of page 1's while page 1 is in front.
        assertEquals(span, DockPages.offsetPx(1, 0f, span), 1e-4f);
        assertEquals(-span / 2f, DockPages.offsetPx(0, 0.5f, span), 1e-4f);
        assertEquals(0, DockPages.firstPlaced(0));
        assertEquals(1, DockPages.lastPlaced(0, 3));
        assertEquals(2, DockPages.lastPlaced(2, 3));
    }
}
