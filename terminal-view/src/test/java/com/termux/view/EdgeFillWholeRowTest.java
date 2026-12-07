package com.termux.view;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * A top or bottom edge row runs on into the padding only when every cell in it has a background
 * of its own; a row of pills on the default background leaves the padding plain.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EdgeFillWholeRowTest {

    private static final int PILL = 0xff5f5fff;
    private static final int BAR = 0xff303030;

    @Test
    public void aRowAllInColourKeepsItsColours() {
        int[] colors = {BAR, BAR, PILL, BAR};
        TerminalView.keepOnlyWholeRow(colors, 4);
        assertArrayEquals(new int[] {BAR, BAR, PILL, BAR}, colors);
    }

    @Test
    public void pillsOnTheDefaultBackgroundLeaveTheRowPlain() {
        // A cap on the default background, the pill's cells, the other cap, then empty cells.
        int[] colors = {0, PILL, PILL, PILL, 0, 0};
        TerminalView.keepOnlyWholeRow(colors, 6);
        assertArrayEquals(new int[] {0, 0, 0, 0, 0, 0}, colors);
    }

    @Test
    public void onlyTheRowsOwnColumnsAreRead() {
        // The array is grown to the widest screen seen; cells past count belong to no row.
        int[] colors = {BAR, BAR, BAR, 0};
        TerminalView.keepOnlyWholeRow(colors, 3);
        assertArrayEquals(new int[] {BAR, BAR, BAR, 0}, colors);
    }

    @Test
    public void aRowOfOneColourIsSolid() {
        org.junit.Assert.assertEquals(BAR, TerminalView.solidColour(new int[] {BAR, BAR, BAR, 0}, 3));
    }

    @Test
    public void aRowOfTwoColoursOrAGapIsNotSolid() {
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR, PILL, BAR}, 3));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {0, 0, 0}, 3));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR}, 0));
        org.junit.Assert.assertEquals(0, TerminalView.solidColour(new int[] {BAR}, 2));
    }

    @Test
    public void aListenerThatLostTheSlotCannotRemoveTheOneThatTookIt() {
        TerminalView view = new TerminalView(RuntimeEnvironment.getApplication(), null);
        TerminalView.EdgeRowListener first = () -> { };
        TerminalView.EdgeRowListener second = () -> { };
        view.setEdgeRowListener(first);
        view.setEdgeRowListener(second);
        view.removeEdgeRowListener(first);
        org.junit.Assert.assertTrue("the newer reader keeps the slot", view.hasEdgeRowListener());
        view.setEdgeRowListener(first);
        view.removeEdgeRowListener(first);
        org.junit.Assert.assertFalse("the last reader going stops the sampling", view.hasEdgeRowListener());
        view.removeEdgeRowListener(second);
        org.junit.Assert.assertFalse(view.hasEdgeRowListener());
    }
}
