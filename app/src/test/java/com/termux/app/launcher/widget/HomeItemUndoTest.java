package com.termux.app.launcher.widget;

import static org.junit.Assert.assertArrayEquals;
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

/**
 * The Undo after a drop on Remove: the item back exactly where it was (page, cell, a folder's
 * name and apps), a page that went with it put back where it stood, and the nearest place left
 * when its own has been taken since.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = android.app.Application.class)
public class HomeItemUndoTest {
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");

    private static Bundle label(String value) {
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, value);
        return options;
    }

    private static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    /** Maps (key -1) at (0, 0) and Clock (key -2) at (1, 0), both on page 0. */
    private static LauncherWidgetRepository home() {
        LauncherWidgetRepository repository =
            new LauncherWidgetRepository(new WidgetTestFixtures.Memory());
        assertNotNull(repository.addAppAt(MAPS, 0, cell(0, 0), label("Maps")));
        assertNotNull(repository.addAppAt(CLOCK, 0, cell(1, 0), label("Clock")));
        return repository;
    }

    @Test
    public void anIconComesBackToItsOwnCellUnderItsOwnKey() {
        LauncherWidgetRepository repository = home();
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.removeRecord(-2));

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(clock, false));

        assertNotNull(result);
        LauncherWidgetRecord back = repository.get(-2);
        assertNotNull(back);
        assertEquals(cell(1, 0), back.cell);
        assertEquals(0, back.page);
        assertEquals("Clock", back.appLabel());
        assertEquals(1, repository.pageCount());
    }

    /** Its cell taken since: the nearest free cell, under its own key, which nothing else was given. */
    @Test
    public void aTakenCellSendsItToTheNearestFreeOne() {
        LauncherWidgetRepository repository = home();
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.removeRecord(-2));
        LauncherWidgetRecord mail = repository.addAppAt(MAIL, 0, cell(1, 0), label("Mail"));
        assertNotNull(mail);
        assertEquals(-3, mail.appWidgetId);

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(clock, false));

        assertNotNull(result);
        assertEquals(-2, result.record.appWidgetId);
        LauncherWidgetRecord back = repository.get(-2);
        assertNotNull(back);
        assertEquals(cell(2, 0), back.cell);
        assertEquals(CLOCK.packageName, back.appRef().packageName);
        assertEquals("Mail", repository.get(-3).appLabel());
    }

    @Test
    public void aFolderComesBackWithItsNameAndApps() {
        LauncherWidgetRepository repository = home();
        LauncherWidgetRecord folder = repository.mergeIntoFolder(-1, -2, "Folder");
        assertNotNull(folder);
        assertTrue(repository.removeRecord(folder.appWidgetId));

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(folder, false));

        assertNotNull(result);
        LauncherWidgetRecord back = repository.get(folder.appWidgetId);
        assertNotNull(back);
        assertTrue(back.isFolder());
        assertEquals(folder.folderName(), back.folderName());
        assertEquals(2, back.folderApps().size());
        assertEquals(folder.folderApps().get(0).stableId(), back.folderApps().get(0).stableId());
        assertEquals(folder.folderApps().get(1).stableId(), back.folderApps().get(1).stableId());
        assertEquals(folder.cell, back.cell);
    }

    /** The last thing on a middle page: the page goes back where it stood, the later page moves on. */
    @Test
    public void aPageThatWentWithItComesBackInPlace() {
        LauncherWidgetRepository repository = new LauncherWidgetRepository(
            new WidgetTestFixtures.Memory());
        assertNotNull(repository.addAppAt(MAPS, 0, cell(0, 0), label("Maps")));
        assertEquals(1, repository.addPage());
        assertEquals(2, repository.addPage());
        assertNotNull(repository.addAppAt(CLOCK, 1, cell(2, 3), label("Clock")));
        assertNotNull(repository.addAppAt(MAIL, 2, cell(0, 0), label("Mail")));
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.removeRecord(-2));
        assertFalse(repository.trimEmptyPageIds().isEmpty());
        assertEquals(2, repository.pageCount());
        assertEquals(1, repository.get(-3).page);

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(clock, true));

        assertNotNull(result);
        assertEquals(3, repository.pageCount());
        LauncherWidgetRecord back = repository.get(-2);
        assertEquals(1, back.page);
        assertEquals(cell(2, 3), back.cell);
        assertEquals(2, repository.get(-3).page);
        assertEquals(0, repository.get(-1).page);
        // The page came back in the middle under a new id (the owner does not reuse 2).
        assertEquals(java.util.Arrays.asList(1, 4, 3), repository.pageIds());
    }

    /** The last page went with it: it is added again after the others, and nothing renumbers. */
    @Test
    public void aLastPageThatWentWithItIsAddedAgain() {
        LauncherWidgetRepository repository = new LauncherWidgetRepository(
            new WidgetTestFixtures.Memory());
        assertNotNull(repository.addAppAt(MAPS, 0, cell(0, 0), label("Maps")));
        assertEquals(1, repository.addPage());
        assertNotNull(repository.addAppAt(CLOCK, 1, cell(3, 4), label("Clock")));
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.removeRecord(-2));
        assertFalse(repository.trimEmptyPageIds().isEmpty());
        assertEquals(1, repository.pageCount());

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(clock, true));

        assertNotNull(result);
        assertEquals(2, repository.pageCount());
        assertEquals(1, repository.get(-2).page);
        assertEquals(cell(3, 4), repository.get(-2).cell);
    }

    /** No room left on its page: wherever a new Home item would go, a new page at the worst. */
    @Test
    public void aFullPageSendsItWhereANewItemWouldGo() {
        LauncherWidgetRepository repository = new LauncherWidgetRepository(
            new WidgetTestFixtures.Memory());
        assertTrue(repository.setGridDefinition(new WidgetGridDefinition(1, 1)));
        assertNotNull(repository.addAppAt(MAPS, 0, cell(0, 0), label("Maps")));
        LauncherWidgetRecord maps = repository.get(-1);
        assertTrue(repository.removeRecord(-1));
        assertNotNull(repository.addAppAt(CLOCK, 0, cell(0, 0), label("Clock")));

        HomeItemUndo.Result result = HomeItemUndo.restore(repository,
            new HomeItemUndo.Snapshot(maps, false));

        assertNotNull(result);
        assertEquals(2, repository.pageCount());
        assertEquals(1, result.record.page);
        assertEquals(cell(0, 0), result.record.cell);
        assertEquals(1, repository.get(result.record.appWidgetId).page);
    }

    /** The plan alone: a removed page past the end is simply appended. */
    @Test
    public void aRemovedPagePastTheEndIsAppended() {
        LauncherWidgetRecord clock = LauncherWidgetRecord.app(-2, CLOCK, cell(0, 0), 4, null);
        HomeItemUndo.Plan plan = HomeItemUndo.plan(new HomeItemUndo.Snapshot(clock, true),
            WidgetGridDefinition.DEFAULT, 2, page -> java.util.Collections.emptyList());
        assertNotNull(plan);
        assertEquals(2, plan.page);
        assertTrue(plan.appendsPage);
        assertEquals(false, plan.insertsPage);
    }

    @Test
    public void aMultiPickDropComesBackWholeInOneStep() {
        LauncherWidgetRepository repository = home();
        LauncherWidgetRecord maps = repository.get(-1);
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.replaceRecords(java.util.Collections.<Integer>emptyList(),
            java.util.Arrays.asList(maps.withPage(1).withCell(cell(2, 2)),
                clock.withPage(1).withCell(cell(3, 2))), 2));
        assertEquals(2, repository.pageCount());
        long revision = repository.revision();

        assertTrue(HomeItemUndo.restoreMoved(repository, new HomeItemUndo.MoveSnapshot(
            java.util.Arrays.asList(maps, clock), 1)));

        assertEquals("one write", revision + 1, repository.revision());
        assertEquals(0, repository.get(-1).page);
        assertEquals(cell(0, 0), repository.get(-1).cell);
        assertEquals(0, repository.get(-2).page);
        assertEquals(cell(1, 0), repository.get(-2).cell);
    }

    @Test
    public void aMergedDropComesBackAsTheIconsItTook() {
        LauncherWidgetRepository repository = home();
        assertNotNull(repository.addAppAt(MAIL, 0, cell(2, 0), label("Mail")));
        LauncherWidgetRecord maps = repository.get(-1);
        LauncherWidgetRecord clock = repository.get(-2);
        LauncherWidgetRecord mail = repository.get(-3);
        HomeMultiPick stack = new HomeMultiPick(maps);
        stack.add(clock);
        LauncherWidgetRecord folder = stack.mergedFolder(mail, 16, "Folder");
        assertNotNull(folder);
        assertTrue(repository.replaceRecords(java.util.Arrays.asList(-1, -2),
            java.util.Collections.singletonList(folder), 1));
        assertEquals(1, repository.records().size());

        assertTrue(HomeItemUndo.restoreMoved(repository, new HomeItemUndo.MoveSnapshot(
            java.util.Arrays.asList(maps, clock, mail), 1)));

        assertEquals(3, repository.records().size());
        assertTrue(repository.get(-3).isApp());
        assertEquals(cell(0, 0), repository.get(-1).cell);
        assertEquals(cell(1, 0), repository.get(-2).cell);
    }

    @Test
    public void aPlaceTakenSinceSendsThatItemToTheNearestFreeCell() {
        LauncherWidgetRepository repository = home();
        LauncherWidgetRecord maps = repository.get(-1);
        LauncherWidgetRecord clock = repository.get(-2);
        assertTrue(repository.replaceRecords(java.util.Collections.<Integer>emptyList(),
            java.util.Arrays.asList(maps.withCell(cell(3, 3)), clock.withCell(cell(2, 3))), 1));
        assertNotNull(repository.addAppAt(MAIL, 0, cell(0, 0), label("Mail")));

        assertTrue(HomeItemUndo.restoreMoved(repository, new HomeItemUndo.MoveSnapshot(
            java.util.Arrays.asList(maps, clock), 1)));

        assertEquals(cell(0, 0), repository.get(-3).cell);
        assertFalse(cell(0, 0).equals(repository.get(-1).cell));
        assertFalse(repository.get(-1).cell.equals(repository.get(-2).cell));
        assertEquals(0, repository.get(-1).page);
        assertEquals(0, repository.get(-2).page);
    }

    private static LauncherWidgetRecord widget(int id, int page, WidgetCellRect cell) {
        return new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0,
            LauncherWidgetRecord.State.ACTIVE, cell, page, null, null);
    }

    @Test
    public void aMultiPickWithAWidgetAndAFolderComesBackWhole() {
        LauncherWidgetRepository repository = home();
        assertNotNull(repository.addAppAt(MAIL, 0, cell(2, 0), label("Mail")));
        LauncherWidgetRecord folder = LauncherWidgetRecord.folder(-4, "Tools",
            java.util.Arrays.asList(
                new LauncherWidgetRecord.FolderApp(MAPS, "Maps"),
                new LauncherWidgetRecord.FolderApp(CLOCK, "Clock")),
            cell(0, 1), 0);
        LauncherWidgetRecord widget = widget(7, 0, new WidgetCellRect(2, 2, 4, 4));
        assertTrue(repository.putRecords(java.util.Arrays.asList(folder, widget)));
        LauncherWidgetRecord mail = repository.get(-3);

        assertTrue(repository.replaceRecords(java.util.Collections.<Integer>emptyList(),
            java.util.Arrays.asList(folder.withPage(1).withCell(cell(0, 0)),
                widget.withPage(1).withCell(new WidgetCellRect(2, 2, 4, 4)),
                mail.withPage(1).withCell(cell(1, 0))), 2));

        assertTrue(HomeItemUndo.restoreMoved(repository, new HomeItemUndo.MoveSnapshot(
            java.util.Arrays.asList(folder, widget, mail), 1)));

        assertEquals(0, repository.get(7).page);
        assertEquals(new WidgetCellRect(2, 2, 4, 4), repository.get(7).cell);
        assertTrue(repository.get(-4).isFolder());
        assertEquals(0, repository.get(-4).page);
        assertEquals(cell(0, 1), repository.get(-4).cell);
        assertEquals(0, repository.get(-3).page);
    }
}
