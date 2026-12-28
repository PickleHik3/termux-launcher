package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * 1.x's always-on Home keyboard took rows of the grid and kept the wall as it stood in the same
 * payload. An install saved that way gets its rows back: the wall exactly as it stood when nothing
 * was edited since, else the grid alone, the regained rows empty.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LauncherWidgetRepositoryRowSnapshotTest {

    private final WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();

    /**
     * An install of 1.x whose keyboard took two of the default 5x4 grid's rows: a wide widget on
     * top, a corner one at the bottom (sent to a page of its own) and a full-page one (cut).
     */
    private LauncherWidgetRepository savedAlwaysOn() throws JSONException {
        LauncherWidgetRepository before = new LauncherWidgetRepository(storage);
        assertTrue(before.putRecord(record(1, new WidgetCellRect(0, 0, 4, 2), 0)));
        assertTrue(before.putRecord(record(2, new WidgetCellRect(2, 3, 4, 5), 0)));
        assertTrue(before.addPage() == 1);
        assertTrue(before.putRecord(record(3, new WidgetCellRect(0, 0, 4, 5), 1)));
        // A cut by the wall's size keeps the wall in the same form, under its own name.
        assertTrue(before.setGridDefinition(new WidgetGridDefinition(3, 4), true));
        JSONObject payload = new JSONObject(storage.value);
        JSONObject kept = (JSONObject) payload.remove("capSnapshot");
        payload.put("rowSnapshot", kept.put("rows", 2));
        storage.value = payload.toString();
        LauncherWidgetRepository saved = new LauncherWidgetRepository(storage);
        assertTrue(saved.hasGridRowSnapshot());
        assertEquals(3, saved.pageCount());
        return saved;
    }

    @Test public void theWallComesBackAsItStoodBeforeTheKeyboard() throws JSONException {
        LauncherWidgetRepository repository = savedAlwaysOn();

        assertTrue(repository.restoreGridRows());

        assertEquals(new WidgetGridDefinition(5, 4), repository.gridDefinition());
        assertEquals(new WidgetCellRect(0, 0, 4, 2), repository.get(1).cell);
        assertEquals(new WidgetCellRect(2, 3, 4, 5), repository.get(2).cell);
        assertEquals(0, repository.get(2).page);
        assertEquals(new WidgetCellRect(0, 0, 4, 5), repository.get(3).cell);
        assertEquals("the page made for the corner widget goes", 2, repository.pageCount());
        assertFalse("given back once", new LauncherWidgetRepository(storage).hasGridRowSnapshot());
    }

    @Test public void anEditedWallKeepsItsWidgetsAndOnlyGrows() throws JSONException {
        java.util.List<java.util.function.Consumer<LauncherWidgetRepository>> edits = java.util.List.of(
            r -> assertTrue(r.putRecord(r.get(2).withCell(new WidgetCellRect(0, 1, 2, 3)))),
            r -> assertTrue(r.putRecord(record(9, new WidgetCellRect(0, 2, 1, 3), 0))),
            r -> assertTrue(r.removeRecord(1)),
            r -> assertTrue(r.addFreshPage() >= 0));
        for (java.util.function.Consumer<LauncherWidgetRepository> edit : edits) {
            storage.value = null;
            LauncherWidgetRepository repository = savedAlwaysOn();
            edit.accept(repository);
            WidgetCellRect corner = repository.get(2).cell;
            int pages = repository.pageCount();

            // The edit is still known after a restart.
            repository = new LauncherWidgetRepository(storage);
            assertFalse(repository.restoreGridRows());

            assertFalse(repository.hasGridRowSnapshot());
            assertEquals(new WidgetGridDefinition(5, 4), repository.gridDefinition());
            assertEquals(corner, repository.get(2).cell);
            assertEquals(new WidgetCellRect(0, 0, 4, 3), repository.get(3).cell);
            assertEquals(pages, repository.pageCount());
        }
    }

    @Test public void anInstallWithoutItIsLeftAlone() {
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 4, 2), 0)));
        String before = repository.serialize();

        assertFalse(repository.restoreGridRows());

        assertEquals(before, repository.serialize());
    }

    private static LauncherWidgetRecord record(int id, WidgetCellRect cell, int page) {
        return new LauncherWidgetRecord(id, new ComponentName("pkg", "P" + id), 0,
            LauncherWidgetRecord.State.ACTIVE, cell, page, new Bundle(), null);
    }
}
