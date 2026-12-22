package com.termux.app.controlbar.dock.edit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockDivider;
import com.termux.app.controlbar.dock.DockGroup;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockLimits;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Groups and dividers (spec "Groups and dividers"): a group is any rectangle of cells, across rows
 * that show together; it holds what stands on it and moves as one; a divider stands on the line
 * between two cells and takes none.
 */
public class DockGroupsTest {

    /** One cell of the shipped ten-cell grid, in units. */
    private static final int C = com.termux.app.controlbar.dock.DockLayout.UNITS / 10;

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, C);
    }

    private static DockItem wide(String name, int first, int width) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first * C, width * C);
    }

    /**
     * Terminal: row 0 (always) esc, tab, up*2 at cells 2-3, down at 7; row 1 (always) left at 0;
     * row 2 (keyboard down) right at 0. Home: the Pinned apps.
     */
    private static DockLayouts base() {
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false,
            Arrays.asList(key("esc", 0), key("tab", 1), wide("up", 2, 2), key("down", 7)));
        DockRow second = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("left", 0)));
        DockRow third = DockRow.of(DockRow.Show.KEYBOARD_DOWN, false, Collections.singletonList(key("right", 0)));
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8 * C)));
        return DockLayouts.linked(DockLayout.of(Collections.singletonList(apps)),
            DockLayout.of(Arrays.asList(keys, second, third)));
    }

    private static DockLayouts ok(DockEdit.Result result) {
        assertTrue("refused: " + result.message(), result.isOk());
        assertFalse(String.valueOf(DockLimits.all(result.layouts())), DockLimits.check(result.layouts()).isProblem());
        return result.layouts();
    }

    private static String refused(DockEdit.Result result) {
        assertFalse("should have been refused", result.isOk());
        assertNotNull(result.message());
        return result.message();
    }

    private static DockEdit.Spot spot(int row, int cell, int line) {
        return DockEdit.Spot.of(row, 0, cell * C, line);
    }

    /** The last unit of cell {@code cell}: a group dragged to it ends exactly with that cell. */
    private static DockEdit.Spot endOf(int row, int cell, int line) {
        return DockEdit.Spot.of(row, 0, cell * C + C - 1, line);
    }

    private static List<DockRow> rows(DockLayouts layouts) {
        return layouts.of(T).rows();
    }

    @Test
    public void aDragAcrossCellsOfOneRowMakesAGroupThatHoldsItsFreeCellsToo() {
        // From Down back to Up's second cell: Up is held whole, and the free cells between them too.
        DockLayouts next = ok(DockEdit.group(base(), T, spot(0, 7, 0), spot(0, 3, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 2 * C, 1, 6 * C)), rows(next).get(0).trim(0).groups());
        assertEquals("the rows are as they were", 3, rows(next).size());
        DockLayouts apart = ok(DockEdit.ungroup(next, T, spot(0, 5, 0)));
        assertTrue(rows(apart).get(0).trim(0).isEmpty());
        assertEquals(base(), apart);
    }

    @Test
    public void aGroupWidensToHoldWholeWhatItWouldCut() {
        // Tab and the first half of Up: Up is held whole.
        DockLayouts next = ok(DockEdit.group(base(), T, spot(0, 1, 0), spot(0, 2, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, C, 1, 3 * C)), rows(next).get(0).trim(0).groups());
    }

    /** Left and Right on an item's card: each side brings its own group, and a part left alone is no group. */
    @Test
    public void anItemIsGroupedWithTheOneBesideItAndPartedAgain() {
        DockEdit.Spot tab = spot(0, 1, 0);
        DockLayouts two = ok(DockEdit.groupWithBeside(base(), T, tab, true, true));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 2 * C)), rows(two).get(0).trim(0).groups());
        DockLayouts three = ok(DockEdit.groupWithBeside(two, T, tab, false, true));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 4 * C)), rows(three).get(0).trim(0).groups());
        DockLayouts parted = ok(DockEdit.groupWithBeside(three, T, tab, true, false));
        assertEquals("Esc alone is no group", Collections.singletonList(new DockGroup(0, C, 1, 3 * C)),
            rows(parted).get(0).trim(0).groups());
        assertEquals(base(), ok(DockEdit.groupWithBeside(parted, T, tab, false, false)));
        assertEquals("free room beside it", DockEdit.beside(base().of(T), spot(0, 2, 0), false), null);
    }

    @Test
    public void aDragOverNothingMakesNoGroup() {
        assertEquals(DockEdit.GROUP_TOO_SMALL, refused(DockEdit.group(base(), T, spot(0, 5, 0), spot(0, 5, 0))));
    }

    @Test
    public void aGroupAcrossRowsThatShowTogetherMakesThemOneBandAndUngroupingPartsThem() {
        DockLayouts next = ok(DockEdit.group(base(), T, endOf(1, 1, 0), spot(0, 0, 0)));
        assertEquals(2, rows(next).size());
        DockRow band = rows(next).get(0);
        assertEquals(2, band.lines());
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 2, 2 * C)), band.trim(0).groups());
        assertEquals("left stands on the second line", 1, band.itemAt(0, 1, 0).line());
        DockLayouts apart = ok(DockEdit.ungroup(next, T, spot(0, 1, 1)));
        assertEquals(base(), apart);
    }

    @Test
    public void rowsThatShowApartTakeNoGroupAcrossThem() {
        assertEquals(DockEdit.GROUP_ROWS_APART, refused(DockEdit.group(base(), T, spot(1, 0, 0), spot(2, 1, 0))));
    }

    @Test
    public void groupsDoNotOverlapAndALargerOneTakesTheSmallersPlace() {
        DockLayouts small = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        assertEquals(DockEdit.GROUPS_OVERLAP, refused(DockEdit.group(small, T, spot(0, 1, 0), spot(0, 2, 0))));
        DockLayouts large = ok(DockEdit.group(small, T, spot(0, 0, 0), spot(0, 3, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 4 * C)), rows(large).get(0).trim(0).groups());
    }

    @Test
    public void anItemMovedAwayLeavesTheGroupAndOneLeftAloneEndsIt() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        // Tab leaves for cell 5, room between: Esc is left alone on the plate, too little to stand.
        DockLayouts left = ok(DockEdit.move(grouped, T, spot(0, 1, 0), 0, 0, 5 * C, DockEdit.KEEP_LINE));
        assertTrue(rows(left).get(0).trim(0).groups().isEmpty());
    }

    /** The plate follows its items (the developer, 2026-12-12): nudged aside one by one, they take it along. */
    @Test
    public void nudgedItemsTakeTheirPlateAlong() {
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("a", 0), key("b", 1)));
        DockLayouts two = DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()),
            DockLayout.of(Collections.singletonList(keys)));
        DockLayouts grouped = ok(DockEdit.group(two, T, spot(0, 0, 0), spot(0, 1, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 2 * C)), rows(grouped).get(0).trim(0).groups());
        // B one cell right, against the plate's edge: the plate takes it in.
        DockLayouts bMoved = ok(DockEdit.move(grouped, T, spot(0, 1, 0), 0, 0, 2 * C, DockEdit.KEEP_LINE));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 3 * C)), rows(bMoved).get(0).trim(0).groups());
        // Then A: the plate wraps them again, nothing left of it where A stood.
        DockLayouts aMoved = ok(DockEdit.move(bMoved, T, spot(0, 0, 0), 0, 0, C, DockEdit.KEEP_LINE));
        assertEquals(Collections.singletonList(new DockGroup(0, C, 1, 2 * C)), rows(aMoved).get(0).trim(0).groups());
        // Half a cell past the edge, still on it: the same.
        DockLayouts half = ok(DockEdit.move(aMoved, T, spot(0, 2, 0), 0, 0, 2 * C + C / 2, DockEdit.KEEP_LINE));
        assertEquals(Collections.singletonList(new DockGroup(0, C, 1, 2 * C + C / 2)), rows(half).get(0).trim(0).groups());
    }

    /** A nudge takes the plate along only over free cells: it never swallows an item that stood outside it (review P3). */
    @Test
    public void aNudgedItemDoesNotDrawALooseItemOntoItsPlate() {
        // Two lines: a and b grouped on line 0, cells 0 and 1; z loose under a.
        DockRow keys = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(key("a", 0), key("b", 1),
            key("z", 0).withLine(1))).withLines(2);
        DockLayouts two = DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()),
            DockLayout.of(Collections.singletonList(keys)));
        DockLayouts grouped = ok(DockEdit.group(two, T, spot(0, 0, 0), spot(0, 1, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 2 * C)), rows(grouped).get(0).trim(0).groups());
        // b dropped under itself, against the plate's bottom edge: the plate would have to grow over z.
        DockLayouts moved = ok(DockEdit.move(grouped, T, spot(0, 1, 0), 0, 0, C, 1));
        DockItem z = rows(moved).get(0).itemAt(0, 1, 0);
        assertEquals("z", z.button().tap().value());
        for (DockGroup group : rows(moved).get(0).trim(0).groups()) assertFalse("z stays loose", group.holds(z));
    }

    /** A plate is made as tight as what it holds: the free cells drawn past them are left out. */
    @Test
    public void aGroupIsMadeAsTightAsItsItems() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 6, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 4 * C)), rows(grouped).get(0).trim(0).groups());
    }

    @Test
    public void growingAnItemPastItsPlatesEdgeWidensThePlate() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        DockLayouts moved = ok(DockEdit.move(grouped, T, spot(0, 2, 0), 0, 0, 4 * C, DockEdit.KEEP_LINE));
        DockLayouts wider = ok(DockEdit.resize(moved, T, spot(0, 1, 0), C, 3 * C));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 4 * C)), rows(wider).get(0).trim(0).groups());
    }

    @Test
    public void thePlateMovesWithAllThatStandsOnIt() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        DockEdit.Result moved = DockEdit.moveGroup(grouped, T, spot(0, 1, 0), 0, 0, 4 * C);
        DockLayouts next = ok(moved);
        DockRow row = rows(next).get(0);
        assertEquals(Collections.singletonList(new DockGroup(0, 4 * C, 1, 2 * C)), row.trim(0).groups());
        assertEquals("esc", row.itemAt(0, 0, 4 * C).button().tap().value());
        assertEquals("tab", row.itemAt(0, 0, 5 * C).button().tap().value());
        assertNull(row.itemAt(0, 0, 0));
        assertEquals(DockEdit.Spot.of(0, 0, 4 * C, 0), moved.spot());
        // To another row that shows as its own does.
        DockLayouts down = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 1, 0, 3 * C));
        assertEquals(Collections.singletonList(new DockGroup(0, 3 * C, 1, 2 * C)), rows(down).get(1).trim(0).groups());
        assertEquals("esc", rows(down).get(1).itemAt(0, 0, 3 * C).button().tap().value());
        assertTrue(rows(down).get(0).trim(0).isEmpty());
    }

    @Test
    public void aTallPlateMovedOutOfItsRowsPartsThemAndJoinsTheRowsItReaches() {
        DockRow a = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("a", 0)));
        DockRow b = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("b", 0)));
        DockRow c = DockRow.of(DockRow.Show.ALWAYS, false, Collections.<DockItem>emptyList());
        DockLayouts three = DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()),
            DockLayout.of(Arrays.asList(a, b, c)));
        DockLayouts grouped = ok(DockEdit.group(three, T, spot(0, 0, 0), endOf(1, 1, 0)));
        assertEquals(2, rows(grouped).size());
        // Its top goes to what was the second row: it now covers the second and third.
        DockLayouts moved = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 0, 1, 4 * C));
        assertEquals(2, rows(moved).size());
        assertEquals(1, rows(moved).get(0).lines());
        assertTrue(rows(moved).get(0).isEmpty());
        DockRow band = rows(moved).get(1);
        assertEquals(2, band.lines());
        assertEquals(Collections.singletonList(new DockGroup(0, 4 * C, 2, C)), band.trim(0).groups());
        assertEquals("a", band.itemAt(0, 0, 4 * C).button().tap().value());
        assertEquals("b", band.itemAt(0, 1, 4 * C).button().tap().value());
    }

    @Test
    public void aDividerGoesOnALineBetweenTwoCellsAndATapTakesItAway() {
        DockLayouts next = ok(DockEdit.toggleDivider(base(), T, spot(0, 2, 0)));
        assertEquals(Collections.singletonList(new DockDivider(0, 2 * C)), rows(next).get(0).trim(0).dividers());
        assertEquals("it takes no cell", rows(base()).get(0).pages(), rows(next).get(0).pages());
        assertEquals(base(), ok(DockEdit.toggleDivider(next, T, spot(0, 2, 0))));
        assertEquals("inside Up there is no line", DockEdit.NO_DIVIDER_THERE,
            refused(DockEdit.toggleDivider(base(), T, spot(0, 3, 0))));
        assertEquals(DockEdit.NO_DIVIDER_THERE, refused(DockEdit.toggleDivider(base(), T, spot(0, 0, 0))));
    }

    @Test
    public void theTopRowTakesGroupsAndDividersAsAnyRow() {
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8 * C)));
        DockLayout home = com.termux.app.controlbar.dock.StatusItems.withTop(DockLayout.of(Collections.singletonList(apps)),
            Arrays.asList(DockItem.block(DockBlock.CLOCK, 0, 2 * C), DockItem.block(DockBlock.BATTERY, 2 * C, C)));
        DockLayouts layouts = DockLayouts.linked(home, DockLayout.of(Collections.<DockRow>emptyList()));
        int top = com.termux.app.controlbar.dock.StatusItems.topIndex(home);
        DockLayouts grouped = ok(DockEdit.group(layouts, DockLayoutKind.HOME,
            DockEdit.Spot.of(top, 0, 0), DockEdit.Spot.of(top, 0, 3 * C)));
        assertEquals(1, grouped.of(DockLayoutKind.HOME).rows().get(top).trim(0).groups().size());
        DockLayouts divided = ok(DockEdit.toggleDivider(layouts, DockLayoutKind.HOME, DockEdit.Spot.of(top, 0, 2 * C)));
        assertEquals(1, divided.of(DockLayoutKind.HOME).rows().get(top).trim(0).dividers().size());
    }

    /** An item shrunk off a divider's edge leaves free room there, and the divider goes; the edit is not refused. */
    @Test
    public void anItemShrunkOffADividerRemovesIt() {
        DockLayouts divided = ok(DockEdit.toggleDivider(base(), T, spot(0, 2, 0)));
        DockLayouts shrunk = ok(DockEdit.resize(divided, T, spot(0, 2, 0), 3 * C, C));
        assertTrue("Tab | free room is no divider", rows(shrunk).get(0).trim(0).dividers().isEmpty());
    }

    /** A divider goes only between two items: one ending and one starting at it. */
    @Test
    public void aDividerNeedsAnItemOnEachSide() {
        ok(DockEdit.toggleDivider(base(), T, spot(0, 1, 0)));
        ok(DockEdit.toggleDivider(base(), T, spot(0, 2, 0)));
        assertEquals("free room after Up", DockEdit.NO_DIVIDER_THERE, refused(DockEdit.toggleDivider(base(), T, spot(0, 4, 0))));
        assertEquals("free room before Down", DockEdit.NO_DIVIDER_THERE, refused(DockEdit.toggleDivider(base(), T, spot(0, 7, 0))));
        assertEquals("nothing after Down", DockEdit.NO_DIVIDER_THERE, refused(DockEdit.toggleDivider(base(), T, spot(0, 8, 0))));
        assertEquals("Left stands alone on its line", DockEdit.NO_DIVIDER_THERE,
            refused(DockEdit.toggleDivider(base(), T, spot(1, 1, 0))));
    }

    /** A divider whose neighbour leaves goes by itself, whatever stands further along (the developer, 2026-12-11). */
    @Test
    public void aDividerGoesWhenTheItemBesideItLeaves() {
        DockLayouts divided = ok(DockEdit.toggleDivider(base(), T, spot(0, 1, 0)));
        divided = ok(DockEdit.toggleDivider(divided, T, spot(0, 2, 0)));
        assertTrue("both go with Tab", rows(ok(DockEdit.remove(divided, T, spot(0, 1, 0)))).get(0).trim(0).dividers().isEmpty());
        assertTrue("Tab moved along, Up still to the right: both go",
            rows(ok(DockEdit.move(divided, T, spot(0, 1, 0), 0, 0, 5 * C))).get(0).trim(0).dividers().isEmpty());
        assertEquals("Esc moved away: only Esc | Tab goes", Collections.singletonList(new DockDivider(0, 2 * C)),
            rows(ok(DockEdit.move(divided, T, spot(0, 0, 0), 0, 0, 5 * C))).get(0).trim(0).dividers());
    }

    /** A group carried by its plate leaves no divider behind by the room it left. */
    @Test
    public void aMovedGroupLeavesNoDividerBehind() {
        DockLayouts divided = ok(DockEdit.toggleDivider(base(), T, spot(0, 2, 0)));
        DockLayouts grouped = ok(DockEdit.group(divided, T, spot(0, 0, 0), endOf(0, 1, 0)));
        DockLayouts moved = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 1, 0, 3 * C));
        assertTrue("Tab | Up went with Tab", rows(moved).get(0).trim(0).dividers().isEmpty());
    }

    /** The dividers between a group's own items ride with its plate. */
    @Test
    public void aMovedGroupTakesItsOwnDividers() {
        DockLayouts divided = ok(DockEdit.toggleDivider(base(), T, spot(0, 1, 0)));
        DockLayouts grouped = ok(DockEdit.group(divided, T, spot(0, 0, 0), endOf(0, 1, 0)));
        DockLayouts moved = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 1, 0, 3 * C));
        assertTrue("nothing left behind", rows(moved).get(0).trim(0).dividers().isEmpty());
        assertEquals("Esc | Tab, now at cells 3 | 4", Collections.singletonList(new DockDivider(0, 4 * C)),
            rows(moved).get(1).trim(0).dividers());
    }

    /** A group its items leave until it holds too little goes by itself (the developer, 2026-12-11). */
    @Test
    public void aGroupGoesWhenItsItemsLeaveItTooLittle() {
        // Esc and Tab grouped on a plate two cells wide: it stands while either is on it, and goes
        // once both leave. The rule is the one that makes a group: too little to make is too little to keep.
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), endOf(0, 1, 0)));
        assertEquals(1, rows(grouped).get(0).trim(0).groups().size());
        assertTrue("one key left: the plate wraps it alone, too little to stand",
            rows(ok(DockEdit.remove(grouped, T, spot(0, 1, 0)))).get(0).trim(0).groups().isEmpty());
        DockLayouts oneOff = ok(DockEdit.move(grouped, T, spot(0, 0, 0), 0, 0, 5 * C));
        assertTrue("both moved off", rows(ok(DockEdit.move(oneOff, T, spot(0, 1, 0), 0, 0, 8 * C)))
            .get(0).trim(0).groups().isEmpty());
        DockLayouts both = ok(DockEdit.removeAll(grouped, T, Arrays.asList(spot(0, 0, 0), spot(0, 1, 0))));
        assertTrue("an empty plate", rows(both).get(0).trim(0).groups().isEmpty());
        // A group holding Up (two cells wide) alone still stands.
        DockLayouts wideGroup = ok(DockEdit.group(base(), T, spot(0, 1, 0), endOf(0, 3, 0)));
        DockLayouts tabGone = ok(DockEdit.remove(wideGroup, T, spot(0, 1, 0)));
        assertEquals("Up alone is wider than a standard item", 1, rows(tabGone).get(0).trim(0).groups().size());
    }

    /** A page removed takes its own groups with it; the pages after keep theirs. */
    @Test
    public void aRemovedPageTakesItsOwnGroups() {
        DockRow row = base().of(T).rows().get(0);
        DockRow paged = row.withPages(Arrays.asList(row.itemsOf(0), Collections.singletonList(key("f1", 0)),
            Arrays.asList(key("f2", 0), key("f3", 1))));
        paged = paged.withTrim(2, com.termux.app.controlbar.dock.DockTrim.NONE.withGroups(
            Collections.singletonList(new com.termux.app.controlbar.dock.DockGroup(0, 0, 1, 2 * C))));
        DockRow left = paged.withoutPage(1);
        assertEquals(2, left.pages().size());
        assertTrue(left.trim(0).isEmpty());
        assertEquals(1, left.trim(1).groups().size());
    }
}
