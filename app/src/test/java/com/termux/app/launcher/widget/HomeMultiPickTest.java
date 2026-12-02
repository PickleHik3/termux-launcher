package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;
import android.os.Bundle;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A multi-pick on Home: the stack in pick order, the layout from the drop cell (the drop cell or
 * the nearest free one first, the rest in reading order after it, widgets where their whole span
 * fits, spilling onto the next page and then new pages), the folder a drop on an app or folder
 * makes, and the dock's insert order.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class HomeMultiPickTest {
    /** Four columns, three rows: small enough to fill by hand. */
    private static final WidgetGridDefinition GRID = new WidgetGridDefinition(3, 4);

    private static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    private static LauncherWidgetRecord app(int id, String name, int page, WidgetCellRect cell) {
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, name);
        return LauncherWidgetRecord.app(id, new AppRef("com." + name, "com." + name + ".Main"),
            cell, page, options);
    }

    private static LauncherWidgetRecord widget(int id, int page, WidgetCellRect cell) {
        return new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, cell, page, null, null);
    }

    private static LauncherWidgetRecord.FolderApp entry(String name) {
        return new LauncherWidgetRecord.FolderApp(
            new AppRef("com." + name, "com." + name + ".Main"), name);
    }

    private static HomeItemPlacementPolicy.Pages pages(LauncherWidgetRecord... records) {
        List<LauncherWidgetRecord> all = Arrays.asList(records);
        return page -> {
            List<LauncherWidgetRecord> out = new ArrayList<>();
            for (LauncherWidgetRecord record : all) if (record.page == page) out.add(record);
            return out;
        };
    }

    private static void assertPlaced(HomeMultiPick.Placement placement, int id, int page,
                                     WidgetCellRect cell) {
        assertEquals(id, placement.id);
        assertEquals("page of " + id, page, placement.page);
        assertEquals("cell of " + id, cell, placement.cell);
    }

    @Test public void theStackKeepsPickOrderAndTheLiftedItemFirst() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 0));
        HomeMultiPick stack = new HomeMultiPick(a);
        assertTrue(stack.add(app(-3, "c", 0, cell(2, 0))));
        assertTrue(stack.add(app(-2, "b", 0, cell(1, 0))));
        assertFalse("not twice", stack.add(app(-3, "c", 0, cell(2, 0))));
        assertEquals(3, stack.size());
        assertEquals(-1, stack.first().id());
        assertEquals(-3, stack.items().get(1).id());
        assertEquals(-2, stack.items().get(2).id());
    }

    @Test public void aSendBackTakesAnItemOutButNeverTheLiftedOne() {
        HomeMultiPick stack = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        stack.add(app(-2, "b", 0, cell(1, 0)));
        assertNull(stack.remove(-1));
        assertNull(stack.remove(-9));
        assertNotNull(stack.remove(-2));
        assertEquals(1, stack.size());
        assertFalse(stack.contains(-2));
    }

    @Test public void theFirstGoesToTheDropCellAndTheRestFollowInReadingOrder() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 2));
        LauncherWidgetRecord b = app(-2, "b", 0, cell(1, 2));
        LauncherWidgetRecord c = app(-3, "c", 0, cell(2, 2));
        LauncherWidgetRecord wall = app(-9, "wall", 0, cell(2, 0));
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(b);
        stack.add(c);

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 1, 0, pages(a, b, c, wall));

        assertEquals(3, layout.placements.size());
        assertPlaced(layout.placements.get(0), -1, 0, cell(1, 0));
        assertPlaced(layout.placements.get(1), -2, 0, cell(3, 0));
        assertPlaced(layout.placements.get(2), -3, 0, cell(0, 1));
        assertEquals(1, layout.pageCount);
        assertTrue(layout.unplaced.isEmpty());
    }

    @Test public void aTakenDropCellSendsTheFirstToTheNearestFreeCell() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(3, 2));
        LauncherWidgetRecord b = app(-2, "b", 0, cell(2, 2));
        LauncherWidgetRecord taken = app(-9, "x", 0, cell(1, 1));
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(b);

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 1, 1, pages(a, b, taken));

        // (1,0) is the first of the four cells next to (1,1) in reading order.
        assertPlaced(layout.placements.get(0), -1, 0, cell(1, 0));
        assertPlaced(layout.placements.get(1), -2, 0, cell(2, 0));
    }

    @Test public void theItemsOwnPlacesCountAsFree() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 0));
        LauncherWidgetRecord b = app(-2, "b", 0, cell(1, 0));
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(b);

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 1, 0, pages(a, b));

        assertPlaced(layout.placements.get(0), -1, 0, cell(1, 0));
        assertPlaced(layout.placements.get(1), -2, 0, cell(2, 0));
    }

    @Test public void whatDoesNotFitSpillsOntoTheNextPageThenANewOne() {
        List<LauncherWidgetRecord> home = new ArrayList<>();
        // Page 0 full but for (3,2); page 1 full but for (0,0).
        int id = 100;
        for (int page = 0; page < 2; page++) {
            for (int row = 0; row < 3; row++) {
                for (int column = 0; column < 4; column++) {
                    if (page == 0 && column == 3 && row == 2) continue;
                    if (page == 1 && column == 0 && row == 0) continue;
                    home.add(app(-(id++), "f" + id, page, cell(column, row)));
                }
            }
        }
        LauncherWidgetRecord a = app(-1, "a", 2, cell(0, 0));
        LauncherWidgetRecord b = app(-2, "b", 2, cell(1, 0));
        LauncherWidgetRecord c = app(-3, "c", 2, cell(2, 0));
        home.add(a);
        home.add(b);
        home.add(c);
        // A third page holds only the stack, so it would be empty after: lay out from page 0.
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(b);
        stack.add(c);

        HomeMultiPick.Layout layout = stack.layout(GRID, 2, 0, 3, 2,
            pages(home.toArray(new LauncherWidgetRecord[0])));

        assertPlaced(layout.placements.get(0), -1, 0, cell(3, 2));
        assertPlaced(layout.placements.get(1), -2, 1, cell(0, 0));
        assertPlaced(layout.placements.get(2), -3, 2, cell(0, 0));
        assertEquals("a new page after the last", 3, layout.pageCount);
    }

    @Test public void aWidgetTakesTheFirstPlaceItsWholeSpanFits() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 2));
        LauncherWidgetRecord wide = widget(5, 0, new WidgetCellRect(2, 2, 4, 3));
        LauncherWidgetRecord blocker = app(-9, "x", 0, cell(2, 0));
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(wide);

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 0, 0, pages(a, wide, blocker));

        assertPlaced(layout.placements.get(0), -1, 0, cell(0, 0));
        // (1,0) to (3,0) is cut by the blocker at (2,0); the next row has room for two.
        assertPlaced(layout.placements.get(1), 5, 0, new WidgetCellRect(0, 1, 2, 2));
    }

    @Test public void aWidgetTooLargeForTheGridFliesBack() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 0));
        LauncherWidgetRecord huge = widget(5, 0, new WidgetCellRect(0, 0, 5, 1));
        HomeMultiPick stack = new HomeMultiPick(a);
        stack.add(huge);

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 0, 0, pages(a));

        assertEquals(1, layout.placements.size());
        assertEquals(Arrays.asList(5), layout.unplaced);
    }

    @Test public void appsOnlyMakeAFolderWithAnIconInPickOrder() {
        HomeMultiPick stack = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        stack.add(app(-2, "b", 0, cell(1, 0)));
        LauncherWidgetRecord target = app(-7, "t", 0, cell(3, 2));

        LauncherWidgetRecord folder = stack.mergedFolder(target, 16, "Folder");

        assertNotNull(folder);
        assertTrue(folder.isFolder());
        assertEquals(-7, folder.appWidgetId);
        assertEquals(target.cell, folder.cell);
        assertEquals("a", folder.folderName());
        assertEquals(3, folder.folderApps().size());
        assertEquals("a", folder.folderApps().get(0).label);
        assertEquals("b", folder.folderApps().get(1).label);
        assertEquals("t", folder.folderApps().get(2).label);
    }

    @Test public void appsJoinAFolderAtTheEndInPickOrder() {
        HomeMultiPick stack = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        stack.add(app(-2, "b", 0, cell(1, 0)));
        LauncherWidgetRecord target = LauncherWidgetRecord.folder(-7, "Tools",
            Arrays.asList(entry("x"), entry("y")), cell(3, 2), 0);

        LauncherWidgetRecord folder = stack.mergedFolder(target, 16, "Folder");

        assertNotNull(folder);
        assertEquals("Tools", folder.folderName());
        assertEquals(4, folder.folderApps().size());
        assertEquals("a", folder.folderApps().get(2).label);
        assertEquals("b", folder.folderApps().get(3).label);
    }

    @Test public void aStackWithAWidgetOrAFolderOrNoRoomDoesNotMerge() {
        LauncherWidgetRecord target = app(-7, "t", 0, cell(3, 2));
        HomeMultiPick withWidget = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        withWidget.add(widget(5, 0, new WidgetCellRect(1, 0, 3, 1)));
        assertFalse(withWidget.canMergeInto(target, 16));

        HomeMultiPick withFolder = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        withFolder.add(LauncherWidgetRecord.folder(-6, "F", Arrays.asList(entry("x"), entry("y")),
            cell(1, 0), 0));
        assertFalse(withFolder.canMergeInto(target, 16));

        HomeMultiPick sameApp = new HomeMultiPick(app(-1, "t", 0, cell(0, 0)));
        assertFalse("the target's own app", sameApp.canMergeInto(target, 16));

        List<LauncherWidgetRecord.FolderApp> eight = new ArrayList<>();
        for (int i = 0; i < 8; i++) eight.add(entry("m" + i));
        LauncherWidgetRecord nearlyFull = LauncherWidgetRecord.folder(-8, "Full", eight,
            cell(2, 2), 0);
        HomeMultiPick two = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        two.add(app(-2, "b", 0, cell(1, 0)));
        assertFalse("nine is the cap", two.canMergeInto(nearlyFull, 9));
        assertTrue(two.canMergeInto(nearlyFull, 12));
        assertFalse("not into an item of its own stack", two.canMergeInto(app(-2, "b", 0,
            cell(1, 0)), 16));
    }

    @Test public void theDockTakesTheAppsLastPickedFirstSoTheRowReadsInPickOrder() {
        HomeMultiPick stack = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        stack.add(widget(5, 0, new WidgetCellRect(1, 0, 3, 1)));
        stack.add(app(-2, "b", 0, cell(3, 0)));
        stack.add(LauncherWidgetRecord.folder(-6, "F", Arrays.asList(entry("x"), entry("y")),
            cell(0, 1), 0));
        stack.add(app(-3, "c", 0, cell(1, 1)));

        List<HomeMultiPick.Item> order = stack.dockInsertOrder();

        assertEquals(3, order.size());
        assertEquals(-3, order.get(0).id());
        assertEquals(-2, order.get(1).id());
        assertEquals(-1, order.get(2).id());
    }

    @Test public void aDockPinJoinsAsAOneCellAppAfterTheHomeItems() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 0));
        LauncherWidgetRecord b = app(-2, "b", 0, cell(1, 0));
        HomeMultiPick stack = new HomeMultiPick(a);
        assertTrue(stack.add(b));
        AppRef d = new AppRef("com.d", "com.d.Main");
        assertTrue(stack.addFromDock("app:d", d));
        assertFalse("not twice", stack.addFromDock("app:d", d));
        HomeMultiPick.Item picked = stack.dockItem("app:d");
        assertNotNull(picked);
        assertTrue(picked.fromDock());
        assertFalse(stack.first().fromDock());
        assertEquals(HomeMultiPick.OFF_HOME, picked.origin.page);
        assertEquals(3, stack.size());

        HomeMultiPick.Layout layout = stack.layout(GRID, 1, 0, 0, 1, pages(a, b));
        assertEquals(3, layout.placements.size());
        assertPlaced(layout.placements.get(0), -1, 0, cell(0, 1));
        assertPlaced(layout.placements.get(1), -2, 0, cell(1, 1));
        assertPlaced(layout.placements.get(2), picked.id(), 0, cell(2, 1));
    }

    @Test public void aStackHoldingADockPinNeverMerges() {
        LauncherWidgetRecord a = app(-1, "a", 0, cell(0, 0));
        LauncherWidgetRecord target = app(-5, "t", 0, cell(2, 2));
        HomeMultiPick stack = new HomeMultiPick(a);
        assertTrue(stack.canMergeInto(target, 12));
        stack.addFromDock("app:d", new AppRef("com.d", "com.d.Main"));
        assertFalse(stack.canMergeInto(target, 12));
        // Sent back, the stack merges again.
        assertNotNull(stack.remove(stack.dockItem("app:d").id()));
        assertTrue(stack.canMergeInto(target, 12));
    }

    @Test public void twoDockPinsTakeDistinctIds() {
        HomeMultiPick stack = new HomeMultiPick(app(-1, "a", 0, cell(0, 0)));
        stack.addFromDock("app:d", new AppRef("com.d", "com.d.Main"));
        stack.addFromDock("app:e", new AppRef("com.e", "com.e.Main"));
        int d = stack.dockItem("app:d").id();
        int e = stack.dockItem("app:e").id();
        assertTrue(d != e);
        assertTrue(d < -1_000_000 && e < -1_000_000);
    }
}
