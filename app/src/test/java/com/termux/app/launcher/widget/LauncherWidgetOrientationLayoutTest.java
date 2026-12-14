package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ComponentName;
import android.os.Build;
import android.os.Bundle;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Rotation. Only the portrait arrangement is kept (ADR 0020 §12): a turn to landscape and back
 * leaves the portrait wall exactly as the user left it, and no landscape shelf is stored. The first turn into an orientation still
 * seeds from the other one's layout, and a save written before any of this existed moves nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class LauncherWidgetOrientationLayoutTest {

    private static final String PORTRAIT_KEY = "portrait";
    private static final String LANDSCAPE_KEY = "landscape";
    private static final WidgetGridDefinition PORTRAIT = new WidgetGridDefinition(5, 4);
    private static final WidgetGridDefinition LANDSCAPE = new WidgetGridDefinition(3, 6);

    /** The reproduction: without a layout per orientation, the second reflow starts from the first. */
    @Test public void portraitToLandscapeAndBackRestoresTheOriginalCells() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertEquals(PORTRAIT, repository.gridDefinition());
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 4, 4), 0)));
        assertTrue(repository.putRecord(record(2, new WidgetCellRect(0, 4, 2, 5), 0)));
        // The orientation the wall was arranged in is named first; nothing moves for it.
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));

        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        assertEquals(LANDSCAPE, repository.gridDefinition());
        // Landscape is shorter: the tall widget was squeezed to fit it.
        assertEquals(new WidgetCellRect(0, 0, 4, 3), repository.get(1).cell);

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));

        assertEquals(PORTRAIT, repository.gridDefinition());
        assertEquals(new WidgetCellRect(0, 0, 4, 4), repository.get(1).cell);
        assertEquals(new WidgetCellRect(0, 4, 2, 5), repository.get(2).cell);
        assertEquals(0, repository.get(1).page);
        assertEquals(0, repository.get(2).page);
        assertEquals(1, repository.pageCount());
    }

    @Test public void onlyThePortraitArrangementIsKept() {
        // ADR 0020 §12: one arrangement for both orientations, the portrait one. A move made
        // while landscape was on screen is not shelved for landscape.
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(4, 1, 6, 3), 0)));

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertEquals("portrait is untouched by a landscape move",
            new WidgetCellRect(0, 0, 2, 2), repository.get(1).cell);
        assertTrue(repository.storedOrientations().isEmpty());
        assertFalse("no landscape shelf is stored",
            storage.value.contains("\"layouts\""));
    }

    @Test public void aSaveWithALandscapeShelfLoadsItsPortraitArrangement() throws Exception {
        // The fixture: a wall saved while landscape was on screen, its portrait arrangement on
        // the shelf, and a stale landscape copy beside it from an older build.
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository seed = new LauncherWidgetRepository(storage);
        assertTrue(seed.putRecord(record(1, new WidgetCellRect(0, 0, 4, 4), 0)));
        assertFalse(seed.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(seed.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        assertTrue(seed.putRecord(record(1, new WidgetCellRect(2, 0, 6, 3), 0)));
        JSONObject saved = new JSONObject(storage.value);
        JSONObject shelf = saved.getJSONObject("layouts");
        JSONObject portrait = shelf.getJSONObject(PORTRAIT_KEY);
        shelf.put(LANDSCAPE_KEY, new JSONObject(portrait.toString()));
        storage.value = saved.toString();

        LauncherWidgetRepository loaded = new LauncherWidgetRepository(storage);
        assertEquals(java.util.Collections.singleton(PORTRAIT_KEY), loaded.storedOrientations());
        assertTrue(loaded.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertEquals(new WidgetCellRect(0, 0, 4, 4), loaded.get(1).cell);
        assertFalse(new JSONObject(storage.value).has("layouts"));
    }

    @Test public void aPortraitSaveDropsItsLandscapeShelfOnTheNextWrite() throws Exception {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository seed = new LauncherWidgetRepository(storage);
        assertTrue(seed.putRecord(record(1, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertFalse(seed.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        JSONObject saved = new JSONObject(storage.value);
        JSONObject cells = new JSONObject().put("pages", 1).put("rows", 3).put("columns", 6);
        saved.put("layouts", new JSONObject().put(LANDSCAPE_KEY, cells));
        storage.value = saved.toString();

        LauncherWidgetRepository loaded = new LauncherWidgetRepository(storage);
        assertTrue(loaded.storedOrientations().isEmpty());
        assertTrue(loaded.putRecord(record(2, new WidgetCellRect(2, 0, 3, 1), 0)));
        assertFalse(new JSONObject(storage.value).has("layouts"));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), loaded.get(1).cell);
    }

    @Test public void theSameGridInBothOrientationsStillKeepsTwoArrangements() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, PORTRAIT));
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(2, 3, 4, 5), 0)));

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), repository.get(1).cell);
    }

    @Test public void aWidgetAddedWhileTheOtherSideWasShowingKeepsItsPlaceAndFindsRoom() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        // Added while landscape was on screen, so portrait's shelf has never heard of them.
        assertTrue(repository.putRecord(record(2, new WidgetCellRect(2, 0, 4, 2), 0)));
        assertTrue(repository.putRecord(record(3, new WidgetCellRect(4, 2, 5, 3), 0)));

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));

        assertEquals("the widget portrait remembers is where it was",
            new WidgetCellRect(0, 0, 2, 2), repository.get(1).cell);
        assertEquals(3, repository.records().size());
        // Neither newcomer was dropped, and neither sits on top of anything.
        assertTrue(WidgetGridPlacementPolicy.validate(PORTRAIT, repository.recordsOnPage(0)));
    }

    @Test public void oneRemovedOnTheOtherSideIsNotBroughtBack() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 2, 2), 0)));
        assertTrue(repository.putRecord(record(2, new WidgetCellRect(2, 0, 4, 2), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        assertTrue(repository.removeRecord(2));

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertEquals(1, repository.records().size());
        assertNull(repository.get(2));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), repository.get(1).cell);
    }

    @Test public void aV3SaveIsAdoptedWithoutMovingAnything() throws Exception {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository seed = new LauncherWidgetRepository(storage);
        assertTrue(seed.putRecord(record(1, new WidgetCellRect(1, 2, 3, 4), 0)));
        JSONObject v3 = new JSONObject(storage.value).put("version", 3);
        v3.remove("orientation");
        v3.remove("layouts");
        storage.value = v3.toString();

        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertNull("a v3 save names no orientation", repository.orientation());
        assertEquals(new WidgetCellRect(1, 2, 3, 4), repository.get(1).cell);
        // Naming the orientation on screen moves nothing, and the next write is v4.
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertEquals(new WidgetCellRect(1, 2, 3, 4), repository.get(1).cell);
        assertEquals(4, new JSONObject(storage.value).getInt("version"));
        assertEquals(PORTRAIT_KEY, new JSONObject(storage.value).getString("orientation"));
    }

    @Test public void aTurnIsRefusedWhileAnAddIsInFlight() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        long revision = repository.revision();
        assertTrue(repository.reservePending(revision, new WidgetAddTransaction("token", 9,
            new ComponentName("pkg", "P9"), 0, WidgetAddTransaction.Stage.ALLOCATED,
            new WidgetCellRect(0, 0, 2, 2), 0, revision, null, new Bundle(), 10)));

        assertFalse(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));
        assertEquals(PORTRAIT_KEY, repository.orientation());
        assertEquals(PORTRAIT, repository.gridDefinition());
    }

    @Test public void theShelfSurvivesAReloadAndNamesOnlyTheOtherSides() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 4, 4), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, LANDSCAPE));

        assertEquals(java.util.Collections.singleton(PORTRAIT_KEY), repository.storedOrientations());
        LauncherWidgetRepository reloaded = new LauncherWidgetRepository(storage);
        assertEquals(LANDSCAPE_KEY, reloaded.orientation());
        assertEquals(java.util.Collections.singleton(PORTRAIT_KEY), reloaded.storedOrientations());
    }

    /**
     * ADR 0020 §13: landscape with a grid of its own is the portrait layout put through the
     * wall's reflow rule, and the turn back gives portrait's layout exactly, whatever the
     * landscape pass did.
     */
    @Test public void landscapesOwnGridIsTheReflowOfThePortraitLayoutAndTheTurnBackIsExact() {
        WidgetTestFixtures.Memory storage = new WidgetTestFixtures.Memory();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(storage);
        assertTrue(repository.putRecord(record(1, new WidgetCellRect(0, 0, 4, 4), 0)));
        assertTrue(repository.putRecord(record(2, new WidgetCellRect(0, 4, 2, 5), 0)));
        assertTrue(repository.putRecord(record(3, new WidgetCellRect(2, 4, 4, 5), 0)));
        assertFalse(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        java.util.LinkedHashMap<Integer, LauncherWidgetRecord> portrait =
            new java.util.LinkedHashMap<>();
        for (LauncherWidgetRecord record : repository.records()) portrait.put(record.appWidgetId, record);

        WidgetGridDefinition wide = new WidgetGridDefinition(3, 8);
        int[] pages = {repository.pageCount()};
        java.util.LinkedHashMap<Integer, LauncherWidgetRecord> expected =
            WidgetGridReflow.reflow(portrait, wide, pages);
        assertTrue(repository.applyOrientation(LANDSCAPE_KEY, wide));
        for (LauncherWidgetRecord want : expected.values()) {
            LauncherWidgetRecord got = repository.get(want.appWidgetId);
            assertEquals(want.cell, got.cell);
            assertEquals(want.page, got.page);
        }
        assertEquals(pages[0], repository.pageCount());
        // Portrait's cells are kept aside, for the size reports and the turn back.
        for (LauncherWidgetRecord want : portrait.values())
            assertEquals(want.cell, repository.portraitCell(want.appWidgetId));

        assertTrue(repository.applyOrientation(PORTRAIT_KEY, PORTRAIT));
        for (LauncherWidgetRecord want : portrait.values()) {
            LauncherWidgetRecord got = repository.get(want.appWidgetId);
            assertEquals(want.cell, got.cell);
            assertEquals(want.page, got.page);
        }
        assertEquals(1, repository.pageCount());
        assertEquals(PORTRAIT, repository.gridDefinition());
    }

    private static LauncherWidgetRecord record(int id, WidgetCellRect cell, int page) {
        return new LauncherWidgetRecord(id, new ComponentName("pkg", "P" + id), 0L,
            LauncherWidgetRecord.State.ACTIVE, cell, page, null, null);
    }
}
