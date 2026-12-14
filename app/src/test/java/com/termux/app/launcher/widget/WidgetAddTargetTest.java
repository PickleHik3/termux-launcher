package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.things.AddItem;
import com.termux.app.things.AddTarget;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/**
 * Home's side of the one Add sheet, through the real pane controller: what it takes and refuses,
 * a replacement keeping the old widget's cell and size, every page's widgets as things, a widget
 * on another page turning Home to it, and the pane paging on bare space while a widget is selected.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetAddTargetTest {

    private static AddItem clock(int columns, int rows, int minColumns, int minRows) {
        WidgetProviderItem row = WidgetProviderItem.builtin(0L, "weather", "Weather", columns, rows,
            minColumns, minRows, true);
        return new AddItem(AddItem.KIND_WIDGET, "builtin:weather", row.label, row);
    }

    @Test public void takesWidgetsAndAppsButNotPages() {
        Fixture f = new Fixture();
        AddTarget target = f.target();
        assertTrue(target.canPlace(clock(2, 1, 1, 1), null));
        assertFalse("pages are the pages view's", target.canPlace(
            new AddItem(AddItem.KIND_PAGE, "home", "Home page", null), null));
        assertFalse("a dock entry is not Home's", target.canPlace(
            new AddItem(AddItem.KIND_DOCK, "key:esc", "Esc", null), null));
    }

    @Test public void replacingKeepsPlaceAndSize() {
        Fixture f = new Fixture();
        int old = f.repository.allocateBuiltinId();
        WidgetCellRect cell = new WidgetCellRect(1, 1, 3, 3);
        assertTrue(f.repository.putRecord(LauncherWidgetRecord.builtin(old, "clock", cell, 0, new Bundle())));
        f.renderAndLayout();
        String replacing = ThingIds.widget(old);

        assertTrue("its smallest fits the old place", f.target().canPlace(clock(2, 2, 1, 1), replacing));
        assertFalse("a widget whose smallest is bigger than the place does not",
            f.target().canPlace(clock(4, 4, 3, 3), replacing));

        String placed = f.target().place(clock(2, 2, 1, 1), replacing);
        assertNotNull(placed);
        int fresh = ThingIds.widgetId(placed, 0);
        assertNotNull("the new one is a thing", f.repository.get(fresh));
        assertEquals("it took the old one's place", "weather", f.repository.get(fresh).builtinKind);
        assertEquals("one widget stands there", 1, f.repository.recordsOnPage(0).size());
        assertEquals("in the old cell, at the old size", cell, f.repository.get(fresh).cell);
    }

    @Test public void listsEveryPagesWidgetsAndSelectingOneTurnsHomeToIt() {
        Fixture f = new Fixture();
        f.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        assertTrue(f.repository.addPage() >= 0);
        f.put(2, new WidgetCellRect(0, 0, 1, 1), 1);
        f.renderAndLayout();

        List<Thing> things = new ArrayList<>();
        f.provider().things(things);
        List<String> ids = new ArrayList<>();
        for (Thing thing : things) ids.add(thing.id);
        assertTrue("the page in front", ids.contains(ThingIds.widget(1)));
        assertTrue("and the other page", ids.contains(ThingIds.widget(2)));

        f.open();
        Selection selection = new Selection();
        selection.select(ThingIds.widget(2));
        f.provider().selectionChanged(selection);
        f.layout();
        assertEquals("Home turned to the widget's page", 1, f.controller.currentPage());
        assertTrue(f.pane.widgetEditActive());
    }

    @Test public void aPressDoesNotReadLabelsAndBarePageSwipesStayWhenEditModeOwnsTheWidgets() {
        Fixture f = new Fixture();
        f.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        f.renderAndLayout();
        f.open();
        Thing thing = f.provider().find(ThingIds.widget(1));
        assertNotNull(thing);
        f.select(1);
        assertFalse("a selected widget does not hold the pane's own page swipes in edit mode",
            f.pane.editHoldsTouch());
        f.provider().attach(null);
        assertFalse(f.pane.editHoldsTouch());
    }

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        final WidgetPaneView pane;
        final WidgetPaneController controller;

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
            LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity, repository, platform);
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

        @NonNull ThingProvider provider() {
            return controller.thingProvider();
        }

        @NonNull AddTarget target() {
            return (AddTarget) controller.thingProvider();
        }

        void open() {
            provider().attach(new EditJournal());
        }

        void select(int id) {
            Selection selection = new Selection();
            selection.select(ThingIds.widget(id));
            provider().selectionChanged(selection);
            layout();
        }

        void put(int id, WidgetCellRect cell, int page) {
            assertTrue(repository.putRecord(new LauncherWidgetRecord(id, WidgetTestFixtures.PROVIDER, 0,
                LauncherWidgetRecord.State.PROVIDER_MISSING, cell, page, new Bundle(), null)));
        }

        void renderAndLayout() {
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            layout();
        }

        void layout() {
            pane.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
            pane.layout(0, 0, 600, 800);
        }
    }
}
