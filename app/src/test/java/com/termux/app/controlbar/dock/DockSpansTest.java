package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.key;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rows as bands of lines and items more than one line tall (spec "Rows × columns and tall items"). */
public class DockSpansTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static Map<String, String> lines(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("bar.home.cells", "10");
        map.put("bar.terminal.cells", "10");
        map.put("bar.linux_apps", "follow");
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    private static DockLayouts parsed(Map<String, String> lines) {
        DockLayoutText.Result result = DockLayoutText.parse(lines);
        assertTrue(result.problems().toString(), result.ok());
        return result.layouts();
    }

    /** Home: a band of two lines, the apps two lines tall beside a pill on each line, and a second page. */
    private static DockLayouts tall() {
        DockItem apps = DockItem.block(DockBlock.PINNED_APPS, 0, 6 * C).withHeight(2);
        List<DockItem> page1 = Arrays.asList(apps,
            key("esc", 6, 1), key("tab", 7, 1),
            key("up", 6).withLine(1), key("down", 7, 1).withLine(1), key("left", 8, 1).withLine(1),
            key("enter", 9, 1).withLine(1).withHeight(1));
        List<DockItem> page2 = Arrays.asList(key("f1", 0).withHeight(2), key("f2", 1).withLine(1));
        DockRow band = TestGroups.grouped(new DockRow(Arrays.asList(page1, page2), DockRow.Show.ALWAYS, false, 2),
            0, TestGroups.group(0, 6 * C, 2 * C), TestGroups.group(1, 7 * C, 2 * C));
        DockLayout home = DockLayout.of(Collections.singletonList(band));
        return DockLayouts.linked(home, DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("esc", 0))))));
    }

    @Test
    public void anOldLineReadsAsOneLineRowsOfOneLineItems() {
        DockLayouts layouts = parsed(lines(
            "bar.home.row.1", "apps*4 (esc tab) . search",
            "bar.home.row.1.page.2", "f1 f2",
            "bar.terminal.row.1", "esc"));
        DockRow row = layouts.of(DockLayoutKind.HOME).rows().get(0);
        assertEquals(1, row.lines());
        for (List<DockItem> page : row.pages()) {
            for (DockItem item : page) {
                assertEquals(0, item.line());
                assertEquals(1, item.height());
            }
        }
        assertEquals(DockItem.block(DockBlock.PINNED_APPS, 0, 4 * C), row.pages().get(0).get(0));
    }

    @Test
    public void aBandOfLinesRoundTripsExactly() {
        DockLayouts layouts = tall();
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        Map<String, String> text = DockLayoutText.format(layouts);
        assertEquals("apps*60%x2 (esc*10% tab*10%)", text.get("bar.home.row.1"));
        assertEquals(".*60% up*10% (down*10% left*10%) enter*10%", text.get("bar.home.row.1.line.2"));
        assertEquals("f1*10%x2", text.get("bar.home.row.1.page.2"));
        assertEquals(".*10% f2*10%", text.get("bar.home.row.1.page.2.line.2"));
        DockLayoutText.Result back = DockLayoutText.parse(text);
        assertTrue(back.problems().toString(), back.ok());
        assertEquals(layouts, back.layouts());
        assertEquals(text, DockLayoutText.format(back.layouts()));
    }

    @Test
    public void aOneLineLayoutFormatsWithNoLineKeys() {
        Map<String, String> text = DockLayoutText.format(DockLayoutDefaults.shipped(true, false, false));
        for (String key : text.keySet()) assertFalse(key, key.contains(".line."));
        for (String value : text.values()) assertFalse(value, value.matches(".*\\*[0-9.]+%x\\d+.*"));
    }

    @Test
    public void anEmptySecondLineStillCountsTowardTheBand() {
        DockLayouts layouts = parsed(lines(
            "bar.home.row.1", "apps*4x2",
            "bar.home.row.1.line.2", "",
            "bar.terminal.row.1", "esc"));
        assertEquals(2, layouts.of(DockLayoutKind.HOME).rows().get(0).lines());
    }

    @Test
    public void aLineAfterAGapIsAProblem() {
        DockLayoutText.Result result = DockLayoutText.parse(lines(
            "bar.home.row.1", "esc",
            "bar.home.row.1.line.3", "tab",
            "bar.terminal.row.1", "esc"));
        assertFalse(result.ok());
        assertEquals("bar.home.row.1.line.3", result.problems().get(0).id());
    }

    @Test
    public void aBadHeightIsAProblem() {
        assertFalse(DockLayoutText.parse(lines("bar.home.row.1", "apps*4x0", "bar.terminal.row.1", "esc")).ok());
        assertFalse(DockLayoutText.parse(lines("bar.home.row.1", "apps*4x", "bar.terminal.row.1", "esc")).ok());
    }

    @Test
    public void theRowLimitCountsLines() {
        DockRow band = new DockRow(Collections.singletonList(Collections.<DockItem>emptyList()),
            DockRow.Show.KEYBOARD_DOWN, false, 2);
        DockRow one = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.<DockItem>emptyList());
        assertFalse(DockLimits.check(DockLayout.of(Arrays.asList(band, one, one))).isProblem());
        assertEquals(DockLimits.Reason.TOO_MANY_ROWS_KEYBOARD_DOWN,
            DockLimits.check(DockLayout.of(Arrays.asList(band, one, one, one))).reason());
    }

    @Test
    public void aTallItemCoversTheCellsUnderIt() {
        DockRow row = new DockRow(Collections.singletonList(Arrays.asList(
            key("esc", 0).withHeight(2), key("tab", 0).withLine(1))), DockRow.Show.ALWAYS, false, 2);
        assertEquals(DockLimits.Reason.ITEMS_OVERLAP, DockLimits.check(DockLayout.of(Collections.singletonList(row))).reason());
    }

    @Test
    public void anItemPastTheBandsLastLineIsOutside() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("esc", 0).withHeight(2)));
        assertEquals(DockLimits.Reason.ITEM_OUTSIDE_CELLS, DockLimits.check(DockLayout.of(Collections.singletonList(row))).reason());
    }

    @Test
    public void onlyButtonsThePinnedAppsAndThePlaceReelAreTall() {
        DockRow reel = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.PLACE, 0, C).withHeight(2))), DockRow.Show.ALWAYS, false, 2);
        assertFalse(DockLimits.check(DockLayout.of(Collections.singletonList(reel))).isProblem());
        DockRow chip = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.MARKS, 0, 2 * C).withHeight(2))), DockRow.Show.ALWAYS, false, 2);
        assertEquals(DockLimits.Reason.ONE_LINE, DockLimits.check(DockLayout.of(Collections.singletonList(chip))).reason());
    }

    /** A sized item (the clock, weather, readings, Now playing, notifications) stands one to three lines. */
    @Test
    public void aSizedItemStandsUpToThreeLines() {
        DockRow three = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.WEATHER, 0, 5 * C).withHeight(3))), DockRow.Show.ALWAYS, false, 3);
        assertFalse(DockLimits.check(DockLayout.of(Collections.singletonList(three))).isProblem());
        DockRow four = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.CLOCK, 0, 5 * C).withHeight(4))), DockRow.Show.ALWAYS, false, 4);
        DockLimits.Problem tooTall = null;
        for (DockLimits.Problem problem : DockLimits.all(DockLayout.of(Collections.singletonList(four)))) {
            if (problem.reason() == DockLimits.Reason.ONE_LINE) tooTall = problem;
        }
        org.junit.Assert.assertNotNull("four lines is too tall for the clock", tooTall);
        assertEquals("The clock is at most 3 rows tall.", tooTall.message());
        assertFalse("the A-Z strip stays one line", DockLimits.mayBeTall(DockBlock.AZ));
        // The card's Height: three is fine, four is refused in the same words.
        DockRow tall = new DockRow(Collections.singletonList(Collections.singletonList(
            DockItem.block(DockBlock.WEATHER, 0, 5 * C).withHeight(3))), DockRow.Show.ALWAYS, false, 4);
        DockLayouts layouts = terminal(tall);
        com.termux.app.controlbar.dock.edit.DockEdit.Result fourHigh = com.termux.app.controlbar.dock.edit.DockEdit.setHeight(
            layouts, DockLayoutKind.TERMINAL, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 0), 4);
        assertFalse(fourHigh.isOk());
        assertEquals("The weather is at most 3 rows tall.", fourHigh.message());
        assertFalse(DockLimits.mayBeTall(DockBlock.TEXT_SIZE));
    }

    @Test
    public void twoRowsJoinIntoABandAndSplitBackWhereNothingCrosses() {
        DockRow upper = TestGroups.grouped(DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(key("esc", 0, 1), key("tab", 1, 1))), 0, TestGroups.group(0, 0, 2 * C));
        DockRow lower = TestGroups.grouped(new DockRow(Arrays.asList(Arrays.asList(key("up", 0, 1)),
            Collections.singletonList(key("f1", 0))), DockRow.Show.ALWAYS, false), 0, TestGroups.group(0, 0, 1 * C));
        assertTrue(upper.joinsWith(lower));
        assertFalse(upper.joinsWith(lower.withShow(DockRow.Show.TYPING)));
        DockRow band = upper.joinedWith(lower);
        assertEquals(2, band.lines());
        assertEquals(2, band.pages().size());
        assertEquals(1, band.pages().get(0).get(2).line());
        assertFalse(band.crosses(1));
        List<DockRow> parts = band.splitAtOpenLines();
        assertEquals(2, parts.size());
        assertEquals(upper.pages().get(0), parts.get(0).pages().get(0));
        assertEquals(lower.pages(), parts.get(1).pages());
        // A tall item across the line keeps the band whole.
        DockRow crossed = band.withPage(0, Arrays.asList(key("esc", 5).withHeight(2)));
        assertTrue(crossed.crosses(1));
        assertEquals(Collections.singletonList(crossed), crossed.splitAtOpenLines());
    }

    /** Home: a two-line band holding a tall esc, then {@code below}; Terminal one esc. */
    private static DockLayouts dragged(DockRow below) {
        DockRow upper = new DockRow(Collections.singletonList(Collections.singletonList(key("esc", 0).withHeight(2))),
            DockRow.Show.KEYBOARD_DOWN, false, 2);
        DockLayout home = DockLayout.of(Arrays.asList(upper, below));
        return DockLayouts.linked(home, DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("esc", 0))))));
    }

    @Test
    public void aTallItemDraggedToAnotherRowKeepsItsHeightOnTheLineUnderTheFinger() {
        DockRow band = new DockRow(Collections.singletonList(Collections.singletonList(key("tab", 0))),
            DockRow.Show.KEYBOARD_DOWN, false, 2);
        DockLayouts layouts = dragged(band);
        com.termux.app.controlbar.dock.edit.DockEdit.Spot esc =
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 0, 0);
        com.termux.app.controlbar.dock.edit.DockEdit.Result moved =
            com.termux.app.controlbar.dock.edit.DockEdit.move(layouts, DockLayoutKind.HOME, esc, 1, 0, 3 * C, 0);
        assertTrue(moved.message(), moved.isOk());
        // The upper band lost its only crossing and split into two empty rows: the drop's row is the third now.
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(2, 0, 3 * C, 0), moved.spot());
        DockItem landed = moved.layouts().of(DockLayoutKind.HOME).rows().get(2).pages().get(0).get(1);
        assertEquals(3 * C, landed.first());
        assertEquals(0, landed.line());
        assertEquals(2, landed.height());
        // On the band's second line its lines would run past the band: refused, in plain words.
        com.termux.app.controlbar.dock.edit.DockEdit.Result low =
            com.termux.app.controlbar.dock.edit.DockEdit.move(layouts, DockLayoutKind.HOME, esc, 1, 0, 3 * C, 1);
        assertFalse(low.isOk());
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.TOO_TALL_THERE, low.message());
        assertEquals(com.termux.app.controlbar.dock.DockRefusal.TOO_TALL_THERE, low.reason());
    }

    @Test
    public void aTallItemDoesNotFitAOneLineRowAndKeepsItsLineInItsOwn() {
        DockRow one = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.singletonList(key("tab", 0)));
        DockLayouts layouts = dragged(one);
        com.termux.app.controlbar.dock.edit.DockEdit.Spot esc =
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 0, 0);
        com.termux.app.controlbar.dock.edit.DockEdit.Result into =
            com.termux.app.controlbar.dock.edit.DockEdit.move(layouts, DockLayoutKind.HOME, esc, 1, 0, 3 * C, 0);
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.TOO_TALL_THERE, into.message());
        // Along its own row it keeps its line and height.
        com.termux.app.controlbar.dock.edit.DockEdit.Result along =
            com.termux.app.controlbar.dock.edit.DockEdit.move(layouts, DockLayoutKind.HOME, esc, 0, 0, 4 * C);
        assertTrue(along.message(), along.isOk());
        DockItem kept = along.layouts().of(DockLayoutKind.HOME).rows().get(0).pages().get(0).get(0);
        assertEquals(4 * C, kept.first());
        assertEquals(0, kept.line());
        assertEquals(2, kept.height());
    }

    /** Terminal: a band of three lines, a tall button from line 2 down beside a button above it. */
    private static DockLayouts tallFromLineTwo() {
        DockItem tall = DockItem.button(DockButton.of(DockAct.key("tab")), 3 * C, 2 * C).withLine(1).withHeight(2);
        DockRow band = new DockRow(Collections.singletonList(Arrays.asList(key("esc", 3), tall)),
            DockRow.Show.ALWAYS, false).withLines(3);
        return DockLayouts.linked(DockLayoutDefaults.home(false, false, false),
            DockLayout.of(Collections.singletonList(band)));
    }

    @Test
    public void changingWhatATallLowerButtonDoesKeepsItsCellsAndLines() {
        DockLayouts layouts = tallFromLineTwo();
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        com.termux.app.controlbar.dock.edit.DockEdit.Result result = com.termux.app.controlbar.dock.edit.DockEdit.setButton(
            layouts, DockLayoutKind.TERMINAL, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 3 * C, 1),
            DockButton.of(DockAct.key("enter")));
        assertTrue(result.message(), result.isOk());
        DockItem changed = null;
        for (DockItem item : result.layouts().of(DockLayoutKind.TERMINAL).itemsOf(0, 0)) {
            if (item.button().tap().equals(DockAct.key("enter"))) changed = item;
        }
        assertEquals(3 * C, changed.first());
        assertEquals(2 * C, changed.width());
        assertEquals(1, changed.line());
        assertEquals(2, changed.height());
    }

    @Test
    public void addingAndRemovingAnUnrelatedPageKeepsATwoLineBand() {
        DockLayouts layouts = tall();
        com.termux.app.controlbar.dock.edit.DockEdit.Result added = com.termux.app.controlbar.dock.edit.DockEdit.addPage(
            layouts, DockLayoutKind.HOME, 0);
        assertTrue(added.message(), added.isOk());
        DockRow grown = added.layouts().of(DockLayoutKind.HOME).rows().get(0);
        assertEquals(2, grown.lines());
        assertEquals(3, grown.pages().size());
        com.termux.app.controlbar.dock.edit.DockEdit.Result removed = com.termux.app.controlbar.dock.edit.DockEdit.removePage(
            added.layouts(), DockLayoutKind.HOME, 0, 2);
        assertTrue(removed.message(), removed.isOk());
        assertEquals(layouts.of(DockLayoutKind.HOME), removed.layouts().of(DockLayoutKind.HOME));
    }

    /** A button has no block and so no "at most" wording: past its rows it is refused, never thrown on. */
    @Test
    public void aButtonTallerThanItsRowsIsRefusedNotThrown() {
        DockLayouts layouts = crossedOnce();
        for (int height = 4; height <= 6; height++) {
            com.termux.app.controlbar.dock.edit.DockEdit.Result taller = com.termux.app.controlbar.dock.edit.DockEdit.setHeight(
                layouts, DockLayoutKind.TERMINAL, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, C), height);
            assertFalse("height " + height, taller.isOk());
        }
    }

    /** Terminal: {@code rows} as its layout; Home as shipped. */
    private static DockLayouts terminal(DockRow... rows) {
        return DockLayouts.linked(DockLayoutDefaults.home(false, false, false), DockLayout.of(Arrays.asList(rows)));
    }

    /** Terminal, keyboard down: a two-line band, tab on line 1 beside a tall esc; then a one-line row. */
    private static DockLayouts crossedOnce() {
        DockRow band = new DockRow(Arrays.asList(
            Arrays.asList(key("tab", 0), key("esc", 1).withHeight(2)),
            Collections.singletonList(key("f1", 0))), DockRow.Show.KEYBOARD_DOWN, false, 2);
        DockRow below = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.singletonList(key("up", 0)));
        return terminal(band, below);
    }

    @Test
    public void moveLastCrossingSplitsSourceAndRemapsDestination() {
        DockLayouts layouts = crossedOnce();
        assertFalse(DockLimits.all(layouts).toString(), DockLimits.check(layouts).isProblem());
        // Shrinking the only crossing splits the band where it stood.
        com.termux.app.controlbar.dock.edit.DockEdit.Result shorter = com.termux.app.controlbar.dock.edit.DockEdit.setHeight(
            layouts, DockLayoutKind.TERMINAL, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, C), 1);
        assertTrue(shorter.message(), shorter.isOk());
        List<DockRow> split = shorter.layouts().of(DockLayoutKind.TERMINAL).rows();
        assertEquals(3, split.size());
        // Moving a tall item out: the source band splits, the destination is remapped.
        com.termux.app.controlbar.dock.edit.DockEdit.Result moved = com.termux.app.controlbar.dock.edit.DockEdit.move(
            terminal(crossedOnce().of(DockLayoutKind.TERMINAL).rows().get(0),
                new DockRow(Collections.singletonList(Collections.singletonList(key("up", 0))),
                    DockRow.Show.KEYBOARD_DOWN, false, 2)),
            DockLayoutKind.TERMINAL, com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, C), 1, 0, 4 * C, 0);
        assertTrue(moved.message(), moved.isOk());
        List<DockRow> rows = moved.layouts().of(DockLayoutKind.TERMINAL).rows();
        assertEquals("the source band split at its line nothing crosses any more", 3, rows.size());
        assertEquals(1, rows.get(0).lines());
        assertEquals(1, rows.get(1).lines());
        assertEquals(key("tab", 0), rows.get(0).itemAt(0, 0, 0));
        assertTrue("the emptied lower line can be taken away", rows.get(1).pages().get(0).isEmpty());
        assertEquals("its second page keeps f1", key("f1", 0), rows.get(0).itemAt(1, 0, 0));
        // The destination kept its two lines (the esc crosses them) and the spot names the moved esc.
        assertEquals(2, rows.get(2).lines());
        com.termux.app.controlbar.dock.edit.DockEdit.Spot spot = moved.spot();
        assertEquals(com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(2, 0, 4 * C, 0), spot);
        DockItem esc = rows.get(spot.row).itemAt(spot.page, spot.line, spot.first);
        assertEquals(DockButton.of(DockAct.key("esc")), esc.button());
        assertEquals(2, esc.height());
        assertFalse(DockLimits.check(moved.layouts()).isProblem());
    }

    @Test
    public void movingARowSplitsNoBand() {
        // A crossed band over a stored band nothing crosses: swapped whole, each keeps its lines.
        DockRow crossed = new DockRow(Collections.singletonList(Collections.singletonList(key("esc", 0).withHeight(2))),
            DockRow.Show.KEYBOARD_DOWN, false, 2);
        DockRow open = new DockRow(Collections.singletonList(Collections.singletonList(key("tab", 0))),
            DockRow.Show.KEYBOARD_DOWN, false, 2);
        com.termux.app.controlbar.dock.edit.DockEdit.Result moved = com.termux.app.controlbar.dock.edit.DockEdit.moveRow(
            terminal(crossed, open), DockLayoutKind.TERMINAL, 0, 1);
        assertTrue(moved.message(), moved.isOk());
        assertEquals(Arrays.asList(open, crossed), moved.layouts().of(DockLayoutKind.TERMINAL).rows());
    }

    @Test
    public void removePageWithLastCrossingSplitsBand() {
        // The band's only crossing is a tall f1 on its second page.
        DockRow band = new DockRow(Arrays.asList(
            Arrays.asList(key("tab", 0), key("esc", 1).withLine(1)),
            Collections.singletonList(key("f1", 0).withHeight(2))), DockRow.Show.ALWAYS, false, 2);
        DockLayouts layouts = terminal(band);
        assertTrue(band.crosses(1));
        com.termux.app.controlbar.dock.edit.DockEdit.Result removed = com.termux.app.controlbar.dock.edit.DockEdit.removePage(
            layouts, DockLayoutKind.TERMINAL, 0, 1);
        assertTrue(removed.message(), removed.isOk());
        List<DockRow> rows = removed.layouts().of(DockLayoutKind.TERMINAL).rows();
        assertEquals(2, rows.size());
        assertEquals(key("tab", 0), rows.get(0).itemAt(0, 0, 0));
        assertEquals(key("esc", 1), rows.get(1).itemAt(0, 0, C));
        // Only an uncrossed line splits: removing an unrelated page keeps a crossed band whole.
        DockRow crossed = band.withPage(0, Arrays.asList(key("tab", 0).withHeight(2), key("esc", 1).withLine(1)));
        com.termux.app.controlbar.dock.edit.DockEdit.Result kept = com.termux.app.controlbar.dock.edit.DockEdit.removePage(
            terminal(crossed), DockLayoutKind.TERMINAL, 0, 1);
        assertTrue(kept.message(), kept.isOk());
        assertEquals(1, kept.layouts().of(DockLayoutKind.TERMINAL).rows().size());
        assertEquals(2, kept.layouts().of(DockLayoutKind.TERMINAL).rows().get(0).lines());
    }

    @Test
    public void replacingABlockWithAButtonIsCappedInWidth() {
        DockLayouts layouts = tall();
        com.termux.app.controlbar.dock.edit.DockEdit.Result result = com.termux.app.controlbar.dock.edit.DockEdit.replace(layouts, DockLayoutKind.HOME,
            com.termux.app.controlbar.dock.edit.DockEdit.Spot.of(0, 0, 0), DockButton.of(DockAct.key("x")), null);
        assertTrue(result.message(), result.isOk());
        DockItem put = result.layouts().of(DockLayoutKind.HOME).rows().get(0).itemAt(0, 0, 0);
        assertEquals("a block as wide as six cells gives a standard-width button, not a stretched one",
            DockLayout.STANDARD_WIDTH, put.width());
        assertFalse(put.isBlock());
    }

    @Test
    public void noChangeBothRemovesACrossingAndChangesTheRowCount() {
        // The paths that change the row count (add, remove, join by growing) take no crossing of
        // another band away, so settledParts matching bands by index loses nothing.
        DockLayouts layouts = crossedOnce();
        com.termux.app.controlbar.dock.edit.DockEdit.Result removed = com.termux.app.controlbar.dock.edit.DockEdit.removeRow(layouts, DockLayoutKind.TERMINAL, 1);
        assertTrue(removed.message(), removed.isOk());
        DockRow band = removed.layouts().of(DockLayoutKind.TERMINAL).rows().get(0);
        assertEquals("the crossing band stays joined", 2, band.lines());
        assertTrue(band.crosses(1));
        com.termux.app.controlbar.dock.edit.DockEdit.Result added = com.termux.app.controlbar.dock.edit.DockEdit.addRow(layouts, DockLayoutKind.TERMINAL, 0, DockRow.Show.ALWAYS);
        assertTrue(added.message(), added.isOk());
        assertEquals(2, added.layouts().of(DockLayoutKind.TERMINAL).rows().get(0).lines());
    }
}
