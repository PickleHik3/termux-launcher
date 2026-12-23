package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;

import com.termux.app.journal.EditJournal;
import com.termux.app.overview.PagesJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.ThingIds;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The Add sheet's adds and replacements on Home, through the real pane controller and host: a
 * replacement keeps the widget it stands in for until the new one is in (a cancelled
 * configuration or a refused write costs nothing), it stays on its page, every add is one Undo
 * step that takes exactly that widget off, and a refused write keeps Undo's and Revert's steps.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetAddReplaceUndoTest {

    private static AddItem builtin() {
        WidgetProviderItem row = WidgetProviderItem.builtin(0L, "weather", "Weather", 2, 2, 1, 1, true);
        return new AddItem(AddItem.KIND_WIDGET, "builtin:weather", row.label, row);
    }

    /** An app widget with its own configuration screen, bound without asking. */
    private static AddItem configured() {
        WidgetProviderItem row = new WidgetProviderItem(0L, WidgetTestFixtures.info(true), "Notes",
            2, 2, 1, 1, true);
        return new AddItem(AddItem.KIND_WIDGET, "notes", row.label, row);
    }

    @Test public void replacementPreservesOriginalUntilCommit() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();

        // A configuration the user backs out of: the old widget never left.
        assertEquals(ThingIds.HOME, f.target().place(configured(), ThingIds.widget(old)));
        assertNotNull("the old widget stays while the new one is configured", f.repository.get(old));
        assertEquals(old, f.repository.pending().replacesId);
        int waiting = f.platform.lastConfigureId;
        f.configureResult(waiting, Activity.RESULT_CANCELED);
        assertNotNull("a cancelled configuration keeps the old widget", f.repository.get(old));
        assertNull(f.repository.get(waiting));
        assertNull(f.repository.pending());
        assertEquals("nothing landed, so nothing to undo", 0, f.pane.widgetEditChanges());

        // A refused write: the old widget is still there, alone in its cell.
        f.memory.fail = true;
        assertNull(f.target().place(builtin(), ThingIds.widget(old)));
        f.memory.fail = false;
        assertNotNull("a refused write keeps the old widget", f.repository.get(old));
        assertEquals(1, f.repository.records().size());

        // The configuration finishes: the new widget is in the old one's cell, the old one gone.
        f.target().place(configured(), ThingIds.widget(old));
        int fresh = f.platform.lastConfigureId;
        f.configureResult(fresh, Activity.RESULT_OK);
        assertNull("the save that put the new one in took the old one off", f.repository.get(old));
        assertNotNull(f.repository.get(fresh));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), f.repository.get(fresh).cell);
    }

    @Test public void replacementKeepsLastWidgetOnItsPage() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 1, 1), 0);
        assertTrue(f.repository.addPage() >= 0);
        int lonely = f.putBuiltin(new WidgetCellRect(1, 1, 3, 3), 1);
        int third = f.repository.addPage();
        assertTrue(third >= 0);
        f.putBuiltin(new WidgetCellRect(0, 0, 1, 1), 2);
        f.renderAndLayout();
        f.open();

        String placed = f.target().place(builtin(), ThingIds.widget(lonely));
        assertNotNull(placed);
        int fresh = ThingIds.widgetId(placed, 0);
        assertNull(f.repository.get(lonely));
        assertEquals("no page was trimmed under the replacement", 3, f.repository.pageCount());
        assertEquals("it stands on the old one's page", 1, f.repository.get(fresh).page);
        assertEquals(new WidgetCellRect(1, 1, 3, 3), f.repository.get(fresh).cell);
    }

    @Test public void undoRemovesAddedWidget() {
        Fixture f = new Fixture();
        int kept = f.putBuiltin(new WidgetCellRect(3, 3, 4, 4), 0);
        f.renderAndLayout();
        f.open();

        // A built-in, with nothing selected: one step, and Undo takes exactly it off.
        String placed = f.target().place(builtin(), null);
        assertNotNull(placed);
        int added = ThingIds.widgetId(placed, 0);
        assertNotNull(f.repository.get(added));
        assertEquals("one add, one step", 1, f.journal.size());
        assertTrue(f.journal.undo());
        assertNull("Undo took the added widget off", f.repository.get(added));
        assertNotNull("and nothing else", f.repository.get(kept));
        assertEquals(1, f.repository.records().size());

        // An app widget whose configuration lands later: the step is recorded when it lands.
        assertEquals(ThingIds.HOME, f.target().place(configured(), null));
        assertEquals("nothing yet while it is configured", 0, f.journal.size());
        int platform = f.platform.lastConfigureId;
        f.configureResult(platform, Activity.RESULT_OK);
        assertNotNull(f.repository.get(platform));
        assertEquals(1, f.journal.size());
        assertTrue(f.journal.undo());
        assertNull("Undo took the configured widget off", f.repository.get(platform));
        assertTrue("and gave its ID back", f.platform.deleted.contains(platform));
        assertNotNull(f.repository.get(kept));
    }

    @Test public void undoOfAReplacementPutsTheBuiltinBack() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        String placed = f.target().place(builtin(), ThingIds.widget(old));
        assertNotNull(placed);
        assertTrue(f.journal.undo());
        assertNull(f.repository.get(ThingIds.widgetId(placed, 0)));
        assertNotNull("the replaced built-in stands where it stood", f.repository.get(old));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), f.repository.get(old).cell);
    }

    @Test public void undoAfterTheRevertButtonBringsAddedWidgetsBack() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        // A built-in stands in for another, and an app's widget joins them.
        int fresh = ThingIds.widgetId(f.target().place(builtin(), ThingIds.widget(old)), 0);
        f.target().place(configured(), null);
        int platform = f.platform.lastConfigureId;
        f.configureResult(platform, Activity.RESULT_OK);
        LauncherWidgetRecord app = f.repository.get(platform);
        assertNotNull(app);

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());
        assertNotNull("the opening layout is back", f.repository.get(old));
        assertEquals(1, f.repository.records().size());
        assertFalse("the app's widget keeps its ID for Undo", f.platform.deleted.contains(platform));

        assertTrue(f.journal.undo());
        assertNull(f.repository.get(old));
        assertNotNull(f.repository.get(fresh));
        assertEquals("where it stood", app.cell, f.repository.get(platform).cell);

        // The steps before the Revert take each off again, for good.
        assertTrue(f.journal.undo());
        assertNull(f.repository.get(platform));
        assertTrue("and now its ID is given back", f.platform.deleted.contains(platform));
        assertTrue(f.journal.undo());
        assertNotNull(f.repository.get(old));
        assertNull(f.repository.get(fresh));
    }

    @Test public void leavingAfterARevertGivesTheHeldWidgetsIdBack() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        f.target().place(configured(), null);
        int platform = f.platform.lastConfigureId;
        f.configureResult(platform, Activity.RESULT_OK);
        f.journal.revertAsStep();

        f.controller.thingProvider().attach(null);

        assertTrue(f.platform.deleted.contains(platform));
        assertEquals(0, f.repository.records().size());
    }

    @Test public void comingBackToTheAppKeepsWhatARevertHolds() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        f.target().place(configured(), null);
        int platform = f.platform.lastConfigureId;
        f.configureResult(platform, Activity.RESULT_OK);
        f.journal.revertAsStep();

        f.widgets.onStop();
        f.widgets.onStart();

        assertFalse(f.platform.deleted.contains(platform));
        assertTrue(f.journal.undo());
        assertNotNull("Undo still brings it back", f.repository.get(platform));
    }

    /** A page added in the visit, a widget put on it, another page: Revert takes all three, Undo each. */
    @Test public void revertTakesAnAddedPageWithTheWidgetPutOnIt() {
        Fixture f = new Fixture();
        int home = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.addPage("Work");
        f.controller.setCurrentPage(1);
        int onWork = ThingIds.widgetId(f.target().place(builtin(), null), 0);
        assertEquals(1, f.repository.get(onWork).page);
        f.addPage("Play");
        assertEquals("[null, Work, Play]", f.pageNames());

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());
        assertEquals("[null]", f.pageNames());
        assertEquals(1, f.repository.records().size());
        assertEquals(0, f.journal.changes());

        assertTrue(f.journal.undo());
        assertEquals("one Undo brings the pages back as they were named", "[null, Work, Play]", f.pageNames());
        assertEquals(1, f.repository.get(onWork).page);
        assertEquals(3, f.journal.changes());

        while (f.journal.canUndo()) assertTrue(f.journal.undo());
        assertEquals("no blank page is left over", "[null]", f.pageNames());
        assertEquals(1, f.repository.records().size());
        assertNotNull(f.repository.get(home));
    }

    /** The first widget change comes after the pages were swapped: Revert still finds each widget's own page. */
    @Test public void revertPutsWidgetsOnTheirOwnPagesAfterAPageMoved() {
        Fixture f = new Fixture();
        int one = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addPage() >= 0);
        int two = f.putBuiltin(new WidgetCellRect(1, 1, 3, 3), 1);
        f.names.put(f.repository.pageIdAt(1), "Two");
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        assertTrue(f.repository.movePage(0, 1));
        f.pages.movedHomePage(0, 1);
        assertEquals("[Two, null]", f.pageNames());
        assertNotNull(f.target().place(builtin(), null));

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertEquals("[null, Two]", f.pageNames());
        assertEquals(0, f.repository.get(one).page);
        assertEquals(1, f.repository.get(two).page);
        assertEquals(2, f.repository.records().size());
        assertTrue(f.journal.undo());
        assertEquals("[Two, null]", f.pageNames());
        assertEquals(1, f.repository.get(one).page);
        assertEquals(0, f.repository.get(two).page);
        assertEquals(3, f.repository.records().size());
    }

    /** A page removed before the first widget change comes back whole, and the others keep their widgets. */
    @Test public void revertPutsARemovedPageBackBesideTheOneAWidgetWasAddedTo() {
        for (int removed = 0; removed < 2; removed++) {
            for (boolean leaving : new boolean[] {false, true}) {
                String at = "page " + removed + (leaving ? ", leaving" : ", Revert");
                Fixture f = new Fixture();
                int one = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
                assertTrue(f.repository.addPage() >= 0);
                int two = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
                f.names.put(f.repository.pageIdAt(0), "One");
                f.names.put(f.repository.pageIdAt(1), "Two");
                f.renderAndLayout();
                f.open();
                f.pages.attach(f.journal);
                f.removePage(removed);
                assertNotNull(f.target().place(builtin(), null));

                assertEquals(at, EditJournal.RevertResult.DONE,
                    leaving ? f.journal.revert() : f.journal.revertAsStep());

                assertEquals(at, "[One, Two]", f.pageNames());
                assertEquals(at, 0, f.repository.get(one).page);
                assertEquals(at, 1, f.repository.get(two).page);
                assertEquals(at, 2, f.repository.records().size());
                if (leaving) continue;
                assertTrue(f.journal.undo());
                assertEquals(at, removed == 0 ? "[Two]" : "[One]", f.pageNames());
                assertEquals(at, 2, f.repository.records().size());
            }
        }
    }

    /** The widget added since took the key the removed page's own widget had. */
    @Test public void aPagePutBackKeepsItsWidgetWhenItsKeyWasTakenSince() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addPage() >= 0);
        int kept = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        java.util.List<LauncherWidgetRecord> records = f.controller.recordsOfPage(f.repository.pageIdAt(1));
        assertTrue(f.controller.removePage(f.repository.pageIdAt(1)));
        int since = f.repository.allocateBuiltinId();
        assertEquals("the key is free again", kept, since);
        assertTrue(f.repository.putRecord(LauncherWidgetRecord.builtin(since, "weather",
            new WidgetCellRect(0, 3, 2, 4), 0, null)));
        assertTrue(f.repository.addPage() >= 0);

        assertTrue(f.controller.putBackOnPage(f.repository.pageIdAt(1), records));

        assertEquals(3, f.repository.records().size());
        assertEquals("weather", f.repository.get(since).builtinKind);
        assertEquals(records.get(0).builtinKind, f.repository.recordsOnPage(1).get(0).builtinKind);
    }

    @Test public void revertKeepsAnEmptyLastPageTheVisitHadRemoved() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addFreshPage() >= 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.removePage(1);
        assertNotNull(f.target().place(builtin(), null));

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertEquals(2, f.repository.pageCount());
        assertEquals(1, f.repository.records().size());
    }

    /** The last page came to the front, then the widget of another moved onto it and that page went. */
    @Test public void revertPutsAPageItsWidgetLeftBackBetweenItsNeighbours() {
        Fixture f = new Fixture();
        int[] ids = new int[3];
        for (int page = 0; page < 3; page++) {
            if (page > 0) assertTrue(f.repository.addPage() >= 0);
            ids[page] = f.putBuiltin(new WidgetCellRect(page, page, page + 1, page + 1), page);
        }
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        assertTrue(f.repository.movePage(2, 0));
        f.pages.movedHomePage(2, 0);
        f.controller.setCurrentPage(1);
        assertNotNull(f.target().place(builtin(), null));
        LauncherWidgetRecord carried = f.repository.get(ids[1]);
        assertTrue(f.repository.putRecord(carried.withPage(0)));
        f.repository.trimEmptyPageIds();
        assertEquals("the page its widget left has gone", 2, f.repository.pageCount());

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        for (int page = 0; page < 3; page++) assertEquals(page, f.repository.get(ids[page]).page);
        assertEquals(3, f.repository.pageCount());
        assertEquals(3, f.repository.records().size());
    }

    @Test public void leavingWithoutKeepingTakesAnAddedPageWithTheWidgetPutOnIt() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.addPage("Work");
        f.controller.setCurrentPage(1);
        assertNotNull(f.target().place(builtin(), null));
        f.addPage("Play");

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revert());

        assertEquals("[null]", f.pageNames());
        assertEquals(1, f.repository.records().size());
    }

    @Test public void pageWriteFailureKeepsUndoAndRevertHistory() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        String placed = f.target().place(builtin(), null);
        assertNotNull(placed);
        int added = ThingIds.widgetId(placed, 0);
        assertEquals(1, f.pane.widgetEditChanges());

        f.memory.fail = true;
        assertFalse("a refused write is not reported as an Undo", f.controller.undoEditSession());
        assertEquals("the step stays", 1, f.pane.widgetEditChanges());
        assertNotNull(f.repository.get(added));
        f.controller.revertEditSession();
        assertEquals("Revert keeps it too", 1, f.pane.widgetEditChanges());
        assertFalse("the journal's Undo says it did nothing", f.journal.undo());
        assertEquals(1, f.journal.size());

        f.memory.fail = false;
        assertTrue(f.journal.undo());
        assertNull(f.repository.get(added));
        assertEquals(0, f.pane.widgetEditChanges());
    }

    @Test public void replacementCleanupSurvivesRestart() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        assertEquals(ThingIds.HOME, f.target().place(configured(), null));
        int platformId = f.platform.lastConfigureId;
        f.configureResult(platformId, Activity.RESULT_OK);
        assertNotNull(f.repository.get(platformId));

        // The replacement lands, but Android refuses the old ID back (or the process dies first).
        f.platform.deleteFailure = new RuntimeException("host died");
        assertNotNull(f.target().place(builtin(), ThingIds.widget(platformId)));
        assertNull(f.repository.get(platformId));
        assertTrue("the ID to give back is on disk", f.repository.releasing().contains(platformId));

        // The next start: reconciliation gives the ID back instead of putting the old widget back.
        f.platform.deleteFailure = null;
        LauncherWidgetRepository restarted = new LauncherWidgetRepository(f.memory);
        LauncherWidgetHostController host = new LauncherWidgetHostController(f.activity, restarted, f.platform);
        host.reconcileProviders();
        assertNull("the replaced widget does not come back", restarted.get(platformId));
        assertEquals(1, restarted.records().size());
        assertTrue("deletion was retried", java.util.Collections.frequency(f.platform.deleted, platformId) >= 2);
        assertFalse("and Android has the ID back", f.platform.info.containsKey(platformId));
        assertTrue(restarted.releasing().isEmpty());
    }

    @Test public void refusedPlatformUndoKeepsLayoutAndStep() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        assertEquals(ThingIds.HOME, f.target().place(configured(), ThingIds.widget(old)));
        int fresh = f.platform.lastConfigureId;
        f.configureResult(fresh, Activity.RESULT_OK);
        assertNull(f.repository.get(old));
        assertEquals(1, f.journal.size());

        // Every save that would put the built-in back is refused.
        f.memory.refuse = value -> holds(value, old);
        assertFalse(f.journal.undo());
        assertNotNull("the replacement stays", f.repository.get(fresh));
        assertFalse("and keeps its ID", f.platform.deleted.contains(fresh));
        assertEquals("the step stays", 1, f.journal.size());

        f.memory.refuse = null;
        assertTrue(f.journal.undo());
        assertNotNull(f.repository.get(old));
        assertNull(f.repository.get(fresh));
        assertTrue(f.platform.deleted.contains(fresh));
        assertTrue(f.repository.releasing().isEmpty());
    }

    @Test public void configureAcrossRebuildRecordsOneUndo() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        assertEquals(ThingIds.HOME, f.target().place(configured(), ThingIds.widget(old)));
        int fresh = f.platform.lastConfigureId;

        // The window is rebuilt while Android's configuration screen is up.
        f.controller.thingProvider().park();
        f.controller.thingProvider().attach(null);
        WidgetPaneController rebuilt = f.newController();
        EditJournal journal = new EditJournal();
        rebuilt.thingProvider().attach(journal);

        f.configureResult(fresh, Activity.RESULT_OK);
        assertNotNull(f.repository.get(fresh));
        assertEquals("one add, one step", 1, journal.size());
        assertTrue(journal.undo());
        assertNull(f.repository.get(fresh));
        assertNotNull("Undo puts the built-in back", f.repository.get(old));
        assertEquals(new WidgetCellRect(0, 0, 2, 2), f.repository.get(old).cell);
    }

    /** A page added or removed and taken back leaves no step, and the widgets' history still knows it. */
    @Test public void revertAfterARebuildKeepsThePagesTheVisitOpenedOn() {
        for (boolean adding : new boolean[] {true, false}) {
            String at = adding ? "added" : "removed";
            Fixture f = new Fixture();
            int one = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
            assertTrue(f.repository.addPage() >= 0);
            int two = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
            f.names.put(f.repository.pageIdAt(0), "One");
            f.names.put(f.repository.pageIdAt(1), "Two");
            f.renderAndLayout();
            f.open();
            f.pages.attach(f.journal);
            if (adding) f.addPage("New");
            else f.removePage(0);
            assertNotNull(f.target().place(builtin(), null));
            assertTrue(f.journal.undo());
            assertTrue(f.journal.undo());
            assertEquals(at, "[One, Two]", f.pageNames());

            String saved = f.journal.save();
            f.controller.thingProvider().park();
            f.pages.park();
            f.controller.thingProvider().attach(null);
            f.pages.attach(null);
            WidgetPaneController rebuilt = f.newController();
            f.layout(rebuilt);
            EditJournal journal = new EditJournal();
            journal.restore(saved);
            rebuilt.thingProvider().attach(journal);
            f.pages.attach(journal);
            assertNotNull(((AddTarget) rebuilt.thingProvider()).place(builtin(), null));

            assertEquals(at, EditJournal.RevertResult.DONE, journal.revertAsStep());

            assertEquals(at, "[One, Two]", f.pageNames());
            assertEquals(at, 0, f.repository.get(one).page);
            assertEquals(at, 1, f.repository.get(two).page);
            assertEquals(at, 2, f.repository.records().size());
        }
    }

    @Test public void rebuiltPendingAddExpiresWithoutActivityResult() throws Exception {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        assertEquals(ThingIds.HOME, f.target().place(configured(), ThingIds.widget(old)));
        int fresh = f.platform.lastConfigureId;

        f.controller.thingProvider().park();
        f.controller.thingProvider().attach(null);
        WidgetPaneController rebuilt = f.newController();
        EditJournal journal = new EditJournal();
        rebuilt.thingProvider().attach(journal);
        assertTrue("it waits on Android", awaiting(rebuilt));

        // Android never answers: the reservation outlives its age and reconciliation ends it.
        java.lang.reflect.Field started = WidgetAddTransaction.class.getDeclaredField("startedAtMillis");
        started.setAccessible(true);
        started.setLong(f.repository.pending(), System.currentTimeMillis()
            - WidgetProviderReconcilePolicy.PENDING_MAX_AGE_MS - 1000L);
        f.widgets.reconcileProviders();
        assertNull(f.repository.pending());
        assertFalse("the wait is over", awaiting(rebuilt));
        assertNotNull("the original stays", f.repository.get(old));
        assertNull(f.repository.get(fresh));
        assertEquals("and there is no step", 0, journal.size());
    }

    private static boolean awaiting(@NonNull WidgetPaneController pane) throws Exception {
        java.lang.reflect.Field field = WidgetPaneController.class.getDeclaredField("awaitingExternal");
        field.setAccessible(true);
        return field.getBoolean(pane);
    }

    @Test public void failedCommitDoesNotResumeAsReplacement() {
        Fixture f = new Fixture();
        int old = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        assertEquals(ThingIds.HOME, f.target().place(configured(), ThingIds.widget(old)));
        int fresh = f.platform.lastConfigureId;

        // The COMMITTING stage is written, the final save is refused, and Android keeps the ID.
        f.memory.failAfter = 1;
        f.platform.deleteFailure = new RuntimeException("host died");
        f.configureResult(fresh, Activity.RESULT_OK);
        assertNotNull(f.repository.get(old));
        assertNull(f.repository.get(fresh));

        f.platform.deleteFailure = null;
        LauncherWidgetRepository restarted = new LauncherWidgetRepository(f.memory);
        LauncherWidgetHostController host = new LauncherWidgetHostController(f.activity, restarted, f.platform);
        host.reconcileProviders();
        assertNotNull("the original stays", restarted.get(old));
        assertNull("the rejected allocation is not committed", restarted.get(fresh));
        assertNull(restarted.pending());
        assertFalse("and is given back", f.platform.info.containsKey(fresh));
        assertTrue(restarted.releasing().isEmpty());
    }

    /** Whether the wall {@code payload} stores holds record {@code id}. */
    private static boolean holds(@NonNull String payload, int id) {
        WidgetTestFixtures.Memory copy = new WidgetTestFixtures.Memory();
        copy.value = payload;
        copy.fail = true;
        return new LauncherWidgetRepository(copy).get(id) != null;
    }

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final WidgetTestFixtures.Memory memory = new WidgetTestFixtures.Memory();
        final LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        final WidgetTestFixtures.Platform platform;
        final LauncherWidgetHostController widgets;
        WidgetPaneView pane;
        final WidgetPaneController controller;
        final EditJournal journal = new EditJournal();
        /** Home's pages by wall id, for the ones with a name. */
        final java.util.Map<Integer, String> names = new java.util.HashMap<>();
        final PagesJournal pages = new PagesJournal(new HomePages());

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            platform = new WidgetTestFixtures.Platform(activity);
            platform.directBind = true;
            platform.directlyBoundInfo = WidgetTestFixtures.info(true);
            widgets = new LauncherWidgetHostController(activity, repository, platform);
            controller = newController();
        }

        /** A pane and controller for the window, as a rebuilt activity makes them over the same host. */
        WidgetPaneController newController() {
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            return new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public PagesJournal visitPages() { return pages; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public void onWidgetEditSessionChanged(boolean editing) { }
                @Override public void confirmWidgetRemoval(int appWidgetId, @NonNull Runnable remove) {
                    remove.run();
                }
            });
        }

        void addPage(String name) {
            int at = repository.addFreshPage();
            names.put(repository.pageIdAt(at), name);
            pages.addedHomePage(at);
        }

        void removePage(int index) {
            int id = repository.pageIdAt(index);
            HomePages home = new HomePages();
            Object kept = home.keepHomePage(index);
            assertTrue(home.removeHomePage(index));
            pages.removedHomePage(id, index, kept);
        }

        String pageNames() {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (int id : repository.pageIds()) out.add(names.get(id));
            return out.toString();
        }

        /** Home's pages as the launcher gives them to the pages' history; it has no Workspace. */
        private final class HomePages implements PagesJournal.Ops {
            @Override public int homePageCount() { return repository.pageCount(); }
            @Override public int homePageId(int index) { return repository.pageIdAt(index); }
            @Override public int homePageIndex(int id) { return repository.indexOfPage(id); }
            @Override public boolean moveHomePage(int from, int to) { return repository.movePage(from, to); }
            @Override public int addHomePage(int at) {
                int index = repository.addFreshPage();
                if (at < index) repository.movePage(index, at);
                return Math.min(at, index);
            }
            @Override public boolean removeEmptyHomePage(int index) {
                return repository.recordsOnPage(index).isEmpty() && removeHomePage(index);
            }
            @Override public boolean removeHomePage(int index) {
                return controller.removePage(repository.pageIdAt(index));
            }
            @Override public Object keepHomePage(int index) {
                int id = repository.pageIdAt(index);
                return new Object[] {names.get(id), controller.recordsOfPage(id)};
            }
            @Override public int putBackHomePage(@NonNull Object kept, int at) {
                int id = repository.pageIdAt(addHomePage(at));
                names.put(id, (String) ((Object[]) kept)[0]);
                @SuppressWarnings("unchecked") java.util.List<LauncherWidgetRecord> records =
                    (java.util.List<LauncherWidgetRecord>) ((Object[]) kept)[1];
                return controller.putBackOnPage(id, records) ? id : -1;
            }
            @Override public int workspaceCount() { return 0; }
            @Override public long workspaceKey(int number) { return 0; }
            @Override public int workspaceNumber(long key) { return 0; }
            @Override public boolean moveWorkspace(int from, int to) { return false; }
            @Override public int addWorkspace() { return 0; }
            @Override public long freshPane(int number) { return 0; }
            @Override public long newestPaneId() { return 0; }
            @Override public boolean removeFreshWorkspace(int number, long paneId) { return false; }
        }

        @NonNull AddTarget target() {
            return (AddTarget) controller.thingProvider();
        }

        void open() {
            controller.thingProvider().attach(journal);
        }

        int putBuiltin(WidgetCellRect cell, int page) {
            int id = repository.allocateBuiltinId();
            assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(id, "clock", cell, page, new Bundle())));
            return id;
        }

        void configureResult(int appWidgetId, int resultCode) {
            Intent data = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            assertTrue(widgets.handleActivityResult(LauncherWidgetHostController.REQUEST_CONFIGURE_APPWIDGET,
                resultCode, data));
        }

        void renderAndLayout() {
            layout(controller);
        }

        void layout(@NonNull WidgetPaneController drawing) {
            drawing.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            pane.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
            pane.layout(0, 0, 600, 800);
        }
    }
}
