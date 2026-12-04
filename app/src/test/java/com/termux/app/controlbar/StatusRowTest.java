package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.termux.app.controlbar.dock.DockBlock;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockLayoutKind;
import com.termux.app.controlbar.dock.DockRow;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Which bar holds the status row and which items each bar draws or is offered. */
public class StatusRowTest {

    private static List<DockBlock> blocks(List<DockItem> items) {
        List<DockBlock> out = new ArrayList<>();
        for (DockItem item : items) out.add(item.block());
        return out;
    }

    private static boolean holdsStatus(DockLayout layout) {
        for (DockRow row : layout.rows()) {
            for (List<DockItem> page : row.pages()) {
                for (DockItem item : page) if (item.isBlock() && item.block().isStatus()) return true;
            }
        }
        return false;
    }

    @Test
    public void oneBarHoldsTheRow() {
        assertEquals(StatusRow.Bar.DOCK, StatusRow.holder("dock"));
        assertEquals(StatusRow.Bar.TOP, StatusRow.holder("top"));
        assertEquals(StatusRow.Bar.NONE, StatusRow.holder("hidden"));
        assertEquals(StatusRow.Bar.DOCK, StatusRow.holder(null));
        assertEquals(StatusRow.Bar.DOCK, StatusRow.holder("nonsense"));
    }

    @Test
    public void onlyTheStatusBlocksAreStatus() {
        assertTrue(DockBlock.PLACE.isStatus());
        assertTrue(DockBlock.MARKS.isStatus());
        assertTrue(DockBlock.READINGS.isStatus());
        assertFalse(DockBlock.PINNED_APPS.isStatus());
        assertFalse(DockBlock.AZ.isStatus());
    }

    @Test
    public void statusItemsAreOfferedToTheDockOnlyWhileItHoldsTheRow() {
        assertTrue(StatusRow.offered(DockBlock.PLACE, "dock"));
        assertFalse(StatusRow.offered(DockBlock.PLACE, "top"));
        assertFalse(StatusRow.offered(DockBlock.READINGS, "hidden"));
        assertTrue(StatusRow.offered(DockBlock.PINNED_APPS, "top"));
    }

