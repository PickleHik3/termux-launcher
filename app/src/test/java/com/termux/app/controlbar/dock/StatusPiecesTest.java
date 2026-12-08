package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.edit.DockEdit;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class StatusPiecesTest {

    private static DockLayout home(DockItem... status) {
        return DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.KEYBOARD_DOWN, true, Arrays.asList(status))));
    }

    @Test
    public void aPieceTurnedOffGivesItsCellsToTheRest() {
        int[] out = new int[3];
        StatusPieces.split(StatusPieces.CHIP | StatusPieces.READINGS, 10, out);
        assertEquals(Arrays.asList(2, 0, 8), Arrays.asList(out[0], out[1], out[2]));
        StatusPieces.split(StatusPieces.MARKS, 4, out);
        assertEquals(Arrays.asList(0, 4, 0), Arrays.asList(out[0], out[1], out[2]));
        // Too narrow for readings beside the marks: the readings give up their cells first.
        StatusPieces.split(StatusPieces.ALL, 5, out);
        assertEquals(Arrays.asList(2, 3, 0), Arrays.asList(out[0], out[1], out[2]));
    }

    @Test
    public void theLastPieceShownStaysOn() {
        assertEquals(StatusPieces.CHIP, StatusPieces.toggled(StatusPieces.CHIP, StatusPieces.CHIP, false));
        assertEquals(StatusPieces.CHIP | StatusPieces.MARKS,
            StatusPieces.toggled(StatusPieces.CHIP, StatusPieces.MARKS, true));
        assertEquals(StatusPieces.ALL, StatusPieces.valid(0));
    }

    @Test
    public void statusReadsAndWritesItsPieces() {
        assertEquals("status", StatusPieces.token(StatusPieces.ALL));
        assertEquals("status:chip+readings", StatusPieces.token(StatusPieces.CHIP | StatusPieces.READINGS));
        assertEquals(StatusPieces.MARKS | StatusPieces.READINGS, StatusPieces.parse("readings+marks"));
        assertEquals(0, StatusPieces.parse("chip+apps"));

        DockLayout home = home(DockItem.block(DockBlock.STATUS, 0, 10).withPieces(StatusPieces.CHIP | StatusPieces.MARKS));
        DockLayouts layouts = DockLayouts.linked(home, DockLayoutDefaults.terminal());
        Map<String, String> lines = DockLayoutText.format(layouts);
        assertEquals("status:chip+marks*10", lines.get("bar.home.row.1"));
        DockLayoutText.Result read = DockLayoutText.parse(lines);
        assertTrue(read.problems().toString(), read.ok());
        assertEquals(layouts, read.layouts());
    }

    @Test
    public void aStatusBesideTheSamePieceOnItsOwnIsTwice() {
        DockLayout twice = home(DockItem.block(DockBlock.STATUS, 0, 6), DockItem.block(DockBlock.READINGS, 7, 3));
        assertTrue(DockLimits.check(twice).isProblem());
        DockLayout apart = home(DockItem.block(DockBlock.STATUS, 0, 6).withPieces(StatusPieces.CHIP | StatusPieces.MARKS),
            DockItem.block(DockBlock.READINGS, 7, 3));
        assertFalse(DockLimits.check(apart).isProblem());
    }

    @Test
    public void aStatusIsNeverNarrowerThanThePiecesItShows() {
        assertEquals(6, StatusPieces.minCells(StatusPieces.ALL));
        assertEquals(2, StatusPieces.minCells(StatusPieces.MARKS));
        assertEquals(4, StatusPieces.minCells(StatusPieces.CHIP | StatusPieces.READINGS));
        // The chip piece keeps its two cells inside a Status, though the Place block alone may be one.
        assertEquals(2, StatusPieces.minCells(StatusPieces.CHIP));
        DockLayouts layouts = DockLayouts.linked(home(DockItem.block(DockBlock.STATUS, 0, 6)), DockLayoutDefaults.terminal());
        DockEdit.Spot spot = DockEdit.Spot.of(0, 0, 0);
        assertFalse("shrinking below the pieces shown is refused",
            DockEdit.resize(layouts, DockLayoutKind.HOME, spot, 0, 5).isOk());
        assertTrue(DockEdit.resize(layouts, DockLayoutKind.HOME, spot, 0, 6).isOk());
        assertTrue(DockLimits.check(home(DockItem.block(DockBlock.STATUS, 0, 4))).isProblem());
    }

}
