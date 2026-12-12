package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The window card's geometry (#496): the room its name and chips get, its action rows, its ink on the accent. */
public class PaneCardLayoutTest {

    private static final float D = 2f;
    /** A 312 dp card less its 14 dp padding each side. */
    private static final int INNER = Math.round((312f - 28f) * D);

    @Test
    public void theNameGetsWhatTheGlyphRenameAndCloseLeave() {
        // 284 - (4 + 20 + 10 + 10 + 36 + 10 + 40) = 154 dp.
        assertEquals(Math.round(154f * D), PaneCardLayout.nameRoomPx(INNER, D));
        assertEquals("never below nothing", 0, PaneCardLayout.nameRoomPx(10, D));
    }

    @Test
    public void chipsStandFortyFourWideEightApart() {
        assertEquals(0, PaneCardLayout.chipsWidthPx(0, D));
        assertEquals(Math.round(44f * D), PaneCardLayout.chipsWidthPx(1, D));
        assertEquals(Math.round((3 * 44f + 2 * 8f) * D), PaneCardLayout.chipsWidthPx(3, D));
    }

    @Test
    public void chipsThatFitStandWholeAndMoreScrollInTheRoomLeft() {
        int label = Math.round(60f * D);
        assertEquals(PaneCardLayout.chipsWidthPx(3, D), PaneCardLayout.chipsRoomPx(3, INNER, label, D));
        // 284 - 8 - 8 - 60 = 208 dp of room for nine chips.
        assertEquals(Math.round(208f * D), PaneCardLayout.chipsRoomPx(9, INNER, label, D));
    }

    @Test
    public void theActionsStandTwoToARow() {
        List<List<String>> rows = PaneCardLayout.actionRows(Arrays.asList("beside", "below", "minimise", "pin"));
        assertEquals(Arrays.asList(Arrays.asList("beside", "below"), Arrays.asList("minimise", "pin")), rows);
        List<List<String>> five = PaneCardLayout.actionRows(
            Arrays.asList("beside", "below", "minimise", "pin", "scale"));
        assertEquals(3, five.size());
        assertEquals(Collections.singletonList("scale"), five.get(2));
    }

    @Test
    public void aLitTilesInkReadsOnItsAccent() {
        assertEquals("the board's pale blue takes dark ink", PaneCardLayout.ON_LIGHT_ACCENT,
            PaneCardLayout.onAccent(0xFF9BD4FA));
        assertEquals(PaneCardLayout.ON_DARK_ACCENT, PaneCardLayout.onAccent(0xFF1A4F8B));
    }

    @Test public void fiveChipsShrinkToStandInTheRoomLeftByTheLabel() {
        float density = 2f;
        // Home, three Workspaces and New beside a label at font scale 1.3: 203 dp of room.
        int room = Math.round(203 * density);
        int chip = PaneCardLayout.chipWidthPx(5, room, density);
        // (406 - 4 gaps of 16) / 5 chips.
        assertEquals(68, chip);
        assertEquals(404, PaneCardLayout.chipsWidthPx(5, chip, density));
    }

    @Test public void chipsThatFitKeepTheirWidthAndManyScrollAtTheLeast() {
        assertEquals(88, PaneCardLayout.chipWidthPx(3, 600, 2f));
        assertEquals(64, PaneCardLayout.chipWidthPx(12, 300, 2f));
    }
}
