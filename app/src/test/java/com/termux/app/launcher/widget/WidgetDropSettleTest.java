package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * A drag that ends takes away the page it made, and the wall that owns Home's pages turns Home to
 * the page beside it there and then, in the middle of the drop: the drop still settles, and
 * nothing is lost.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetDropSettleTest {
    private static final AppRef CHROME = new AppRef("com.android.chrome",
        "com.google.android.apps.chrome.Main");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");

    static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    @Test public void aCancelledDragOverThePageItMadeSettlesOnItsOwnPage() {
        Fixture fixture = new Fixture(false);
        fixture.editAndHold(fixture.chromeId);
        // Carried right across the last page and past it, which makes one.
        for (int i = 0; i < 2; i++) fixture.turnRight();
        assertEquals("the drag made a fourth page", 4, fixture.repository.pageCount());

        // Cancelled over the page it made: the icon goes home and that page goes.
        fixture.release(true);
        idle();

        assertEquals("the page the drag made went", 3, fixture.repository.pageCount());
        fixture.assertSettledOn(fixture.chromeId, 1, cell(0, 0));
    }

    @Test public void aMoveThatEmptiesItsPageSettlesWhereItLanded() {
        Fixture fixture = new Fixture(false);
        fixture.editAndHold(fixture.chromeId);
        fixture.turnRight();
        fixture.dragTo(cell(0, 0));

        // Its own page is left empty and goes: the next one is page 1 now.
        fixture.release(false);
        idle();

        assertEquals("the emptied page went", 2, fixture.repository.pageCount());
        fixture.assertSettledOn(fixture.chromeId, 1, cell(0, 0));
    }

    @Test public void aStackThatEmptiesItsPageSettlesWhereItLanded() {
        Fixture fixture = new Fixture(true);
        fixture.editAndHold(fixture.chromeId);
        assertTrue("Maps joined the stack", fixture.controller.pickIntoStack(fixture.mapsId));
        fixture.turnRight();
        fixture.dragTo(cell(0, 0));

        fixture.release(false);
        idle();

        assertEquals("the emptied page went", 2, fixture.repository.pageCount());
        LauncherWidgetRecord maps = fixture.repository.get(fixture.mapsId);
        assertNotNull(maps);
        assertEquals("the stack landed together", 1, maps.page);
        fixture.assertSettledOn(fixture.chromeId, 1, cell(0, 0));
    }

    static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /**
     * Home's pages kept the way the wall keeps them: when one goes, the wall lands on the page
     * before it and turns Home there at once ({@code HomeWallSeam.show}).
     */
    static final class WallOwner implements LauncherWidgetRepository.HomePageOwner {
        final List<Integer> ids = new ArrayList<>(Collections.singletonList(1));
        int next = 2;
        @Nullable WidgetPaneController home;

        @NonNull @Override public List<Integer> homePageIds() { return new ArrayList<>(ids); }

        @NonNull @Override public List<Integer> addHomePages(int count) {
            List<Integer> added = new ArrayList<>();
            for (int i = 0; i < count; i++) added.add(next++);
            ids.addAll(added);
            return added;
        }

        @Override public void removeHomePages(@NonNull Collection<Integer> gone) {
            int first = Integer.MAX_VALUE;
            for (Integer id : gone) if (ids.contains(id)) first = Math.min(first, ids.indexOf(id));
            ids.removeAll(gone);
            if (home != null && first != Integer.MAX_VALUE) home.showHomePage(Math.max(0, first - 1));
        }

        @Override public void reorderHomePages(@NonNull List<Integer> order) {
            ids.clear();
            ids.addAll(order);
        }
    }

    /**
     * Home of three pages, the middle one shown: Chrome at (0, 0) there, with Maps beside it when
     * {@code withMaps}; a Clock icon on each of the others.
     */
    static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final WallOwner owner = new WallOwner();
        final LauncherWidgetRepository repository =
            new LauncherWidgetRepository(new WidgetTestFixtures.Memory(), owner);
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final int chromeId;
        final int mapsId;

        Fixture(boolean withMaps) {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            assertNotNull(repository.addAppAt(CLOCK, 0, cell(1, 1), label("Clock")));
            repository.setPages(3, Collections.emptyList());
            LauncherWidgetRecord chrome = repository.addAppAt(CHROME, 1, cell(0, 0),
                label("Chrome"));
            assertNotNull(chrome);
            chromeId = chrome.appWidgetId;
            LauncherWidgetRecord maps = withMaps
                ? repository.addAppAt(MAPS, 1, cell(1, 1), label("Maps")) : null;
            mapsId = maps == null ? 0 : maps.appWidgetId;
            assertNotNull(repository.addAppAt(CLOCK, 2, cell(1, 1), label("Clock")));
            LauncherWidgetHostController widgets = new LauncherWidgetHostController(activity,
                repository, new WidgetTestFixtures.Platform(activity));
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public boolean multiPickOn() { return true; }
            });
            owner.home = controller;
            ReflectionHelpers.setField(controller, "currentPage", 1);
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 2200);
            idle();
            assertNotNull(pane.grid().cellForId(chromeId));
        }

        float[] centreOf(int id) {
            View view = pane.grid().cellForId(id);
            assertNotNull(view);
            int[] at = new int[2];
            view.getLocationOnScreen(at);
            return new float[] {at[0] + view.getWidth() / 2f, at[1] + view.getHeight() / 2f};
        }

        /** Edit mode on {@code id} by holding it, the finger still down: the hold is a drag. */
        void editAndHold(int id) {
            float[] at = centreOf(id);
            ReflectionHelpers.callInstanceMethod(controller, "enterEditMode",
                ClassParameter.from(int.class, id),
                ClassParameter.from(float.class, at[0]), ClassParameter.from(float.class, at[1]));
            assertNotNull("edit mode opened", ReflectionHelpers.getField(controller, "edit"));
        }

        /** The finger moves over {@code target} on the page the drag is over. */
        void dragTo(@NonNull WidgetCellRect target) {
            android.graphics.Rect bounds = pane.grid().metrics().boundsFor(target);
            int[] at = new int[2];
            pane.getLocationOnScreen(at);
            float x = at[0] + pane.grid().getLeft() + bounds.exactCenterX();
            float y = at[1] + pane.grid().getTop() + bounds.exactCenterY();
            ReflectionHelpers.callInstanceMethod(controller, "moveDrag",
                ClassParameter.from(float.class, x), ClassParameter.from(float.class, y));
        }

        /** {@code id} stands at {@code where} on {@code page}, Home shows it, edit mode holds it. */
        void assertSettledOn(int id, int page, @NonNull WidgetCellRect where) {
            LauncherWidgetRecord record = repository.get(id);
            assertNotNull("it is still on Home", record);
            assertEquals(page, record.page);
            assertEquals(where, record.cell);
            assertEquals("Home shows its page", page, controller.homePageIndex());
            Object edit = ReflectionHelpers.getField(controller, "edit");
            assertNotNull("edit mode carries on with it selected", edit);
            assertEquals(id, (int) ReflectionHelpers.getField(edit, "appWidgetId"));
        }

        /** The finger rests in the trailing edge band until the page turns. */
        void turnRight() {
            Object edit = ReflectionHelpers.getField(controller, "edit");
            Object turn = ReflectionHelpers.getField(edit, "turn");
            ReflectionHelpers.setField(turn, "armed", true);
            ReflectionHelpers.setField(turn, "edgeDirection", 1);
            boolean turned = ReflectionHelpers.callInstanceMethod(controller, "turnDragPage");
            assertEquals("the page turned", true, turned);
        }

        void release(boolean canceled) {
            ReflectionHelpers.callInstanceMethod(controller, "endMoveDrag",
                ClassParameter.from(boolean.class, canceled));
        }

        private static Bundle label(String value) {
            Bundle options = new Bundle();
            options.putString(LauncherWidgetRecord.APP_LABEL, value);
            return options;
        }
    }
}
