package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FoldTabRowTest {

    @Test
    public void pillsAreSeventyPercentOfTheOldTab() {
        assertEquals(28f, FoldTabRow.heightPx(40f), 0f);
        assertEquals(0f, FoldTabRow.heightPx(-3f), 0f);
        assertEquals(32f, FoldTabRow.roomPx(28f, 4f), 0f);
    }

    @Test
    public void fewPillsAreContentSizedAndCentred() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {80f, 100f}, 2, 0, 400f, 4f, 48f, 168f);
        assertEquals(2, l.shown);
        assertEquals(0, l.hidden);
        assertEquals(80f, l.widths[0], 0f);
        assertEquals(100f, l.widths[1], 0f);
        float total = 80f + 4f + 100f;
        assertEquals((400f - total) / 2f, l.lefts[0], 1e-3f);
        assertEquals(l.lefts[0] + 84f, l.lefts[1], 1e-3f);
    }

    @Test
    public void aLongNameStopsAtTheMax() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {900f}, 1, 0, 800f, 4f, 48f, 168f);
        assertEquals(168f, l.widths[0], 0f);
        assertEquals((800f - 168f) / 2f, l.lefts[0], 1e-3f);
    }

    @Test
    public void tooWideShrinksTowardsTheMinWithinTheRow() {
        FoldTabRow.Layout l = FoldTabRow.layout(new float[] {150f, 150f, 150f}, 3, 3, 400f, 4f, 48f, 168f);
        assertEquals(3, l.shown);
        float end = l.lefts[2] + l.widths[2];
        assertTrue(end <= 400f + 1e-3f);
        assertEquals(0f, l.lefts[0], 1e-3f);
        for (float w : l.widths) assertTrue(w >= 48f);
    }

    @Test
    public void tooManyKeepAWindowAndAMoreCell() {
        float[] natural = {60f, 60f, 60f, 60f, 60f, 60f};
        FoldTabRow.Layout l = FoldTabRow.layout(natural, 6, 3, 200f, 4f, 48f, 168f);
        assertTrue(l.hidden > 0);
        assertEquals(l.shown + 1, l.slots());
        assertEquals(6, l.shown + l.hidden);
        assertTrue(l.lefts[l.slots() - 1] + l.widths[l.slots() - 1] <= 200f + 1e-3f);
    }
}
