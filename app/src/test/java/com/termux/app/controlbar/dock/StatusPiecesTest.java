package com.termux.app.controlbar.dock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.StatusRow;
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
    public void theShippedStatusDrawsAsTheThreeBlocksDidAtEveryCellCount() {
        for (int cells = DockLayout.MIN_CELLS; cells <= DockLayout.MAX_CELLS; cells++) {
            DockRow row = DockLayoutDefaults.statusRow(cells);
            assertEquals(1, row.itemsOf(0).size());
            List<DockItem> pieces = StatusPieces.expand(row.itemsOf(0).get(0));
            // The three blocks as the shipped row placed them before Status was one item.
            int readings = Math.min(3, cells - 2 - DockBlock.MARKS.minCells());
            assertEquals(Arrays.asList(
                DockItem.block(DockBlock.PLACE, 0, 2),
                DockItem.block(DockBlock.MARKS, 2, cells - 2 - readings),
                DockItem.block(DockBlock.READINGS, cells - readings, readings)), pieces);
        }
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
    public void olderSeparatePiecesMergeIntoOneStatusWhenRead() {
        Map<String, String> lines = new LinkedHashMap<>();
        lines.put("bar.home.row.1", "chip*2 marks*4 readings*4");
        lines.put("bar.home.row.1.show", "keyboard down, every page");
        DockLayoutText.Result read = DockLayoutText.parse(lines, DockLayoutDefaults.shipped(true, false, false), null);
        assertTrue(read.problems().toString(), read.ok());
        DockLayout merged = StatusPieces.merged(read.layouts().of(DockLayoutKind.HOME));
        DockItem status = merged.rows().get(0).itemsOf(0).get(0);
        assertEquals(1, merged.rows().get(0).itemsOf(0).size());
        assertEquals(DockBlock.STATUS, status.block());
        assertEquals(0, status.first());
        assertEquals(10, status.width());
        assertEquals(StatusPieces.ALL, status.pieces());
        assertFalse(DockLimits.check(merged).isProblem());
    }

    @Test
    public void aMergeKeepsOnlyThePiecesThereAndTheirPill() {
        DockLayout old = home(DockItem.block(DockBlock.MARKS, 1, 3, 1), DockItem.block(DockBlock.READINGS, 4, 3, 1));
        DockItem status = StatusPieces.merged(old).rows().get(0).itemsOf(0).get(0);
        assertEquals(StatusPieces.MARKS | StatusPieces.READINGS, status.pieces());
        assertEquals(1, status.first());
        assertEquals(6, status.width());
        assertEquals(1, status.pill());
    }

    @Test
    public void piecesApartStayAsTheyAre() {
        // A gap between the chip and the readings: the first run (the chip alone) merges, the readings stay.
        DockLayout old = home(DockItem.block(DockBlock.PLACE, 0, 2), DockItem.block(DockBlock.READINGS, 5, 3));
        List<DockItem> page = StatusPieces.merged(old).rows().get(0).itemsOf(0);
        assertEquals(2, page.size());
        assertEquals(DockBlock.STATUS, page.get(0).block());
        assertEquals(StatusPieces.CHIP, page.get(0).pieces());
        assertEquals(DockBlock.READINGS, page.get(1).block());
        // A layout already holding a Status is left alone.
        DockLayout both = home(DockItem.block(DockBlock.STATUS, 0, 6).withPieces(StatusPieces.CHIP),
            DockItem.block(DockBlock.READINGS, 7, 3));
        assertSame(both, StatusPieces.merged(both));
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
    public void theTopBarDrawsAStatusAsItsPieces() {
        DockLayout home = home(DockItem.block(DockBlock.STATUS, 0, 10).withPieces(StatusPieces.CHIP | StatusPieces.READINGS));
        List<DockItem> top = StatusRow.topItems(home);
        assertEquals(Arrays.asList(DockItem.block(DockBlock.PLACE, 0, 2), DockItem.block(DockBlock.READINGS, 2, 8)), top);
    }

    @Test
    public void theCardsPieceSwitchIsOneStep() {
        DockLayouts layouts = DockLayouts.linked(home(DockItem.block(DockBlock.STATUS, 0, 10)), DockLayoutDefaults.terminal());
        DockEdit.Result result = DockEdit.setStatusPieces(layouts, DockLayoutKind.HOME, DockEdit.Spot.of(0, 0, 0),
            StatusPieces.toggled(StatusPieces.ALL, StatusPieces.MARKS, false));
        assertTrue(result.isOk());
        assertNotNull(result.layouts());
        assertEquals(StatusPieces.CHIP | StatusPieces.READINGS,
            result.layouts().of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(0).pieces());
    }

    @Test
    public void aMergedOlderRowKeepsTheWidthsItsPiecesHad() {
        Map<String, String> lines = new LinkedHashMap<>();
        lines.put("bar.home.row.1", "chip*2 marks*2 readings*5");
        lines.put("bar.home.row.1.show", "keyboard down, every page");
        DockLayoutText.Result read = DockLayoutText.parse(lines, DockLayoutDefaults.shipped(true, false, false), null);
        assertTrue(read.problems().toString(), read.ok());
        DockLayout merged = StatusPieces.merged(read.layouts().of(DockLayoutKind.HOME));
        DockItem status = merged.rows().get(0).itemsOf(0).get(0);
        assertEquals(9, status.width());
        assertEquals(Arrays.asList(
            DockItem.block(DockBlock.PLACE, 0, 2),
            DockItem.block(DockBlock.MARKS, 2, 2),
            DockItem.block(DockBlock.READINGS, 4, 5)), StatusPieces.expand(status));
        // Written and read again, the widths stay; a Status that never had any splits by the rule.
        DockLayouts layouts = DockLayouts.linked(merged, DockLayoutDefaults.terminal());
        Map<String, String> written = DockLayoutText.format(layouts);
        assertEquals("status:chip.2+marks.2+readings.5*9", written.get("bar.home.row.1"));
        DockLayoutText.Result again = DockLayoutText.parse(written);
        assertTrue(again.problems().toString(), again.ok());
        assertEquals(layouts, again.layouts());
        assertEquals(StatusPieces.expand(status),
            StatusPieces.expand(again.layouts().of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(0)));
        // Resized, the carried widths no longer add up: the default rule takes over.
        assertFalse(status.withWidth(10).hasPieceCells());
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

    @Test
    public void aPieceTurnedOnGrowsATooNarrowStatusWhenThereIsRoomElseIsRefused() {
        DockItem narrow = DockItem.block(DockBlock.STATUS, 0, 2).withPieces(StatusPieces.CHIP);
        DockLayouts roomy = DockLayouts.linked(home(narrow), DockLayoutDefaults.terminal());
        DockEdit.Result grown = DockEdit.setStatusPieces(roomy, DockLayoutKind.HOME, DockEdit.Spot.of(0, 0, 0),
            StatusPieces.ALL);
        assertTrue(grown.isOk());
        DockItem item = grown.layouts().of(DockLayoutKind.HOME).rows().get(0).itemsOf(0).get(0);
        assertEquals(StatusPieces.ALL, item.pieces());
        assertEquals(6, item.width());
        DockLayouts boxed = DockLayouts.linked(home(narrow, DockItem.block(DockBlock.READINGS, 3, 2)),
            DockLayoutDefaults.terminal());
        DockEdit.Result refused = DockEdit.setStatusPieces(boxed, DockLayoutKind.HOME, DockEdit.Spot.of(0, 0, 0),
            StatusPieces.CHIP | StatusPieces.MARKS | StatusPieces.READINGS);
        assertFalse(refused.isOk());
        assertTrue(refused.message(), refused.message().contains("no room"));
    }

    @Test
    public void loosePiecesWithNoStatusAreOfferedOneByOne() {
        // A gap keeps the marks out of the merge: chip and readings stay loose beside each other's gap.
        DockLayout loose = home(DockItem.block(DockBlock.PLACE, 0, 2), DockItem.block(DockBlock.READINGS, 5, 3));
        assertEquals(Arrays.asList(DockBlock.MARKS), StatusRow.topAddable(loose));
        assertEquals(Collections.singletonList(DockBlock.STATUS), StatusRow.topAddable(home()));
        assertEquals(Collections.<DockBlock>emptyList(),
            StatusRow.topAddable(home(DockItem.block(DockBlock.STATUS, 0, 6))));
        boolean marks = false;
        boolean status = false;
        for (com.termux.app.controlbar.dock.edit.DockPickerCatalogue.Entry entry
            : com.termux.app.controlbar.dock.edit.DockPickerCatalogue.quick(loose, null, DockLayoutKind.HOME, com.termux.app.controlbar.StatusPlacement.DOCK)) {
            marks |= entry.block == DockBlock.MARKS;
            status |= entry.block == DockBlock.STATUS;
        }
        assertTrue("the missing piece is offered", marks);
        assertFalse("Status is not offered beside loose pieces", status);
    }
}
