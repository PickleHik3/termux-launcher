package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.NonNull;

import com.termux.app.launcher.items.ItemCommand;
import com.termux.app.launcher.items.ItemRules;
import com.termux.app.launcher.items.ItemUndo;
import com.termux.app.launcher.items.ItemWriter;
import com.termux.app.launcher.items.Place;
import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Home's writes through the one writer: each command lands in Home's records, and its Undo puts
 * them back as {@link HomeItemUndo} did (own cell and key, a page that went back in its place, the
 * nearest free cell when its own was taken since).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeItemBackendTest {
    private static final AppRef A = new AppRef("com.a", "com.a.Main");
    private static final AppRef B = new AppRef("com.b", "com.b.Main");
    private static final AppRef C = new AppRef("com.c", "com.c.Main");

    private final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
    private final HomeItemBackend backend = new HomeItemBackend(repository);
    private final List<Runnable> undos = new ArrayList<>();
    private int refused;
    private final ItemWriter writer = new ItemWriter(backend, ItemRules.Capacities.DEFAULT,
        new ItemUndo(), new ItemUndo.Notices() {
            @Override public void undoable(@NonNull String label, boolean removal,
                                           @NonNull Runnable onUndo) {
                undos.add(onUndo);
            }

            @Override public void refused() {
                refused++;
            }
        });

    private static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    private static Bundle label(String value) {
        Bundle options = new Bundle();
        options.putString(LauncherWidgetRecord.APP_LABEL, value);
        return options;
    }

    private int add(AppRef app, int page, WidgetCellRect at, String name) {
        LauncherWidgetRecord record = repository.addAppAt(app, page, at, label(name));
        assertNotNull(record);
        return record.appWidgetId;
    }

    private void undo() {
        undos.get(undos.size() - 1).run();
    }

    @Test public void aMoveLandsAndItsUndoPutsItBack() {
        int a = add(A, 0, cell(0, 0), "A");
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Move(a, backend.place(0, cell(2, 3))), "Moved")
            .done());
        assertEquals(cell(2, 3), repository.get(a).cell);

        undo();

        assertEquals(0, refused);
        assertEquals(cell(0, 0), repository.get(a).cell);
        assertEquals("A", repository.get(a).appLabel());
    }

    @Test public void anUndoAfterTheItemMovedElsewhereIsRefused() {
        int a = add(A, 0, cell(0, 0), "A");
        writer.snapshot();
        writer.commit(new ItemCommand.Move(a, backend.place(0, cell(2, 3))), "Moved");
        // Another path moves it on.
        repository.putRecord(repository.get(a).withCell(cell(3, 3)));

        undo();

        assertEquals(1, refused);
        assertEquals(cell(3, 3), repository.get(a).cell);
    }

    @Test public void aRemovedIconAloneOnItsPageComesBackWithItsPage() {
        add(B, 0, cell(0, 0), "B");
        repository.setPages(3, Collections.<Integer>emptyList());
        int a = add(A, 1, cell(1, 1), "A");
        add(C, 2, cell(0, 0), "C");
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Remove(a), "Removed").done());
        repository.trimEmptyPageIds();
        assertNull(repository.get(a));
        assertEquals(2, repository.pageCount());

        undo();

        assertEquals(0, refused);
        assertEquals(3, repository.pageCount());
        assertEquals(1, repository.get(a).page);
        assertEquals(cell(1, 1), repository.get(a).cell);
        assertEquals("A", repository.get(a).appLabel());
    }

    @Test public void aRemovedIconWhoseCellWasTakenComesBackToTheNearestFreeCell() {
        int a = add(A, 0, cell(1, 1), "A");
        writer.snapshot();
        writer.commit(new ItemCommand.Remove(a), "Removed");
        add(B, 0, cell(1, 1), "B");

        undo();

        LauncherWidgetRecord back = null;
        for (LauncherWidgetRecord record : repository.records()) {
            if (record.isApp() && A.stableId().equals(record.appRef().stableId())) back = record;
        }
        assertNotNull(back);
        assertEquals(2, repository.records().size());
        assertEquals(0, back.page);
        assertTrue(!back.cell.equals(cell(1, 1)));
    }

    @Test public void aMergeMakesAFolderTargetFirstAndItsUndoBringsBothIconsBack() {
        int a = add(A, 0, cell(0, 0), "A");
        int b = add(B, 0, cell(1, 0), "B");
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Merge(a, b, "A"), "Folder").done());
        assertNull(repository.get(a));
        LauncherWidgetRecord folder = repository.get(b);
        assertNotNull("the folder takes the target's key", folder);
        assertTrue(folder.isFolder());
        assertEquals("A", folder.folderName());
        assertEquals(cell(1, 0), folder.cell);
        assertEquals(Arrays.asList(B.stableId(), A.stableId()), stableIds(folder));

        undo();

        assertEquals(0, refused);
        assertEquals(cell(0, 0), repository.get(a).cell);
        assertTrue(repository.get(b).isApp());
        assertEquals(cell(1, 0), repository.get(b).cell);
        assertEquals("B", repository.get(b).appLabel());
    }

    @Test public void aStackLandsOnCellsItsOwnItemsLeftAndComesBackInOneStep() {
        int a = add(A, 0, cell(0, 0), "A");
        int b = add(B, 0, cell(1, 0), "B");
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.MoveAll(Arrays.asList(
            new ItemCommand.Move(a, backend.place(0, cell(1, 0))),
            new ItemCommand.Move(b, backend.place(0, cell(2, 0))))), "Moved").done());
        assertEquals(cell(1, 0), repository.get(a).cell);
        assertEquals(cell(2, 0), repository.get(b).cell);

        undo();

        assertEquals(cell(0, 0), repository.get(a).cell);
        assertEquals(cell(1, 0), repository.get(b).cell);
    }

    @Test public void aMemberReordersAndTakesOutAndTheFolderDissolvesAndComesBack() {
        add(A, 0, cell(0, 0), "A");
        int b = add(B, 0, cell(1, 0), "B");
        writer.snapshot();
        writer.commitQuiet(new ItemCommand.Merge(backend.itemIdOf(
            repository.records().get(0).appWidgetId), b, "A"));
        writer.snapshot();
        int memberA = backend.memberIdOf(b, A.stableId());
        assertTrue(memberA != 0);

        assertTrue(writer.commit(new ItemCommand.Move(memberA, new Place.Folder(
            backend.itemIdOf(b), 0)), "Moved").done());
        assertEquals(Arrays.asList(A.stableId(), B.stableId()), stableIds(repository.get(b)));
        undo();
        assertEquals(Arrays.asList(B.stableId(), A.stableId()), stableIds(repository.get(b)));

        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Move(memberA, backend.place(0, cell(3, 3))),
            "Moved").done());
        LauncherWidgetRecord left = repository.get(b);
        assertTrue("the last app takes the folder's key and cell", left.isApp());
        assertEquals(B.stableId(), left.appRef().stableId());
        assertEquals(2, repository.records().size());

        undo();

        assertEquals(0, refused);
        assertEquals(1, repository.records().size());
        assertTrue(repository.get(b).isFolder());
        assertEquals(Arrays.asList(B.stableId(), A.stableId()), stableIds(repository.get(b)));
    }

    @Test public void anUndoWithOneItemThatFitsNowhereChangesNothing() {
        int a = add(A, 0, cell(0, 0), "A");
        repository.setPages(2, Collections.<Integer>emptyList());
        // A built-in as wide as the grid, alone on its page.
        int wide = repository.allocateBuiltinId();
        assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(wide, "battery",
            new WidgetCellRect(0, 0, WidgetGridDefinition.DEFAULT_COLUMNS, 1), 1, null)));
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Batch(Arrays.asList(
            new ItemCommand.Remove(backend.itemIdOf(a)),
            new ItemCommand.Remove(backend.itemIdOf(wide)))), "Removed").done());
        repository.trimEmptyPageIds();
        // The grid narrows: the built-in has no place anywhere now.
        assertTrue(repository.setGridDefinition(new WidgetGridDefinition(
            WidgetGridDefinition.DEFAULT_ROWS, WidgetGridDefinition.DEFAULT_COLUMNS - 1)));
        int records = repository.records().size();

        undo();

        assertEquals(1, refused);
        assertNull("the app that had a place is not put back alone", repository.get(a));
        assertEquals(records, repository.records().size());
    }

    @Test public void whatAnUndoKeepsIsLetGoAfterTheWritesItCanSpan() {
        int a = add(A, 0, cell(0, 0), "A");
        int b = add(B, 0, cell(1, 0), "B");
        writer.snapshot();
        assertTrue(writer.commit(new ItemCommand.Remove(backend.itemIdOf(a)), "Removed").done());
        assertTrue(backend.keptForUndo() > 0);
        for (int i = 0; i < HomeItemBackend.KEPT_WRITES; i++) {
            writer.snapshot();
            assertTrue(writer.commitQuiet(new ItemCommand.Move(backend.itemIdOf(b),
                backend.place(0, cell(2 + i % 2, 1)))).done());
        }

        assertEquals(0, backend.keptForUndo());
    }

    @Test public void anAppCarriedOutOfAFolderAndRemovedComesBackIntoTheFolder() {
        add(A, 0, cell(0, 0), "A");
        int b = add(B, 0, cell(1, 0), "B");
        writer.snapshot();
        assertTrue(writer.commitQuiet(new ItemCommand.Merge(backend.itemIdOf(
            repository.records().get(0).appWidgetId), backend.itemIdOf(b), "Pair")).done());
        com.termux.app.launcher.items.ItemSnapshot before = writer.snapshot();
        int memberA = backend.memberIdOf(b, A.stableId());
        // Carried out (the folder dissolves into B), then dropped on Remove.
        assertTrue(writer.commitQuiet(new ItemCommand.Move(memberA,
            backend.place(0, cell(3, 3)))).done());
        assertTrue(writer.commitQuiet(new ItemCommand.Remove(memberA)).done());
        assertEquals(1, repository.records().size());

        ItemCommand.Restore back = ItemWriter.inverseBetween(before, writer.snapshot());
        assertNotNull(back);
        assertTrue(writer.commitQuiet(back).done());

        assertEquals(1, repository.records().size());
        assertTrue(repository.get(b).isFolder());
        assertEquals(Arrays.asList(B.stableId(), A.stableId()), stableIds(repository.get(b)));
    }

    private static List<String> stableIds(LauncherWidgetRecord folder) {
        List<String> out = new ArrayList<>();
        for (LauncherWidgetRecord.FolderApp app : folder.folderApps()) out.add(app.stableId());
        return out;
    }
}
