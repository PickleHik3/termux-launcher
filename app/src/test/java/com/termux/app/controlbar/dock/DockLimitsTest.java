package com.termux.app.controlbar.dock;

import static com.termux.app.controlbar.dock.DockTestKit.always;
import static com.termux.app.controlbar.dock.DockTestKit.block;
import static com.termux.app.controlbar.dock.DockTestKit.key;
import static com.termux.app.controlbar.dock.DockTestKit.layout;
import static com.termux.app.controlbar.dock.DockTestKit.row;
import static com.termux.app.controlbar.dock.DockTestKit.rowsOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Every refusal of {@link DockLimits}, and what it lets through. */
public class DockLimitsTest {

    private static DockLimits.Problem check(DockLayout layout) {
        return DockLimits.check(layout);
    }

    @Test
    public void theShippedLayoutsPass() {
        for (int flags = 0; flags < 8; flags++) {
            DockLayouts shipped = DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
            assertFalse(DockLimits.check(shipped).isProblem());
        }
        assertFalse(check(DockLayout.empty()).isProblem());
    }

    @Test
    public void cellsAndRowHeightStayInTheirRanges() {
        DockLayout layout = layout(always(key("a", 0)));
        assertFalse(check(layout.withCells(DockLayout.MIN_CELLS)).isProblem());
        assertFalse(check(layout.withCells(DockLayout.MAX_CELLS)).isProblem());
        assertEquals(DockLimits.Reason.CELLS_OUT_OF_RANGE,
            check(layout.withCells(DockLayout.MIN_CELLS - 1)).reason());
        assertEquals(DockLimits.Reason.CELLS_OUT_OF_RANGE,
            check(layout.withCells(DockLayout.MAX_CELLS + 1)).reason());
        assertFalse(check(layout.withRowHeightDp(DockLayout.MIN_ROW_HEIGHT_DP)).isProblem());
        assertFalse(check(layout.withRowHeightDp(DockLayout.MAX_ROW_HEIGHT_DP)).isProblem());
        assertEquals(DockLimits.Reason.ROW_HEIGHT_OUT_OF_RANGE,
            check(layout.withRowHeightDp(DockLayout.MIN_ROW_HEIGHT_DP - 1)).reason());
        assertEquals(DockLimits.Reason.ROW_HEIGHT_OUT_OF_RANGE,
            check(layout.withRowHeightDp(DockLayout.MAX_ROW_HEIGHT_DP + 1)).reason());
    }

    @Test
    public void atMostFourRowsShowWithTheKeyboardDown() {
        assertFalse(check(rowsOf(4, DockRow.Show.KEYBOARD_DOWN)).isProblem());
        DockLimits.Problem problem = check(rowsOf(5, DockRow.Show.KEYBOARD_DOWN));
        assertEquals(DockLimits.Reason.TOO_MANY_ROWS_KEYBOARD_DOWN, problem.reason());
        assertEquals(4, problem.row());
        // Rows that show only while typing do not count against the keyboard down limit.
        assertFalse(check(rowsOf(3, DockRow.Show.TYPING)).isProblem());
    }

    @Test
    public void atMostThreeRowsShowWhileTyping() {
        assertFalse(check(rowsOf(3, DockRow.Show.TYPING)).isProblem());
        DockLimits.Problem problem = check(rowsOf(4, DockRow.Show.TYPING));
        assertEquals(DockLimits.Reason.TOO_MANY_ROWS_TYPING, problem.reason());
        assertEquals(3, problem.row());
    }

