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
        int since = kept;
        assertTrue(f.repository.putRecord(LauncherWidgetRecord.builtin(since, "weather",
            new WidgetCellRect(0, 3, 2, 4), 0, null)));
        assertTrue(f.repository.addPage() >= 0);

        assertTrue(f.controller.putBackOnPage(f.repository.pageIdAt(1), records));

        assertEquals(3, f.repository.records().size());
        assertEquals("weather", f.repository.get(since).builtinKind);
        assertEquals(records.get(0).builtinKind, f.repository.recordsOnPage(1).get(0).builtinKind);
    }

    /** The page went after its widget was in the opening layout, and the next one added is not that widget. */
    @Test public void revertTellsAWidgetAddedSinceFromOneThatWentWithItsPage() {
        for (boolean leaving : new boolean[] {false, true}) {
            String at = leaving ? "leaving" : "Revert";
            Fixture f = new Fixture();
            int one = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
            assertTrue(f.repository.addPage() >= 0);
            int two = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
            f.names.put(f.repository.pageIdAt(0), "One");
            f.names.put(f.repository.pageIdAt(1), "Two");
            f.renderAndLayout();
            f.open();
            f.pages.attach(f.journal);
            f.controller.setCurrentPage(0);
            assertNotNull(f.target().place(builtin(), null));
            assertTrue(f.journal.undo());
            f.removePage(1);
            assertNotNull(f.target().place(builtin(), null));

            assertEquals(at, EditJournal.RevertResult.DONE,
                leaving ? f.journal.revert() : f.journal.revertAsStep());

            assertEquals(at, "[One, Two]", f.pageNames());
            assertEquals(at, 2, f.repository.records().size());
            assertEquals(at, 0, f.repository.get(one).page);
            assertEquals(at, 1, f.repository.get(two).page);
        }
    }

    /** A page with an app's widget on it goes for good; the one after it keeps its name. */
    @Test public void revertLeavesAPageThatWentForGoodOutAndTheOthersTheirNames() {
        Fixture f = new Fixture();
        int[] ids = new int[3];
        String[] names = {"One", "Two", "Three"};
        for (int page = 0; page < 3; page++) {
            if (page > 0) assertTrue(f.repository.addPage() >= 0);
            ids[page] = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), page);
            f.names.put(f.repository.pageIdAt(page), names[page]);
        }
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        assertTrue(f.controller.removePage(f.repository.pageIdAt(1)));
        f.controller.setCurrentPage(0);
        assertNotNull(f.target().place(builtin(), null));

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertEquals("[One, Three]", f.pageNames());
        assertEquals(1, f.repository.get(ids[2]).page);
    }

    /**
     * Pages added, removed and moved, widgets added and carried between them, Undo, Revert and a
     * rebuilt window, in any order: Undo is Home before the step, on past a Revert too, and Revert
     * and leaving are Home as it opened.
     */
    @Test public void anyMixOfChangesGoesBackToHomeAsItWas() throws Exception {
        for (int seed = 0; seed < 60; seed++) new Mix(seed).run();
    }

    private static final class Mix {
        final int seed;
        final java.util.Random random;
        final Fixture f = new Fixture();
        final StringBuilder told = new StringBuilder();
        /**
         * The pages that went with their last widget, and the added ones Undo took back that stayed,
         * Home having no other: no step knows them, so one that comes back has no name.
         */
        final java.util.Set<String> lost = new java.util.HashSet<>();
        /** Those of them that went with their last widget and have not stood since. */
        final java.util.Set<String> went = new java.util.HashSet<>();
        /**
         * Home before each step Undo has, a Revert being one, by its entry in the journal. A Revert
         * lets go of steps that cancel out: Home before those made after one is not told then.
         */
        final java.util.Map<Object, java.util.List<String[]>> before = new java.util.IdentityHashMap<>();
        /** The page each removal took, as Home told it: the step puts it back whole. */
        final java.util.Map<Object, String[]> took = new java.util.IdentityHashMap<>();
        /** The steps that are Reverts. */
        final java.util.Set<Object> reverts = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        java.util.List<String[]> opened;
        /** Home opened with nothing on it: an added page takes the blank one's place, and its step is spent. */
        boolean bare;
        /** What went for good: binned, or with a page that cannot come back. */
        final java.util.Set<Integer> gone = new java.util.HashSet<>();
        /** The pages that held only that. */
        final java.util.Set<String> spent = new java.util.HashSet<>();
        int named;

        Mix(int seed) {
            this.seed = seed;
            random = new java.util.Random(seed);
        }

        void run() throws Exception {
            int pages = 1 + seed % 4;
            for (int page = 0; page < pages; page++) {
                int items = random.nextInt(3);
                if (page > 0) assertTrue((items == 0 ? f.repository.addFreshPage() : f.repository.addPage()) >= 0);
                else if (pages > 1) items = Math.max(1, items);
                for (int i = 0; i < items; i++) f.putBuiltin(new WidgetCellRect(0, 2 * i, 2, 2 * i + 2), page);
                f.names.put(f.repository.pageIdAt(page), "P" + page);
            }
            f.renderAndLayout();
            f.open();
            f.pages.attach(f.journal);
            opened = home();
            bare = opened.size() == 1 && opened.get(0)[1].equals("[]");
            told.append(text(opened));
            int count = 1 + random.nextInt(12);
            for (int i = 0; i < count; i++) change();
            java.util.List<String[]> changed = home();

            tell("Revert");
            java.util.List<Object> steps = steps();
            EditJournal.RevertResult result = f.journal.revertAsStep();
            same(opened);
            reverted(steps, changed);
            if (result != EditJournal.RevertResult.NOTHING) {
                assertEquals(told.toString(), EditJournal.RevertResult.DONE, result);
                assertEquals(told.toString(), 0, f.journal.changes());
                if (!text(changed).equals(text(home()))) {
                    tell("Undo of it");
                    assertTrue(told.toString(), f.journal.undo());
                    same(changed);
                    // Half of them go on to the first step; the others leave with their changes standing.
                    while (seed % 2 == 0 && f.journal.canUndo()) {
                        undo();
                        f.renderAndLayout();
                    }
                }
            }
            tell("leaving");
            assertTrue(told.toString(), f.journal.revert() != EditJournal.RevertResult.REFUSED);
            same(opened);
        }

        void undo() throws Exception {
            tell("Undo");
            java.util.List<Object> steps = steps();
            assertTrue(told.toString(), f.journal.undo());
            Object undone = steps.get(steps.size() - 1);
            // What was binned while a Revert had its page back comes again with that page's own step.
            if (reverts.contains(undone)) {
                for (Object step : steps()) {
                    String[] page = took.get(step);
                    if (page == null) continue;
                    gone.removeAll(widgets(page));
                    spent.remove(page[0]);
                    lost.remove(page[0]);
                }
            }
            java.util.List<String[]> was = before.get(undone);
            if (was != null) same(was);
        }

        /** The rebuilt window's journal has entries of its own, in the same order. */
        void rebuild() throws Exception {
            java.util.List<Object> steps = steps();
            f.rebuild();
            java.util.List<Object> now = steps();
            assertEquals(told.toString(), steps.size(), now.size());
            for (int i = 0; i < now.size(); i++) {
                if (before.containsKey(steps.get(i))) before.put(now.get(i), before.get(steps.get(i)));
                if (took.containsKey(steps.get(i))) took.put(now.get(i), took.get(steps.get(i)));
                if (reverts.contains(steps.get(i))) reverts.add(now.get(i));
            }
        }

        static java.util.List<Integer> widgets(String[] page) {
            java.util.List<Integer> ids = new java.util.ArrayList<>();
            for (String widget : page[1].substring(1, page[1].length() - 1).split(", ")) {
                if (!widget.isEmpty()) ids.add(Integer.parseInt(widget.split("@")[0]));
            }
            return ids;
        }

        /** The journal's entries, the oldest first. */
        java.util.List<Object> steps() throws Exception {
            f.journal.size();
            java.lang.reflect.Field entries = EditJournal.class.getDeclaredField("mEntries");
            entries.setAccessible(true);
            return new java.util.ArrayList<>((java.util.List<?>) entries.get(f.journal));
        }

        /** A Revert came on top of {@code steps}, with Home as {@code was}. */
        void reverted(java.util.List<Object> steps, java.util.List<String[]> was) throws Exception {
            java.util.List<Object> now = steps();
            boolean kept = now.containsAll(steps);
            boolean told = true;
            for (Object step : steps) {
                told &= now.contains(step);
                if (!told) before.remove(step);
                // A page that went with its last widget comes back only with the widgets' steps, let go here.
                else if (!kept && before.containsKey(step)) {
                    java.util.List<String[]> home = new java.util.ArrayList<>(before.get(step));
                    home.removeIf(page -> page[1].equals("[]") && went.contains(page[0]));
                    before.put(step, home);
                }
            }
            for (Object step : now) {
                if (steps.contains(step)) continue;
                reverts.add(step);
                if (step == now.get(now.size() - 1)) before.put(step, was);
            }
        }

        void change() throws Exception {
            java.util.List<String[]> was = home();
            java.util.List<Integer> ids = f.repository.pageIds();
            int pages = ids.size();
            int at = random.nextInt(pages);
            boolean widgetsMoved = false;
            String[] taken = null;
            switch (random.nextInt(12)) {
                case 11:
                    tell("carry an app to a new page");
                    f.carryAppToANewPage();
                    f.names.put(f.repository.pageIdAt(f.repository.pageCount() - 1), "S" + named);
                    lost.add("S" + named++);
                    widgetsMoved = true;
                    break;
                case 0:
                    tell("add page N" + named);
                    f.addPage("N" + named++);
                    break;
                case 1:
                    if (pages < 2) return;
                    tell("remove page " + at);
                    taken = was.get(at);
                    f.removePage(at);
                    break;
                case 2: {
                    int to = random.nextInt(pages);
                    if (to == at) return;
                    tell("move page " + at + " to " + to);
                    assertTrue(f.repository.movePage(at, to));
                    f.pages.movedHomePage(at, to);
                    break;
                }
                case 3:
                case 4:
                    tell("add a widget on " + at);
                    f.controller.setCurrentPage(at);
                    if (f.target().place(builtin(), null) == null) return;
                    widgetsMoved = true;
                    break;
                case 5:
                case 6:
                    // The last place is past the last page, on one made for it.
                    if (!carry(random.nextInt(pages + 1))) return;
                    widgetsMoved = true;
                    break;
                case 7: {
                    if (!f.journal.canUndo()) return;
                    if (f.journal.changes() > 0 && random.nextInt(4) == 0) {
                        tell("Revert");
                        java.util.List<Object> steps = steps();
                        assertEquals(told.toString(), EditJournal.RevertResult.DONE, f.journal.revertAsStep());
                        same(opened);
                        reverted(steps, was);
                    } else {
                        undo();
                    }
                    f.renderAndLayout();
                    return;
                }
                case 8: {
                    java.util.List<LauncherWidgetRecord> all = f.repository.records();
                    if (all.isEmpty()) return;
                    int id = all.get(random.nextInt(all.size())).appWidgetId;
                    tell("bin " + id);
                    gone.add(id);
                    f.widgets.removeWidget(id);
                    went(ids);
                    f.renderAndLayout();
                    return;
                }
                case 9: {
                    java.util.List<LauncherWidgetRecord> there = f.repository.recordsOnPage(at);
                    if (pages < 2 || there.isEmpty()) return;
                    tell("remove page " + at + " for good");
                    for (LauncherWidgetRecord record : there) gone.add(record.appWidgetId);
                    lost.add(String.valueOf(f.names.get(ids.get(at))));
                    assertTrue(told.toString(), f.controller.removePage(ids.get(at)));
                    f.renderAndLayout();
                    return;
                }
                default:
                    if (f.journal.changes() == 0) return;
                    tell("rebuild");
                    rebuild();
                    same(was);
                    return;
            }
            if (widgetsMoved) went(ids);
            told.append(" -> ").append(text(home()));
            java.util.List<Object> steps = steps();
            before.put(steps.get(steps.size() - 1), was);
            if (taken != null) took.put(steps.get(steps.size() - 1), taken);
            // Drawing trims a page left blank.
            java.util.List<Integer> drawn = f.repository.pageIds();
            f.renderAndLayout();
            went(drawn);
        }

        /** One widget to page {@code to}, as a drag leaves it: a step, and an emptied page gone. */
        boolean carry(int to) throws Exception {
            java.util.List<LauncherWidgetRecord> all = f.repository.records();
            if (all.isEmpty()) return false;
            LauncherWidgetRecord widget = all.get(random.nextInt(all.size()));
            if (to == widget.page) return false;
            WidgetCellRect cell = null;
            for (int row = 0; row < 2 && cell == null; row++) {
                WidgetCellRect free = new WidgetCellRect(2, 2 * row, 4, 2 * row + 2);
                boolean taken = false;
                for (LauncherWidgetRecord there : all) taken |= there.page == to && there.cell.right > 2 && there.cell.top < free.bottom
                        && there.cell.bottom > free.top;
                if (!taken) cell = free;
            }
            if (cell == null) return false;
            tell("carry " + widget.appWidgetId + " to " + to);
            assertEquals(told.toString(), true, call("selectForThing", widget.appWidgetId));
            call("markGesture");
            if (to == f.repository.pageCount()) {
                assertTrue(f.repository.addPage() >= 0);
                f.names.put(f.repository.pageIdAt(to), "S" + named);
                lost.add("S" + named++);
            }
            assertTrue(told.toString(), f.repository.putRecord(
                f.repository.get(widget.appWidgetId).withPage(to).withCell(cell)));
            call("trimPages");
            call("settleGesture");
            return true;
        }

        Object call(String name, int... id) throws Exception {
            java.lang.reflect.Method method = id.length == 0
                ? WidgetPaneController.class.getDeclaredMethod(name)
                : WidgetPaneController.class.getDeclaredMethod(name, int.class);
            method.setAccessible(true);
            return id.length == 0 ? method.invoke(f.controller) : method.invoke(f.controller, id[0]);
        }

        /** Those of {@code pages} that stand no more went with their last widget. */
        void went(java.util.List<Integer> pages) {
            for (int id : pages) {
                if (f.repository.indexOfPage(id) >= 0) continue;
                lost.add(String.valueOf(f.names.get(id)));
                went.add(String.valueOf(f.names.get(id)));
            }
        }

        void tell(String what) {
            for (String[] page : home()) went.remove(String.valueOf(page[0]));
            told.append("\n").append(what);
        }

        /** Each page: its name, then its widgets where they stand. */
        java.util.List<String[]> home() {
            java.util.List<String[]> home = new java.util.ArrayList<>();
            for (int page = 0; page < f.repository.pageCount(); page++) {
                java.util.TreeSet<String> widgets = new java.util.TreeSet<>();
                for (LauncherWidgetRecord record : f.repository.recordsOnPage(page)) {
                    widgets.add(record.appWidgetId + "@" + record.cell.left + "," + record.cell.top);
                }
                home.add(new String[] {f.names.get(f.repository.pageIdAt(page)), widgets.toString()});
            }
            return home;
        }

        static String text(java.util.List<String[]> home) {
            StringBuilder text = new StringBuilder();
            for (String[] page : home) text.append(page[0]).append(page[1]).append(' ');
            return text.toString();
        }

        /** {@code home} without what has gone for good, and without the pages that held only that. */
        java.util.List<String[]> left(java.util.List<String[]> home) {
            java.util.List<String[]> left = new java.util.ArrayList<>();
            for (String[] page : home) {
                java.util.List<String> widgets = new java.util.ArrayList<>();
                for (String widget : page[1].substring(1, page[1].length() - 1).split(", ")) {
                    if (!widget.isEmpty() && !gone.contains(Integer.parseInt(widget.split("@")[0]))) widgets.add(widget);
                }
                if (page[1].equals("[]") || !widgets.isEmpty()) left.add(new String[] {page[0], widgets.toString()});
                else spent.add(page[0]);
            }
            return left;
        }

        void same(java.util.List<String[]> was) {
            java.util.List<String[]> wanted = left(was);
            java.util.List<String[]> is = home();
            // Where the last widget went for good Home kept a blank page, which the next change trims.
            // One the store takes for the user's own would stay for ever, and is a fault, unless the
            // user did add it and its own step has still to take it away.
            for (int page = is.size() - 1; page >= 0 && !gone.isEmpty() && is.size() > wanted.size(); page--) {
                String name = is.get(page)[0];
                boolean added = f.pages.takesBack(f.repository.pageIdAt(page))
                    && wanted.stream().noneMatch(there -> java.util.Objects.equals(there[0], name));
                if (is.get(page)[1].equals("[]") && (added || !f.repository.freshPages().contains(page))) is.remove(page);
            }
            if (is.size() == 1 && is.get(0)[1].equals("[]")
                && wanted.stream().noneMatch(page -> java.util.Objects.equals(page[0], is.get(0)[0]))) {
                lost.add(String.valueOf(is.get(0)[0]));
            }
            // Home always has a page: with nothing left to stand on one, any blank page will do.
            if (is.size() == 1 && wanted.size() < 2
                && java.util.stream.Stream.concat(is.stream(), wanted.stream())
                    .allMatch(page -> page[1].equals("[]"))) return;
            for (int page = 0; page < Math.min(is.size(), wanted.size()); page++) {
                String name = String.valueOf(wanted.get(page)[0]);
                if (is.get(page)[0] == null && (lost.contains(name) || spent.contains(name)
                        || (bare && name.startsWith("N")))) {
                    is.get(page)[0] = wanted.get(page)[0];
                }
            }
            assertEquals("mix " + seed + ": " + told, text(wanted), text(is));
        }
    }

    /**
     * The page left was blank, its widget binned for good, when Revert put the removed one back: once
     * Undo has gone past that Revert and brought the removed page again, no blank one is left beside it.
     */
    @Test public void undoPastARevertLeavesNoBlankPageWhereABinnedWidgetStood() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addPage() >= 0);
        int binned = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        assertNotNull(f.target().place(builtin(), null));
        int first = f.repository.pageIdAt(0);
        f.removePage(0);
        f.widgets.removeWidget(binned);
        f.renderAndLayout();

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());
        assertTrue("the Revert", f.journal.undo());
        assertTrue("the removal", f.journal.undo());

        assertEquals(1, f.repository.pageCount());
        assertEquals(f.pages.homePageNow(first), (int) f.repository.pageIdAt(0));
    }

    /** As above, with a widget step before the page went: the blank page is Home's only one again a part later. */
    @Test public void undoPastARevertLeavesNoBlankPageAfterAWidgetStepEither() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addPage() >= 0);
        int binned = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        assertTrue(f.repository.addFreshPage() >= 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        int first = f.repository.pageIdAt(0);
        f.controller.setCurrentPage(2);
        assertNotNull(f.target().place(builtin(), null));
        int placed = f.repository.recordsOnPage(2).get(0).appWidgetId;
        f.removePage(0);
        f.widgets.removeWidget(placed);
        f.widgets.removeWidget(binned);
        f.renderAndLayout();
        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertTrue("the Revert", f.journal.undo());
        assertTrue("the removal", f.journal.undo());
        f.renderAndLayout();

        assertEquals(1, f.repository.pageCount());
        assertEquals(f.pages.homePageNow(first), (int) f.repository.pageIdAt(0));
    }

    /** The added page was Home's only one once the Revert took it back, and is one of the user's own again. */
    @Test public void undoOfARevertLeavesAnAddedPageTheUsersOwn() {
        Fixture f = new Fixture();
        int binned = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        // With a widget step taken back the Revert asks the widgets too, who put Home's pages back as they opened.
        assertNotNull(f.target().place(builtin(), null));
        assertTrue(f.journal.undo());
        f.addPage("One");
        f.widgets.removeWidget(binned);
        f.renderAndLayout();
        f.addPage("Two");
        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertTrue(f.journal.undo());
        f.renderAndLayout();

        assertEquals("[One, Two]", f.pageNames());
    }

    /** The page an app was carried onto was made by the carry, and goes with the app. */
    @Test public void undoOfAnAppCarriedOntoANewPageTakesThePageToo() {
        Fixture f = new Fixture();
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();

        f.carryAppToANewPage();
        assertEquals(2, f.repository.pageCount());
        assertEquals(1, f.repository.recordsOnPage(1).size());

        assertTrue(f.journal.undo());
        f.renderAndLayout();
        assertEquals(1, f.repository.pageCount());
    }

    /** The page added after the Revert stayed when it was taken back, Home having no other; now it has. */
    @Test public void undoOfARevertTakesThePageThatStoodInSince() {
        Fixture f = new Fixture();
        int binned = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.addPage("Before");
        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());
        f.widgets.removeWidget(binned);
        f.renderAndLayout();
        f.addPage("Since");
        f.renderAndLayout();
        assertTrue("the page since", f.journal.undo());

        assertTrue("the Revert", f.journal.undo());
        f.renderAndLayout();

        assertEquals("[Before]", f.pageNames());
    }

    /** Taking the page's first widget off trims the blank page, and Home's last page would not go. */
    @Test public void aRemovedPageGoesThoughOnlyABlankOneIsLeft() {
        Fixture f = new Fixture();
        int blank = f.repository.pageIdAt(0);
        assertTrue(f.repository.addPage() >= 0);
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        f.putBuiltin(new WidgetCellRect(0, 2, 2, 4), 1);

        assertTrue(f.controller.removePage(f.repository.pageIdAt(1)));

        assertEquals(java.util.Collections.singletonList(blank), f.repository.pageIds());
        assertTrue("it is no page added by hand", f.repository.freshPages().isEmpty());
    }

    @Test public void aPageThatCouldNotGoBesideABlankOneSaysWhy() {
        Fixture f = new Fixture();
        assertTrue(f.repository.addPage() >= 0);
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        f.memory.fail = true;

        assertFalse(f.controller.removePage(f.repository.pageIdAt(1)));

        assertEquals(1, f.repository.records().size());
        android.widget.TextView notice = f.pane.findViewById(com.termux.R.id.widget_pane_notice);
        assertEquals(android.view.View.VISIBLE, notice.getVisibility());
        assertFalse(notice.getText().toString().isEmpty());
    }

    /** The first widget change came while the page was away; Undo brought it back, and its widget left it. */
    @Test public void revertPutsAWidgetBackOnAPageThatWasAwayAtTheFirstChange() {
        Fixture f = new Fixture();
        int one = f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 0);
        assertTrue(f.repository.addPage() >= 0);
        f.putBuiltin(new WidgetCellRect(0, 0, 2, 2), 1);
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.removePage(0);
        assertNotNull(f.target().place(builtin(), null));
        assertTrue(f.journal.undo());
        assertTrue(f.journal.undo());
        assertTrue(f.repository.putRecord(f.repository.get(one).withPage(1).withCell(new WidgetCellRect(2, 0, 4, 2))));
        f.repository.trimEmptyPageIds();
        assertNotNull(f.target().place(builtin(), null));

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());

        assertEquals(2, f.repository.pageCount());
        assertEquals(0, f.repository.get(one).page);
        assertEquals(new WidgetCellRect(0, 0, 2, 2), f.repository.get(one).cell);
    }

    /** The layout before the visit's first widget change is Revert's too; as Undo's step it brings no page back. */
    @Test public void undoOfTheFirstChangeLeavesThePagesAsTheyWere() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.addPage("New");
        f.renderAndLayout();
        assertEquals("the bare page has gone", "[New]", f.pageNames());
        assertNotNull(f.target().place(builtin(), null));

        assertTrue(f.journal.undo());

        assertEquals("[New]", f.pageNames());
        assertTrue("the last page there is stays, blank", f.journal.undo());
        assertEquals("[New]", f.pageNames());
        assertEquals(0, f.journal.changes());
    }

    @Test public void undoTakesAPageAddedToABareHomeAwayAgain() {
        Fixture f = new Fixture();
        f.renderAndLayout();
        f.open();
        f.pages.attach(f.journal);
        f.addPage("New");
        f.controller.setCurrentPage(1);
        assertNotNull(f.target().place(builtin(), null));
        assertEquals("the bare page has gone", "[New]", f.pageNames());

        assertEquals(EditJournal.RevertResult.DONE, f.journal.revertAsStep());
        assertEquals("[null]", f.pageNames());
        assertTrue(f.journal.undo());
        assertEquals("[New]", f.pageNames());
        assertTrue(f.journal.undo());
        assertTrue(f.journal.undo());
        assertEquals("[null]", f.pageNames());
        assertTrue(f.repository.records().isEmpty());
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

            f.rebuild();
            assertNotNull(f.target().place(builtin(), null));

            assertEquals(at, EditJournal.RevertResult.DONE, f.journal.revertAsStep());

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
        /** The wall, which hands out Home's page ids and never one twice. */
        final Wall wall = new Wall();
        LauncherWidgetRepository repository = new LauncherWidgetRepository(memory, wall);
        final WidgetTestFixtures.Platform platform;
        LauncherWidgetHostController widgets;
        WidgetPaneView pane;
        WidgetPaneController controller;
        EditJournal journal = new EditJournal();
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

        /** The window goes and comes back under edit mode, with everything read anew. */
        void rebuild() {
            String saved = journal.save();
            controller.thingProvider().park();
            pages.park();
            controller.thingProvider().attach(null);
            pages.attach(null);
            repository = new LauncherWidgetRepository(memory, wall);
            widgets = new LauncherWidgetHostController(activity, repository, platform);
            controller = newController();
            renderAndLayout();
            journal = new EditJournal();
            journal.restore(saved);
            open();
            pages.attach(journal);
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

        private static final class Wall implements LauncherWidgetRepository.HomePageOwner {
            private java.util.List<Integer> ids = new java.util.ArrayList<>(java.util.Collections.singletonList(1));
            private int next = 2;

            @NonNull @Override public java.util.List<Integer> homePageIds() {
                return new java.util.ArrayList<>(ids);
            }
            @NonNull @Override public java.util.List<Integer> addHomePages(int count) {
                java.util.List<Integer> added = new java.util.ArrayList<>();
                for (int i = 0; i < count; i++) added.add(next++);
                ids.addAll(added);
                return added;
            }
            @Override public void removeHomePages(@NonNull java.util.Collection<Integer> gone) {
                ids.removeAll(gone);
            }
            @Override public void reorderHomePages(@NonNull java.util.List<Integer> order) {
                ids = new java.util.ArrayList<>(order);
            }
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
            @Override public int homePageContents(int index) { return repository.recordsOnPage(index).size(); }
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

        /** An app from the Add sheet, turned past Home's last page and let go on the page that made. */
        void carryAppToANewPage() {
            com.termux.app.launcher.model.LauncherAppEntry app = new com.termux.app.launcher.model.LauncherAppEntry(
                new com.termux.app.launcher.model.AppRef("com.example.notes", ".Main"), "Notes",
                new android.graphics.drawable.ColorDrawable(0));
            AddItem item = new AddItem(AddItem.KIND_APP, "app:notes", app.label, app);
            controller.setCurrentPage(repository.pageCount() - 1);
            assertTrue(target().carryOver(item, 300, 400));
            assertTrue(controller.swipeDragPage(1));
            assertNotNull(target().dropAt(item, 300, 400));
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
