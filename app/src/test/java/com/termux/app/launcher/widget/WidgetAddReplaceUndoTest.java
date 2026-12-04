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

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final WidgetTestFixtures.Memory memory = new WidgetTestFixtures.Memory();
        final LauncherWidgetRepository repository = new LauncherWidgetRepository(memory);
        final WidgetTestFixtures.Platform platform;
        final LauncherWidgetHostController widgets;
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final EditJournal journal = new EditJournal();

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            platform = new WidgetTestFixtures.Platform(activity);
            platform.directBind = true;
            platform.directlyBoundInfo = WidgetTestFixtures.info(true);
            widgets = new LauncherWidgetHostController(activity, repository, platform);
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public void onWidgetEditSessionChanged(boolean editing) { }
                @Override public void confirmWidgetRemoval(int appWidgetId, @NonNull Runnable remove) {
                    remove.run();
                }
            });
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
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            pane.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
            pane.layout(0, 0, 600, 800);
        }
    }
}