    @Test
    public void theDockKeepsItsRowsWhileItHoldsStatus() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        assertSame(home, StatusRow.forDock(DockLayoutKind.HOME, home, "dock"));
    }

    @Test
    public void theDockShowsNoStatusItemsWhileTheTopBarOrNothingHoldsTheRow() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        assertTrue(holdsStatus(home));
        for (String place : new String[] {"top", "hidden"}) {
            DockLayout dock = StatusRow.forDock(DockLayoutKind.HOME, home, place);
            assertFalse(place, holdsStatus(dock));
            // The apps row stays whole.
            assertTrue(place, dock.rows().get(dock.rows().size() - 1).holds(DockBlock.PINNED_APPS));
        }
    }

    @Test
    public void statusBlocksOnOtherRowsAreHiddenToo() {
        DockRow extra = DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(DockItem.block(DockBlock.PLACE, 0, 2)));
        List<DockRow> rows = new ArrayList<>(DockLayoutDefaults.home(true, false, false).rows());
        rows.add(extra);
        DockLayout home = DockLayout.of(rows);
        assertFalse(holdsStatus(StatusRow.forDock(DockLayoutKind.HOME, home, "top")));
    }

    @Test
    public void aWorkspaceKeepsItsOwnPlaceChip() {
        DockLayout terminal = DockLayoutDefaults.shipped(true, false, false).of(DockLayoutKind.TERMINAL);
        assertTrue(holdsStatus(terminal));
        assertSame(terminal, StatusRow.forDock(DockLayoutKind.TERMINAL, terminal, "top"));
        assertSame(terminal, StatusRow.forDock(DockLayoutKind.LINUX_APPS, terminal, "hidden"));
    }

    @Test
    public void aLayoutWithNoStatusComesBackAsItIs() {
        DockLayout home = DockLayoutDefaults.home(false, false, false);
        assertSame(home, StatusRow.forDock(DockLayoutKind.HOME, home, "top"));
    }

    @Test
    public void theTopBarDrawsTheStatusRowsItemsInOrderWithTheirSpans() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        List<DockItem> items = StatusRow.topItems(home, true);
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS), blocks(items));
        assertEquals(home.rows().get(0).itemsOf(0), items);
    }

    @Test
    public void aUserRowOfJustTheChipAndReadingsDrawsJustThose() {
        DockRow row = DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
            DockItem.block(DockBlock.READINGS, 0, 3), DockItem.block(DockBlock.PLACE, 4, 2)));
        DockLayout home = DockLayout.of(Collections.singletonList(row));
        assertEquals(Arrays.asList(DockBlock.READINGS, DockBlock.PLACE), blocks(StatusRow.topItems(home, true)));
        assertEquals(Collections.singletonList(DockBlock.MARKS), StatusRow.topAddable(home, true));
    }

    @Test
    public void onlyTheFirstStatusRowIsTheTopBars() {
        DockRow first = DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(DockItem.block(DockBlock.MARKS, 0, 4)));
        DockRow second = DockRow.of(DockRow.Show.ALWAYS, true,
            Collections.singletonList(DockItem.block(DockBlock.PLACE, 0, 2)));
        DockLayout home = DockLayout.of(Arrays.asList(first, second));
        assertEquals(Collections.singletonList(DockBlock.MARKS), blocks(StatusRow.topItems(home, true)));
    }

    @Test
    public void withoutAStatusRowTheTopBarDrawsTheShippedOne() {
        DockLayout noStatus = DockLayoutDefaults.home(false, false, false);
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS),
            blocks(StatusRow.topItems(noStatus, false)));
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS),
            blocks(StatusRow.topItems(null, false)));
        assertEquals(Collections.<DockBlock>emptyList(), StatusRow.topAddable(null, false));
    }

    /** A saved layout whose user removed the status blocks stays empty, and all three are offered to Add. */
    @Test
    public void aSavedLayoutWithoutStatusDrawsNoneAndOffersAllThree() {
        DockLayout saved = DockLayoutDefaults.home(false, false, false);
        assertEquals(Collections.<DockBlock>emptyList(), blocks(StatusRow.topItems(saved, true)));
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS),
            StatusRow.topAddable(saved, true));
        // A stock layout is not the user's answer: the shipped row stands and nothing is left to add.
        assertEquals(Arrays.asList(DockBlock.PLACE, DockBlock.MARKS, DockBlock.READINGS),
            blocks(StatusRow.topItems(saved, false)));
        assertEquals(Collections.<DockBlock>emptyList(), StatusRow.topAddable(saved, false));
    }

    @Test
    public void aWorkspaceKindOffersItsChipUnderEveryPlace() {
        for (DockLayoutKind kind : new DockLayoutKind[] {DockLayoutKind.TERMINAL, DockLayoutKind.LINUX_APPS}) {
            for (String place : new String[] {"dock", "top", "hidden"}) {
                assertTrue(kind + " " + place, StatusRow.offered(kind, DockBlock.PLACE, place));
            }
        }
        assertFalse(StatusRow.offered(DockLayoutKind.HOME, DockBlock.PLACE, "top"));
        assertTrue(StatusRow.offered(DockLayoutKind.HOME, DockBlock.PLACE, "dock"));
    }

    @Test
    public void theShippedRowFollowsTheLayoutsCells() {
        DockLayout wide = DockLayout.empty().withCells(12);
        List<DockItem> items = StatusRow.topItems(wide, false);
        assertEquals(12, StatusRow.topCells(wide));
        assertEquals(12, items.get(items.size() - 1).end());
    }

    @Test
    public void theTopBarStandsOnlyOnHomeWithTheDockShown() {
        assertTrue(StatusRow.topShown("top", true, true));
        assertFalse(StatusRow.topShown("top", false, true));
        assertFalse(StatusRow.topShown("top", true, false));
        assertFalse(StatusRow.topShown("dock", true, true));
        assertFalse(StatusRow.topShown("hidden", true, true));
    }

    @Test
    public void theTwoBarsNeverBothDrawAStatusItem() {
        DockLayout home = DockLayoutDefaults.home(true, false, false);
        for (String place : new String[] {"dock", "top", "hidden"}) {
            boolean dock = holdsStatus(StatusRow.forDock(DockLayoutKind.HOME, home, place));
            boolean top = StatusRow.topShown(place, true, true);
            assertFalse(place, dock && top);
        }
    }
}
