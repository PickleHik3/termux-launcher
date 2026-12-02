package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The window card's geometry (#496): the room its name and chips get, its action rows, its ink on the accent. */
public class WindowCardLayoutTest {

    private static final float D = 2f;
    /** A 312 dp card less its 14 dp padding each side. */
    private static final int INNER = Math.round((312f - 28f) * D);

    @Test
    public void theNameGetsWhatTheGlyphRenameAndCloseLeave() {
        // 284 - (4 + 20 + 10 + 10 + 36 + 10 + 40) = 154 dp.
        assertEquals(Math.round(154f * D), WindowCardLayout.nameRoomPx(INNER, D));
        assertEquals("never below nothing", 0, WindowCardLayout.nameRoomPx(10, D));
    }

    @Test
    public void chipsStandFortyFourWideEightApart() {
        assertEquals(0, WindowCardLayout.chipsWidthPx(0, D));
        assertEquals(Math.round(44f * D), WindowCardLayout.chipsWidthPx(1, D));
        assertEquals(Math.round((3 * 44f + 2 * 8f) * D), WindowCardLayout.chipsWidthPx(3, D));
    }

    @Test
    public void chipsThatFitStandWholeAndMoreScrollInTheRoomLeft() {
        int label = Math.round(60f * D);
        assertEquals(WindowCardLayout.chipsWidthPx(3, D), WindowCardLayout.chipsRoomPx(3, INNER, label, D));
        // 284 - 8 - 8 - 60 = 208 dp of room for nine chips.
        assertEquals(Math.round(208f * D), WindowCardLayout.chipsRoomPx(9, INNER, label, D));
    }

    @Test
    public void theActionsStandTwoToARow() {
        List<List<String>> rows = WindowCardLayout.actionRows(Arrays.asList("beside", "below", "minimise", "pin"));
        assertEquals(Arrays.asList(Arrays.asList("beside", "below"), Arrays.asList("minimise", "pin")), rows);
        List<List<String>> five = WindowCardLayout.actionRows(
            Arrays.asList("beside", "below", "minimise", "pin", "scale"));
        assertEquals(3, five.size());
        assertEquals(Collections.singletonList("scale"), five.get(2));
    }

    @Test
    public void aLitTilesInkReadsOnItsAccent() {
        assertEquals("the board's pale blue takes dark ink", WindowCardLayout.ON_LIGHT_ACCENT,
            WindowCardLayout.onAccent(0xFF9BD4FA));
        assertEquals(WindowCardLayout.ON_DARK_ACCENT, WindowCardLayout.onAccent(0xFF1A4F8B));
    }

    @Test public void fiveChipsShrinkToStandInTheRoomLeftByTheLabel() {
        float density = 2f;
        // Home, three Workspaces and New beside a label at font scale 1.3: 203 dp of room.
        int room = Math.round(203 * density);
        int chip = WindowCardLayout.chipWidthPx(5, room, density);
        org.junit.Assert.assertTrue(chip >= Math.round(WindowCardLayout.CHIP_MIN_WIDTH_DP * density));
        org.junit.Assert.assertTrue(chip < Math.round(WindowCardLayout.CHIP_WIDTH_DP * density));
        org.junit.Assert.assertTrue(WindowCardLayout.chipsWidthPx(5, chip, density) <= room);
    }

    @Test public void chipsThatFitKeepTheirWidthAndManyScrollAtTheLeast() {
        org.junit.Assert.assertEquals(88, WindowCardLayout.chipWidthPx(3, 600, 2f));
        org.junit.Assert.assertEquals(64, WindowCardLayout.chipWidthPx(12, 300, 2f));
    }
}