    @Test
    public void aRowMarkedAlwaysCountsInBothStates() {
        List<DockRow> rows = new ArrayList<>();
        for (int i = 0; i < 3; i++) rows.add(row(DockRow.Show.ALWAYS, false, key("a", 0)));
        rows.add(row(DockRow.Show.TYPING, false, key("a", 0)));
        // Three always rows and a typing row make four while typing.
        assertEquals(DockLimits.Reason.TOO_MANY_ROWS_TYPING, check(DockLayout.of(rows)).reason());
        rows.set(3, row(DockRow.Show.KEYBOARD_DOWN, false, key("a", 0)));
        assertFalse(check(DockLayout.of(rows)).isProblem());
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, false, key("a", 0)));
        assertEquals(DockLimits.Reason.TOO_MANY_ROWS_KEYBOARD_DOWN, check(DockLayout.of(rows)).reason());
    }

    @Test
    public void theAzStripIsNotCounted() {
        List<DockRow> rows = new ArrayList<>();
        for (int i = 0; i < 2; i++) rows.add(row(DockRow.Show.ALWAYS, false, key("a", 0)));
        rows.add(row(DockRow.Show.KEYBOARD_DOWN, false, key("a", 0)));
        rows.add(always(block(DockBlock.PINNED_APPS, 0, 10)));
        rows.add(always(block(DockBlock.AZ, 0, 10)));
        assertFalse(check(DockLayout.of(rows)).isProblem());
    }

    @Test
    public void anItemMustBeAtLeastOneCellWide() {
        DockLimits.Problem problem = check(layout(always(key("a", 0, 0))));
        assertEquals(DockLimits.Reason.BAD_WIDTH, problem.reason());
        assertEquals(0, problem.row());
        assertEquals(0, problem.page());
        assertEquals(0, problem.item());
    }

    @Test
    public void anItemMustLieInsideTheCells() {
        assertFalse(check(layout(always(key("a", 9)))).isProblem());
        assertFalse(check(layout(always(block(DockBlock.PINNED_APPS, 0, 10)))).isProblem());
        assertEquals(DockLimits.Reason.ITEM_OUTSIDE_CELLS, check(layout(always(key("a", 10)))).reason());
        assertEquals(DockLimits.Reason.ITEM_OUTSIDE_CELLS, check(layout(always(key("a", -1)))).reason());
        assertEquals(DockLimits.Reason.ITEM_OUTSIDE_CELLS,
            check(layout(always(block(DockBlock.PLACE, 5, 6)))).reason());
        // The same item is fine in a wider layout.
        assertFalse(check(layout(always(key("a", 10))).withCells(12)).isProblem());
    }

    @Test
    public void itemsInARowMustNotOverlap() {
        assertFalse(check(layout(always(key("a", 0), key("b", 1)))).isProblem());
        DockLimits.Problem problem = check(layout(always(key("a", 0, 2), key("b", 1))));
        assertEquals(DockLimits.Reason.ITEMS_OVERLAP, problem.reason());
        assertEquals(1, problem.item());
        assertEquals(DockLimits.Reason.ITEMS_OVERLAP, check(layout(always(key("a", 3), key("b", 3)))).reason());
    }

    @Test
    public void anActThatCannotBeStoredIsRefused() {
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(key("two words", 0)))).reason());
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(key("", 0)))).reason());
        DockButton lineBreak = DockButton.of(DockAct.text("a\nb", false));
        assertEquals(DockLimits.Reason.BAD_ACT,
            check(layout(always(DockItem.button(lineBreak, 0)))).reason());
        DockButton empty = DockButton.of(DockAct.text("", true));
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(DockItem.button(empty, 0)))).reason());
        DockButton meta = DockButton.of(DockAct.modifier("meta"));
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(DockItem.button(meta, 0)))).reason());
        DockButton badUp = new DockButton(DockAct.key("a"), DockAct.key("b c"), null, null);
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(DockItem.button(badUp, 0)))).reason());
        DockButton noPackage = DockButton.of(DockAct.app("/Main"));
        assertEquals(DockLimits.Reason.BAD_ACT, check(layout(always(DockItem.button(noPackage, 0)))).reason());
    }

    @Test
    public void aButtonNameMustBeSayable() {
        DockButton bad = new DockButton(DockAct.text("ls", true), null, null, "Bad Name");
        assertEquals(DockLimits.Reason.BAD_NAME, check(layout(always(DockItem.button(bad, 0)))).reason());
        DockButton block = new DockButton(DockAct.text("ls", true), null, null, "chip");
        assertEquals(DockLimits.Reason.BAD_NAME, check(layout(always(DockItem.button(block, 0)))).reason());
        assertTrue(DockButton.isValidName("git-status_2"));
        // In the named buttons too.
        DockLayouts layouts = DockTestKit.linked(DockLayout.empty(), DockLayout.empty())
            .withButton(bad);
        DockLimits.Problem problem = DockLimits.check(layouts);
        assertEquals(DockLimits.Reason.BAD_NAME, problem.reason());
        assertEquals("Bad Name", problem.name());
    }

    @Test
    public void aButtonOnlyADefinitionCanSayNeedsItsName() {
        DockButton text = DockButton.of(DockAct.text("git status", true));
        DockLayouts layouts = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(text, 0))));
        DockLimits.Problem problem = DockLimits.check(layouts);
        assertEquals(DockLimits.Reason.UNNAMED_BUTTON, problem.reason());
        assertEquals(DockLayoutKind.TERMINAL, problem.layout());
        assertEquals(0, problem.row());
        // A second key and a label need a name as well.
        DockButton withUp = new DockButton(DockAct.key("a"), DockAct.key("b"), null, null);
        DockButton labelled = new DockButton(DockAct.key("a"), null, "A", null);
        for (DockButton button : new DockButton[] {withUp, labelled}) {
            assertEquals(DockLimits.Reason.UNNAMED_BUTTON, DockLimits.check(DockTestKit.linked(
                DockLayout.empty(), layout(always(DockItem.button(button, 0))))).reason());
        }
        // A key that a bare word would read as something else needs one too.
        DockButton searchKey = DockButton.of(DockAct.key("search"));
        assertEquals(DockLimits.Reason.UNNAMED_BUTTON, DockLimits.check(DockTestKit.linked(
            DockLayout.empty(), layout(always(DockItem.button(searchKey, 0))))).reason());
        // An action outside the tools has a bare word of its own: action:<id>.
        assertFalse(DockLimits.check(DockTestKit.linked(DockLayout.empty(),
            layout(always(DockItem.button(DockButton.of(DockAct.action("palette.open")), 0))))).isProblem());
        // Named and defined, it is fine.
        DockButton named = text.withName("gs");
        DockLayouts fine = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(named, 0))))
            .withButton(named);
        assertFalse(DockLimits.check(fine).isProblem());
    }

    @Test
    public void aNamedButtonMustBeTheDefinitionOfItsName() {
        DockButton gs = new DockButton(DockAct.text("git status", true), null, null, "gs");
        DockLayouts undefined = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(gs, 0))));
        DockLimits.Problem problem = DockLimits.check(undefined);
        assertEquals(DockLimits.Reason.NAME_MISMATCH, problem.reason());
        assertEquals("gs", problem.name());
        DockButton other = new DockButton(DockAct.text("git stash", true), null, null, "gs");
        // Redefining a name updates its placed copies, so the redefinition leaves no mismatch.
        assertFalse(DockLimits.check(undefined.withButton(other)).isProblem());
        assertFalse(DockLimits.check(undefined.withButton(gs)).isProblem());
    }

    @Test
    public void checkReturnsTheFirstProblemAndAllListsEveryOne() {
        DockLayout layout = layout(always(key("a", 0, 1), key("b", 0, 1)))
            .withCells(DockLayout.MAX_CELLS + 1).withRowHeightDp(1);
        List<DockLimits.Problem> all = DockLimits.all(layout);
        assertEquals(3, all.size());
        assertEquals(all.get(0), check(layout));
        assertEquals(DockLimits.Reason.CELLS_OUT_OF_RANGE, all.get(0).reason());
        assertEquals(DockLimits.Reason.ROW_HEIGHT_OUT_OF_RANGE, all.get(1).reason());
        assertEquals(DockLimits.Reason.ITEMS_OVERLAP, all.get(2).reason());
        assertFalse(DockLimits.check(DockLayout.empty()).isProblem());
        assertEquals(DockLimits.Reason.NONE, DockLimits.Problem.none().reason());
        assertTrue(DockLimits.all(DockLayout.empty().withRows(Collections.<DockRow>emptyList())).isEmpty());
    }

    @Test
    public void everyProblemHasWordsForTheEditor() {
        for (DockLimits.Reason reason : DockLimits.Reason.values()) {
            if (reason == DockLimits.Reason.NONE) continue;
            DockLimits.Problem problem = new DockLimits.Problem(null, reason, -1, -1, -1, null);
            assertFalse(reason + " has no message", problem.message().isEmpty());
        }
    }

    @Test
    public void theAzItemStandsInAnyRowAmongOthersAndAnAzRowOfItsOwnIsNotCounted() {
        // Among others, on a page of its own row, on a later page: an item like any other.
        assertFalse(DockLimits.check(layout(always(block(DockBlock.AZ, 0, 6), key("a", 6)))).isProblem());
        assertFalse(DockLimits.check(layout(always(block(DockBlock.AZ, 0, 10)))).isProblem());
        // Narrower than the fold's least (a stored layout from before it) still stands: it is
        // drawn at its width. The editor never offers a width under the least (DockEdit).
        assertFalse(DockLimits.check(layout(always(block(DockBlock.AZ, 0, 2)))).isProblem());
        // The dedicated row is fine and is not a counted row.
        assertFalse(DockLimits.check(layout(always(block(DockBlock.PINNED_APPS, 0, 10)),
            always(block(DockBlock.AZ, 0, 10)))).isProblem());
        // A row sharing its line with the item is counted like any row.
        assertTrue(always(block(DockBlock.AZ, 0, 6), key("a", 6)).countsAsRow());
        assertFalse(always(block(DockBlock.AZ, 0, 6)).countsAsRow());
        List<DockRow> rows = new ArrayList<>();
        for (int i = 0; i < DockLimits.MAX_ROWS_TYPING - 1; i++) rows.add(row(DockRow.Show.ALWAYS, false, key("a", 0)));
        rows.add(always(block(DockBlock.PINNED_APPS, 0, 10)));
        rows.add(always(block(DockBlock.AZ, 0, 10)));
        assertFalse(DockLimits.check(DockLayout.of(rows)).isProblem());
    }

    @Test
    public void aNamedButtonCannotUseAShortNameAsItsActionOrHaveAMultiLineLabel() {
        DockButton menu = new DockButton(DockAct.action("menu"), null, null, "m");
        DockLayouts layouts = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(menu, 0))))
            .withButton(menu);
        assertTrue(DockLimits.check(layouts).isProblem());
        for (String label : new String[] {"a\nb", "a\rb"}) {
            DockButton multi = new DockButton(DockAct.key("tab"), null, label, "ml");
            DockLayouts l = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(multi, 0))))
                .withButton(multi);
            assertEquals(DockLimits.Reason.BAD_ACT, DockLimits.check(l).reason());
        }
    }

    @Test
    public void theStripNeedsNoPinnedAppsAndIsNoRowOfTheLimit() {
        DockItem az = block(DockBlock.AZ, 0, 10);
        assertFalse(check(layout(always(key("a", 0)), always(az))).isProblem());
        // The most rows the keyboard allows, and the strip: the strip is not one more.
        DockRow[] full = new DockRow[DockLimits.MAX_ROWS_TYPING + 1];
        for (int i = 0; i < DockLimits.MAX_ROWS_TYPING; i++) full[i] = always(key("k" + i, 0));
        full[DockLimits.MAX_ROWS_TYPING] = always(az);
        assertFalse(check(layout(full)).isProblem());
    }

    @Test
    public void aSideRowHoldsOnlyTheStripAndOneSideHoldsOne() {
        DockItem az = block(DockBlock.AZ, 0, 10);
        assertFalse(check(layout(always(key("a", 0)), row(DockRow.Show.LEFT, true, az))).isProblem());
        assertFalse(check(layout(always(key("a", 0)), row(DockRow.Show.RIGHT, true, az))).isProblem());
        // A button row cannot stand on a side.
        assertEquals(DockLimits.Reason.BAD_SIDE_ROW,
            check(layout(row(DockRow.Show.LEFT, true, key("a", 0)))).reason());
        // Two strips on sides are two strips on one Home.
        assertEquals(DockLimits.Reason.BAD_SIDE_ROW,
            check(layout(row(DockRow.Show.LEFT, true, az), row(DockRow.Show.RIGHT, true, az))).reason());
    }

    @Test
    public void theStripDoesNotFitOnTop() {
        assertFalse(com.termux.app.controlbar.dock.StatusItems.fitsTop(
            row(DockRow.Show.ALWAYS, true, block(DockBlock.AZ, 0, 10))));
        assertFalse(com.termux.app.controlbar.dock.StatusItems.fitsTop(
            row(DockRow.Show.ALWAYS, false, block(DockBlock.AZ, 0, 10), key("a", 0))));
        assertTrue(check(layout(row(DockRow.Show.TOP, false, block(DockBlock.AZ, 0, 10)))).isProblem());
    }

    @Test
    public void aKeySequenceNeedsTwoKeysAndAName() {
        DockAct keys = DockAct.keys(Arrays.asList("ctrl+b", "d"));
        assertTrue(keys.isValid());
        assertFalse(DockAct.keys(Collections.singletonList("d")).isValid());
        assertFalse(DockAct.keys(Arrays.asList("a", "(")).isValid());
        DockButton bare = DockButton.of(keys);
        DockLayouts layouts = DockTestKit.linked(DockLayout.empty(), layout(always(DockItem.button(bare, 0))));
        assertEquals(DockLimits.Reason.UNNAMED_BUTTON, DockLimits.check(layouts).reason());
        DockButton named = bare.withName("detach");
        assertFalse(DockLimits.check(DockTestKit.linked(DockLayout.empty(),
            layout(always(DockItem.button(named, 0)))).withButton(named)).isProblem());
    }

    @Test
    public void aBlockShowsOnceAtATime() {
        DockItem chip = block(DockBlock.PLACE, 0, 2);
        DockLimits.Problem twice = check(layout(always(chip), always(key("a", 0), block(DockBlock.PLACE, 2, 2))));
        assertEquals(DockLimits.Reason.BLOCK_TWICE, twice.reason());
        assertEquals(1, twice.row());
        assertEquals(0, twice.otherRow());
        assertTrue(twice.message(), twice.message().contains("place chip")
            && twice.message().contains("row 1") && twice.message().contains("row 2"));
        assertEquals(DockLimits.Reason.BLOCK_TWICE,
            check(layout(always(chip, block(DockBlock.PLACE, 4, 2)))).reason());
        // Never on screen together: keyboard down and typing.
        assertFalse(check(layout(row(DockRow.Show.KEYBOARD_DOWN, false, chip),
            row(DockRow.Show.TYPING, false, chip))).isProblem());
        // A row marked always shows while typing too.
        assertEquals(DockLimits.Reason.BLOCK_TWICE,
            check(layout(always(chip), row(DockRow.Show.TYPING, false, chip))).reason());
        // Two pages of rows that turn together.
        DockRow first = always(chip).withPage(1, Collections.singletonList(key("a", 0)));
        DockRow second = always(key("b", 0)).withPage(1, Collections.singletonList(chip));
        assertFalse(check(layout(first, second)).isProblem());
        // A row that stays shows its block on every page.
        assertEquals(DockLimits.Reason.BLOCK_TWICE,
            check(layout(row(DockRow.Show.ALWAYS, true, chip), second)).reason());
    }

    @Test
    public void everyShippedLayoutShowsEachBlockOnce() {
        for (int flags = 0; flags < 8; flags++) {
            DockLayouts shipped = DockLayoutDefaults.shipped((flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
            assertFalse(DockLimits.all(shipped).toString(), DockLimits.check(shipped).isProblem());
        }
    }

    @Test
    public void aBlockNarrowerThanItsSmallestWidthIsRefusedNamingTheBlock() {
        DockLimits.Problem problem = check(layout(always(block(DockBlock.PINNED_APPS, 0, 2))));
        assertEquals(DockLimits.Reason.BAD_WIDTH, problem.reason());
        assertEquals("The Pinned apps must be at least 3 cells wide.", problem.message());
        // The place chip alone is the Workspaces reel: one cell is enough.
        assertFalse(check(layout(always(block(DockBlock.PLACE, 0, 1)))).isProblem());
        assertEquals("The Pinned apps must be at least 3 cells wide.",
            check(layout(always(block(DockBlock.PINNED_APPS, 0, 1)))).message());
        assertFalse(check(layout(always(block(DockBlock.PINNED_APPS, 0, 3)))).isProblem());
        assertEquals(com.termux.app.launcher.az.AzFold.MIN_CELLS, DockBlock.AZ.minCells());
        for (DockBlock each : DockBlock.values()) assertTrue(each.minCells() >= 1);
    }

    @Test
    public void anAzSideRowAndAnAzItemInTheDockAreRefused() {
        DockLayout both = layout(always(block(DockBlock.AZ, 0, 6), key("a", 6)),
            row(DockRow.Show.LEFT, false, block(DockBlock.AZ, 0, 10)));
        DockLimits.Problem problem = DockLimits.check(both);
        assertEquals(DockLimits.Reason.BLOCK_TWICE, problem.reason());
        assertFalse(DockLimits.check(layout(row(DockRow.Show.LEFT, false, block(DockBlock.AZ, 0, 10)),
            always(key("a", 0)))).isProblem());
    }
}
