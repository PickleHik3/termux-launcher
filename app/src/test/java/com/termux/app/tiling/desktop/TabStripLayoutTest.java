package com.termux.app.tiling.desktop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** How a tab group's top bar shares its width among its tabs. */
public class TabStripLayoutTest {

    private static final float D = 2f;

    private static float sum(TabStripLayout.Fit fit) {
        float total = fit.moreWidth;
        for (float w : fit.widths) total += w;
        return total;
    }

    @Test
    public void titlesWhileTheyFitThenGlyphsThenTheShownTabAndPlusN() {
        // 340dp wide: the thresholds the strip has always had (72dp a titled tab, 32dp a glyph).
        float width = 340f * D;
        assertEquals(TabStripLayout.Mode.FULL, TabStripLayout.of(width, 4, 0, D, 1f).modes[3]);
        assertEquals(TabStripLayout.Mode.GLYPH, TabStripLayout.of(width, 6, 0, D, 1f).modes[3]);
        assertEquals(TabStripLayout.Mode.GLYPH, TabStripLayout.of(width, 10, 0, D, 1f).modes[3]);
        TabStripLayout.Fit narrow = TabStripLayout.of(width, 12, 5, D, 1f);
        assertTrue(narrow.more > 0);
        assertEquals(TabStripLayout.Mode.GLYPH, narrow.modes[5]);
    }

    @Test
    public void titledTabsShareTheWidthEqually() {
        TabStripLayout.Fit fit = TabStripLayout.of(500f * D, 2, 1, D, 1f);
        assertEquals(TabStripLayout.Mode.FULL, fit.modes[0]);
        assertEquals(TabStripLayout.Mode.FULL, fit.modes[1]);
        assertEquals(fit.widths[0], fit.widths[1], 0.01f);
        assertEquals(500f * D, sum(fit), 0.01f);
        assertEquals(0, fit.first);
        assertEquals(1, fit.last);
        assertEquals(0, fit.more);
    }

    @Test
    public void inGlyphsTheShownTabKeepsItsTitleWhenTheOthersLeaveItRoom() {
        // 4 tabs in 150dp: 37.5dp each, too little for titles; 3 glyphs leave 54dp, too little.
        TabStripLayout.Fit tight = TabStripLayout.of(150f * D, 4, 2, D, 1f);
        for (TabStripLayout.Mode mode : tight.modes) assertEquals(TabStripLayout.Mode.GLYPH, mode);
        assertEquals(tight.widths[0], tight.widths[2], 0.01f);
        // 3 tabs in 200dp: 66dp each, too little; 2 glyphs leave 136dp, room for the shown title.
        TabStripLayout.Fit roomy = TabStripLayout.of(200f * D, 3, 1, D, 1f);
        assertEquals(TabStripLayout.Mode.GLYPH, roomy.modes[0]);
        assertEquals(TabStripLayout.Mode.FULL, roomy.modes[1]);
        assertEquals(TabStripLayout.Mode.GLYPH, roomy.modes[2]);
        assertEquals(TabStripLayout.GLYPH_TAB_DP * D, roomy.widths[0], 0.01f);
        assertEquals(200f * D, sum(roomy), 0.01f);
    }

    @Test
    public void tooNarrowShowsTheShownTabAndItsNeighboursAndPlusNForTheRest() {
        // 8 tabs in 130dp: a 32dp +N leaves 98dp, three glyphs.
        TabStripLayout.Fit fit = TabStripLayout.of(130f * D, 8, 5, D, 1f);
        assertEquals(3, fit.last - fit.first + 1);
        assertEquals(4, fit.first);
        assertEquals(6, fit.last);
        assertEquals(5, fit.more);
        assertEquals(TabStripLayout.Mode.HIDDEN, fit.modes[0]);
        assertEquals(TabStripLayout.Mode.GLYPH, fit.modes[5]);
        assertEquals(0f, fit.widths[0], 0f);
        assertEquals(130f * D, sum(fit), 0.01f);
    }

    @Test
    public void theShownRangeStaysInsideTheTabsAtEitherEnd() {
        TabStripLayout.Fit first = TabStripLayout.of(130f * D, 8, 0, D, 1f);
        assertEquals(0, first.first);
        assertEquals(2, first.last);
        TabStripLayout.Fit last = TabStripLayout.of(130f * D, 8, 7, D, 1f);
        assertEquals(5, last.first);
        assertEquals(7, last.last);
    }

    @Test
    public void theShownTabAlwaysShowsHoweverNarrow() {
        TabStripLayout.Fit fit = TabStripLayout.of(20f * D, 5, 3, D, 1f);
        assertEquals(TabStripLayout.Mode.GLYPH, fit.modes[3]);
        assertEquals(4, fit.more);
        assertTrue(fit.widths[3] >= 0f);
        assertEquals(20f * D, sum(fit), 0.01f);
    }

    @Test
    public void largerTextNeedsMoreRoomForTitlesUpToTheCap() {
        // 2 tabs in 160dp: 80dp each holds titles at 1x (72dp) but not at 1.3x (32 + 40 * 7/6 = 78.7)…
        assertEquals(TabStripLayout.Mode.FULL, TabStripLayout.of(160f * D, 2, 0, D, 1f).modes[1]);
        assertEquals(TabStripLayout.Mode.FULL, TabStripLayout.of(160f * D, 2, 0, D, 1.3f).modes[1]);
        // …and 150dp (75dp each) holds them at 1x only.
        assertEquals(TabStripLayout.Mode.FULL, TabStripLayout.of(150f * D, 2, 0, D, 1f).modes[1]);
        assertEquals(TabStripLayout.Mode.GLYPH, TabStripLayout.of(150f * D, 2, 1, D, 2f).modes[0]);
        assertEquals(TabStripLayout.TEXT_CAP_SP / TabStripLayout.TEXT_SP, TabStripLayout.textScale(2f), 0.001f);
        assertEquals(1f, TabStripLayout.textScale(0f), 0f);
    }

    @Test
    public void aResizedColumnAsksAgainAndGetsANewFit() {
        // A halve: the same group in half the width steps down a mode.
        TabStripLayout.Fit wide = TabStripLayout.of(400f * D, 4, 0, D, 1f);
        TabStripLayout.Fit half = TabStripLayout.of(200f * D, 4, 0, D, 1f);
        assertEquals(TabStripLayout.Mode.FULL, wide.modes[1]);
        assertEquals(TabStripLayout.Mode.GLYPH, half.modes[1]);
    }

    @Test
    public void noTabsNoFit() {
        TabStripLayout.Fit fit = TabStripLayout.of(300f, 0, 0, D, 1f);
        assertEquals(0, fit.modes.length);
        assertTrue(fit.first > fit.last);
    }
}
