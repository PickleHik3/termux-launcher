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

    private static final DockLayoutKind T = DockLayoutKind.TERMINAL;

    private static DockItem key(String name, int first) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first);
    }

    private static DockItem wide(String name, int first, int width) {
        return DockItem.button(DockButton.of(DockAct.key(name)), first, width, DockItem.NO_PILL);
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
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8)));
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
        return DockEdit.Spot.of(row, 0, cell, line);
    }

    private static List<DockRow> rows(DockLayouts layouts) {
        return layouts.of(T).rows();
    }

    @Test
    public void aDragAcrossCellsOfOneRowMakesAGroupThatHoldsItsFreeCellsToo() {
        DockLayouts next = ok(DockEdit.group(base(), T, spot(0, 6, 0), spot(0, 4, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 4, 1, 3)), rows(next).get(0).trim(0).groups());
        assertEquals("the rows are as they were", 3, rows(next).size());
        DockLayouts apart = ok(DockEdit.ungroup(next, T, spot(0, 5, 0)));
        assertTrue(rows(apart).get(0).trim(0).isEmpty());
        assertEquals(base(), apart);
    }

    @Test
    public void aGroupWidensToHoldWholeWhatItWouldCut() {
        // Tab and the first half of Up: Up is held whole.
        DockLayouts next = ok(DockEdit.group(base(), T, spot(0, 1, 0), spot(0, 2, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 1, 1, 3)), rows(next).get(0).trim(0).groups());
    }

    @Test
    public void oneCellMakesNoGroup() {
        assertEquals(DockEdit.GROUP_TOO_SMALL, refused(DockEdit.group(base(), T, spot(0, 5, 0), spot(0, 5, 0))));
    }

    @Test
    public void aGroupAcrossRowsThatShowTogetherMakesThemOneBandAndUngroupingPartsThem() {
        DockLayouts next = ok(DockEdit.group(base(), T, spot(1, 1, 0), spot(0, 0, 0)));
        assertEquals(2, rows(next).size());
        DockRow band = rows(next).get(0);
        assertEquals(2, band.lines());
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 2, 2)), band.trim(0).groups());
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
        DockLayouts small = ok(DockEdit.group(base(), T, spot(0, 4, 0), spot(0, 5, 0)));
        assertEquals(DockEdit.GROUPS_OVERLAP, refused(DockEdit.group(small, T, spot(0, 5, 0), spot(0, 6, 0))));
        DockLayouts large = ok(DockEdit.group(small, T, spot(0, 4, 0), spot(0, 7, 0)));
        assertEquals(Collections.singletonList(new DockGroup(0, 4, 1, 4)), rows(large).get(0).trim(0).groups());
    }

    @Test
    public void anItemMovedOffThePlateLeavesTheGroupAndOneMovedOnJoinsIt() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        DockGroup group = rows(grouped).get(0).trim(0).groups().get(0);
        // Tab leaves for cell 5: the plate stays where it is and holds only Esc.
        DockLayouts left = ok(DockEdit.move(grouped, T, spot(0, 1, 0), 0, 0, 5, DockEdit.KEEP_LINE));
        assertEquals(Collections.singletonList(group), rows(left).get(0).trim(0).groups());
        assertFalse(group.holds(rows(left).get(0).itemAt(0, 0, 5)));
        // Down comes onto the plate's free cell.
        DockLayouts joined = ok(DockEdit.move(left, T, spot(0, 7, 0), 0, 0, 1, DockEdit.KEEP_LINE));
        assertTrue(group.holds(rows(joined).get(0).itemAt(0, 0, 1)));
    }

    @Test
    public void growingAnItemPastItsPlatesEdgeWidensThePlate() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        DockLayouts moved = ok(DockEdit.move(grouped, T, spot(0, 2, 0), 0, 0, 4, DockEdit.KEEP_LINE));
        DockLayouts wider = ok(DockEdit.resize(moved, T, spot(0, 1, 0), 1, 3));
        assertEquals(Collections.singletonList(new DockGroup(0, 0, 1, 4)), rows(wider).get(0).trim(0).groups());
    }

    @Test
    public void thePlateMovesWithAllThatStandsOnIt() {
        DockLayouts grouped = ok(DockEdit.group(base(), T, spot(0, 0, 0), spot(0, 1, 0)));
        DockEdit.Result moved = DockEdit.moveGroup(grouped, T, spot(0, 1, 0), 0, 0, 4);
        DockLayouts next = ok(moved);
        DockRow row = rows(next).get(0);
        assertEquals(Collections.singletonList(new DockGroup(0, 4, 1, 2)), row.trim(0).groups());
        assertEquals("esc", row.itemAt(0, 0, 4).button().tap().value());
        assertEquals("tab", row.itemAt(0, 0, 5).button().tap().value());
        assertNull(row.itemAt(0, 0, 0));
        assertEquals(DockEdit.Spot.of(0, 0, 4, 0), moved.spot());
        // Onto something that stands outside it: refused, and nothing moves.
        assertNotNull(refused(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 0, 0, 2)));
        // To another row that shows as its own does.
        DockLayouts down = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 1, 0, 3));
        assertEquals(Collections.singletonList(new DockGroup(0, 3, 1, 2)), rows(down).get(1).trim(0).groups());
        assertEquals("esc", rows(down).get(1).itemAt(0, 0, 3).button().tap().value());
        assertTrue(rows(down).get(0).trim(0).isEmpty());
    }

    @Test
    public void aTallPlateMovedOutOfItsRowsPartsThemAndJoinsTheRowsItReaches() {
        DockRow a = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("a", 0)));
        DockRow b = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("b", 0)));
        DockRow c = DockRow.of(DockRow.Show.ALWAYS, false, Collections.<DockItem>emptyList());
        DockLayouts three = DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()),
            DockLayout.of(Arrays.asList(a, b, c)));
        DockLayouts grouped = ok(DockEdit.group(three, T, spot(0, 0, 0), spot(1, 1, 0)));
        assertEquals(2, rows(grouped).size());
        // Its top goes to what was the second row: it now covers the second and third.
        DockLayouts moved = ok(DockEdit.moveGroup(grouped, T, spot(0, 0, 0), 0, 1, 4));
        assertEquals(2, rows(moved).size());
        assertEquals(1, rows(moved).get(0).lines());
        assertTrue(rows(moved).get(0).isEmpty());
        DockRow band = rows(moved).get(1);
        assertEquals(2, band.lines());
        assertEquals(Collections.singletonList(new DockGroup(0, 4, 2, 2)), band.trim(0).groups());
        assertEquals("a", band.itemAt(0, 0, 4).button().tap().value());
        assertEquals("b", band.itemAt(0, 1, 4).button().tap().value());
    }

    @Test
    public void aDividerGoesOnALineBetweenTwoCellsAndATapTakesItAway() {
        DockLayouts next = ok(DockEdit.toggleDivider(base(), T, spot(0, 2, 0)));
        assertEquals(Collections.singletonList(new DockDivider(0, 2)), rows(next).get(0).trim(0).dividers());
        assertEquals("it takes no cell", rows(base()).get(0).pages(), rows(next).get(0).pages());
        assertEquals(base(), ok(DockEdit.toggleDivider(next, T, spot(0, 2, 0))));
        assertEquals("inside Up there is no line", DockEdit.NO_DIVIDER_THERE,
            refused(DockEdit.toggleDivider(base(), T, spot(0, 3, 0))));
        assertEquals(DockEdit.NO_DIVIDER_THERE, refused(DockEdit.toggleDivider(base(), T, spot(0, 0, 0))));
    }

    @Test
    public void fewerCellsTakeAwayWhatWouldStandPastTheLast() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Collections.singletonList(key("a", 0)));
        DockLayouts one = DockLayouts.linked(DockLayout.of(Collections.<DockRow>emptyList()),
            DockLayout.of(Collections.singletonList(row)));
        DockLayouts trimmed = ok(DockEdit.toggleDivider(ok(DockEdit.group(one, T, spot(0, 8, 0), spot(0, 9, 0))), T,
            spot(0, 9, 0)));
        DockLayouts narrow = ok(DockEdit.setCells(trimmed, T, 8));
        assertTrue(rows(narrow).get(0).trim(0).isEmpty());
    }

    @Test
    public void aSavedPillLoadsAsAOneRowGroup() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, false, Arrays.asList(
            DockItem.button(DockButton.of(DockAct.key("a")), 2, 1, 1),
            DockItem.button(DockButton.of(DockAct.key("b")), 3, 2, 1), key("c", 6)));
        assertEquals(Collections.singletonList(new DockGroup(0, 2, 1, 3)), row.trim(0).groups());
        for (DockItem item : row.itemsOf(0)) assertEquals(DockItem.NO_PILL, item.pill());
    }

    @Test
    public void theTopRowTakesGroupsAndDividersAsAnyRow() {
        DockRow apps = DockRow.of(DockRow.Show.ALWAYS, false,
            Collections.singletonList(DockItem.block(DockBlock.PINNED_APPS, 0, 8)));
        DockLayout home = com.termux.app.controlbar.dock.StatusItems.withTop(DockLayout.of(Collections.singletonList(apps)),
            Collections.singletonList(DockItem.block(DockBlock.CLOCK, 0, 2)));
        DockLayouts layouts = DockLayouts.linked(home, DockLayout.of(Collections.<DockRow>emptyList()));
        int top = com.termux.app.controlbar.dock.StatusItems.topIndex(home);
        DockLayouts grouped = ok(DockEdit.group(layouts, DockLayoutKind.HOME,
            DockEdit.Spot.of(top, 0, 0), DockEdit.Spot.of(top, 0, 3)));
        assertEquals(1, grouped.of(DockLayoutKind.HOME).rows().get(top).trim(0).groups().size());
        DockLayouts divided = ok(DockEdit.toggleDivider(layouts, DockLayoutKind.HOME, DockEdit.Spot.of(top, 0, 3)));
        assertEquals(1, divided.of(DockLayoutKind.HOME).rows().get(top).trim(0).dividers().size());
    }

    /** An item widened across a divider takes the divider away; the edit is not refused. */
    @Test
    public void anItemGrownOverADividerRemovesIt() {
        DockLayouts divided = ok(DockEdit.toggleDivider(base(), T, DockEdit.Spot.of(0, 0, 5)));
        divided = ok(DockEdit.toggleDivider(divided, T, DockEdit.Spot.of(0, 0, 7)));
        DockLayouts grown = ok(DockEdit.resize(divided, T, DockEdit.Spot.of(0, 0, 2), 2, 4));
        assertEquals("the one before Down stays", Collections.singletonList(
            new com.termux.app.controlbar.dock.DockDivider(0, 7)), grown.of(T).rows().get(0).trim(0).dividers());
    }

    /** A page removed takes its own groups with it; the pages after keep theirs. */
    @Test
    public void aRemovedPageTakesItsOwnGroups() {
        DockRow row = base().of(T).rows().get(0);
        DockRow paged = row.withPages(Arrays.asList(row.itemsOf(0), Collections.singletonList(key("f1", 0)),
            Arrays.asList(key("f2", 0), key("f3", 1))));
        paged = paged.withTrim(2, com.termux.app.controlbar.dock.DockTrim.NONE.withGroups(
            Collections.singletonList(new com.termux.app.controlbar.dock.DockGroup(0, 0, 1, 2))));
        DockRow left = paged.withoutPage(1);
        assertEquals(2, left.pages().size());
        assertTrue(left.trim(0).isEmpty());
        assertEquals(1, left.trim(1).groups().size());
    }
}
