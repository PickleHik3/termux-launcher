package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.ItemTargets;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An app icon moves between Home and the dock, driven through Home's pane controller: a Home icon
 * let go over the dock leaves Home (a move, with no Undo), one the dock refuses goes back to its
 * cell, and a dock icon carried over Home lands in the cell under the finger.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeDockMoveTest {
    private static final AppRef CHROME = new AppRef("com.android.chrome",
        "com.google.android.apps.chrome.Main");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAPS = new AppRef("com.maps", "com.maps.Main");

    static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    @Test public void aHomeIconLetGoOverTheDockMovesThere() {
        FakeDock dock = new FakeDock(true);
        Fixture fixture = new Fixture(dock);
        float[] at = fixture.centreOf(fixture.chromeId);
        fixture.lift(fixture.chromeId, at);

        // Down the screen, past the targets' band, onto the dock.
        fixture.move(at[0], 1500f);
        assertTrue("the dock opened a gap", dock.hovering);
        fixture.release();
        idle();

        assertEquals(Collections.singletonList(CHROME.stableId()), dock.dropped);
        assertNull("it left Home", fixture.repository.get(fixture.chromeId));
        assertFalse("the gap closed", dock.hovering);
        assertNull("a move takes no Undo", fixture.undoNotice());
    }

    @Test public void anIconTheDockRefusesGoesBackToItsCell() {
        FakeDock dock = new FakeDock(false);
        Fixture fixture = new Fixture(dock);
        float[] at = fixture.centreOf(fixture.chromeId);
        fixture.lift(fixture.chromeId, at);

        fixture.move(at[0], 1500f);
        fixture.release();
        idle();

        assertEquals(1, dock.dropped.size());
        LauncherWidgetRecord chrome = fixture.repository.get(fixture.chromeId);
        assertNotNull("it stayed on Home", chrome);
        assertEquals(2, chrome.page);
        assertEquals(cell(0, 0), chrome.cell);
        View view = fixture.pane.grid().cellForId(fixture.chromeId);
        assertNotNull(view);
        assertEquals(View.VISIBLE, view.getVisibility());
    }

    @Test public void anIconOffTheDockNeverReachesIt() {
        FakeDock dock = new FakeDock(true);
        dock.under = false;
        Fixture fixture = new Fixture(dock);
        float[] at = fixture.centreOf(fixture.chromeId);
        fixture.lift(fixture.chromeId, at);

        fixture.move(at[0] + 5f, 1500f);
        fixture.release();
        idle();

        assertTrue("the dock was never let go over", dock.dropped.isEmpty());
        assertNotNull(fixture.repository.get(fixture.chromeId));
    }

    @Test public void aDockIconCarriedOverHomeLandsInTheCellUnderTheFinger() {
        Fixture fixture = new Fixture(new FakeDock(false));
        boolean[] placed = new boolean[1];
        IconCarry carry = new IconCarry(fixture.pane, LiftDropPolicy.Item.DOCK_APP,
            new HomeAppDrop(MAPS, "Maps", new ColorDrawable(0xFF00FF00), 48),
            Collections.emptyList(), new IconCarry.Host() {
                @Override @Nullable public HomeAppDrop.Target home() { return fixture.homeTarget; }
                @Override public void onPlacedOnHome() { placed[0] = true; }
                @Override public boolean reducedMotion() { return true; }
            });
        float[] at = fixture.screenCentreOf(cell(3, 3));

        assertTrue("it lifted", carry.begin(new ColorDrawable(0xFF00FF00), 48, -24f, -24f,
            at[0], at[1]));
        carry.move(at[0] + 2f, at[1] + 2f);
        assertNotNull("the page outlines the cell it would take",
            fixture.pane.widgetDragLayer().ghostBounds());
        carry.end(at[0] + 2f, at[1] + 2f, false);
        idle();

        assertTrue(placed[0]);
        LauncherWidgetRecord maps = null;
        for (LauncherWidgetRecord record : fixture.repository.records()) {
            AppRef app = record.appRef();
            if (app != null && MAPS.packageName.equals(app.packageName)) maps = record;
        }
        assertNotNull("Maps is on Home", maps);
        assertEquals(2, maps.page);
        assertEquals(cell(3, 3), maps.cell);
        assertFalse(fixture.pane.widgetDragLayer().isLifted());
    }

    @Test public void aDockFolderCarriedOverHomeIsDrawnInTheCellUnderTheFinger() {
        Fixture fixture = new Fixture(new FakeDock(false));
        List<LauncherWidgetRecord.FolderApp> apps = new ArrayList<>();
        apps.add(new LauncherWidgetRecord.FolderApp(MAPS, "Maps"));
        apps.add(new LauncherWidgetRecord.FolderApp(CLOCK, "Clock"));
        boolean[] placed = new boolean[1];
        IconCarry carry = new IconCarry(fixture.pane, LiftDropPolicy.Item.DOCK_FOLDER,
            new HomeAppDrop(MAPS, "Tools", new ColorDrawable(0xFF00FF00), 48)
                .asFolder(apps, null, null),
            Collections.emptyList(), new IconCarry.Host() {
                @Override @Nullable public HomeAppDrop.Target home() { return fixture.homeTarget; }
                @Override public void onPlacedOnHome() { placed[0] = true; }
                @Override public boolean reducedMotion() { return true; }
            });
        float[] at = fixture.screenCentreOf(cell(3, 3));

        assertTrue("it lifted", carry.begin(new ColorDrawable(0xFF00FF00), 48, -24f, -24f,
            at[0], at[1]));
        carry.move(at[0] + 2f, at[1] + 2f);
        carry.end(at[0] + 2f, at[1] + 2f, false);
        idle();

        assertTrue(placed[0]);
        LauncherWidgetRecord folder = null;
        for (LauncherWidgetRecord record : fixture.repository.records()) {
            if (record.isFolder()) folder = record;
        }
        assertNotNull("the folder is on Home", folder);
        assertEquals(cell(3, 3), folder.cell);
        assertNotNull("the page draws it", fixture.pane.grid().cellForId(folder.appWidgetId));
    }

    @Test public void aDockIconLetGoOffTheGridPutsNothingDown() {
        Fixture fixture = new Fixture(new FakeDock(false));
        boolean[] returned = new boolean[1];
        IconCarry carry = new IconCarry(fixture.pane, LiftDropPolicy.Item.DOCK_APP,
            new HomeAppDrop(MAPS, "Maps", new ColorDrawable(0xFF00FF00), 48),
            Collections.emptyList(), new IconCarry.Host() {
                @Override @Nullable public HomeAppDrop.Target home() { return fixture.homeTarget; }
                @Override public void onReturned() { returned[0] = true; }
                @Override public boolean reducedMotion() { return true; }
            });
        float[] at = fixture.screenCentreOf(cell(3, 3));
        int records = fixture.repository.records().size();

        carry.begin(new ColorDrawable(0xFF00FF00), 48, -24f, -24f, at[0], at[1]);
        carry.end(at[0], at[1], true);
        idle();

        assertTrue(returned[0]);
        assertEquals(records, fixture.repository.records().size());
        assertTrue("Home can take the next one", fixture.controller.canTakeAppDrop());
    }

    private static HomeAppDrop drawerDrop() {
        return new HomeAppDrop(MAPS, "Maps", new ColorDrawable(0xFF00FF00), 48);
    }

    @Test public void aDrawerAppLetGoOverTheDockIsPinnedAndNotPutOnHome() {
        FakeDock dock = new FakeDock(true);
        Fixture fixture = new Fixture(dock);
        HomeAppDrop drop = drawerDrop();
        float[] at = fixture.screenCentreOf(cell(3, 3));
        int records = fixture.repository.records().size();

        dock.under = false;
        fixture.homeTarget.onAppDropStarted(drop, at[0], at[1]);
        assertFalse("over the grid the dock takes nothing", dock.hovering);
        HomeAppDrop.Follower follower = drop.follower();
        assertNotNull(follower);
        dock.under = true;
        follower.moveTo(at[0], 1500f);
        assertTrue("the dock opened a gap", dock.hovering);
        assertNull("the page offers no cell over the dock",
            fixture.pane.widgetDragLayer().ghostBounds());
        assertTrue(follower.releaseAt(at[0], 1500f));
        idle();

        assertEquals(Collections.singletonList(MAPS.stableId()), dock.dropped);
        assertFalse("the gap closed", dock.hovering);
        assertEquals(records, fixture.repository.records().size());
        assertFalse(fixture.pane.widgetDragLayer().isLifted());
        assertTrue("Home can take the next one", fixture.controller.canTakeAppDrop());
    }

    @Test public void aDrawerAppTheDockRefusesPutsNothingOnHome() {
        FakeDock dock = new FakeDock(false);
        Fixture fixture = new Fixture(dock);
        HomeAppDrop drop = drawerDrop();
        float[] at = fixture.screenCentreOf(cell(3, 3));
        int records = fixture.repository.records().size();

        fixture.homeTarget.onAppDropStarted(drop, at[0], at[1]);
        drop.follower().moveTo(at[0], 1500f);
        assertFalse(drop.follower().releaseAt(at[0], 1500f));
        idle();

        assertEquals(1, dock.dropped.size());
        assertEquals(records, fixture.repository.records().size());
        assertFalse(dock.hovering);
    }

    @Test public void aDrawerAppLeavingTheDockClosesItsGap() {
        FakeDock dock = new FakeDock(true);
        Fixture fixture = new Fixture(dock);
        HomeAppDrop drop = drawerDrop();
        float[] at = fixture.screenCentreOf(cell(3, 3));

        fixture.homeTarget.onAppDropStarted(drop, at[0], at[1]);
        drop.follower().moveTo(at[0], 1500f);
        assertTrue(dock.hovering);
        dock.under = false;
        drop.follower().moveTo(at[0], at[1]);
        assertFalse("the gap closed", dock.hovering);
        drop.follower().moveTo(at[0], 1500f);
        dock.under = true;
        drop.follower().moveTo(at[0], 1500f);
        assertTrue(dock.hovering);
        drop.follower().cancel();
        idle();

        assertFalse("a cancel closes the gap", dock.hovering);
        assertTrue(dock.dropped.isEmpty());
    }

    @Test public void aShortcutOrACarriedOutIconNeverAsksTheDock() {
        FakeDock dock = new FakeDock(true);
        Fixture fixture = new Fixture(dock);
        float[] at = fixture.screenCentreOf(cell(3, 3));

        HomeAppDrop shortcut = drawerDrop().asShortcut(
            new HomeAppDrop.Shortcut(MAPS.packageName, "id", 0L));
        fixture.homeTarget.onAppDropStarted(shortcut, at[0], at[1]);
        shortcut.follower().moveTo(at[0], 1500f);
        shortcut.follower().cancel();
        assertFalse(dock.hovering);

        HomeAppDrop carried = drawerDrop().carriedOutside();
        fixture.homeTarget.onAppDropStarted(carried, at[0], at[1]);
        carried.follower().moveTo(at[0], 1500f);
        carried.follower().cancel();
        idle();

        assertFalse(dock.hovering);
        assertTrue(dock.dropped.isEmpty());
    }

    static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** A dock that is under the finger whenever asked, and takes or refuses what is let go. */
    static final class FakeDock implements ItemTarget {
        final boolean takes;
        boolean under = true;
        boolean hovering;
        final List<String> dropped = new ArrayList<>();

        FakeDock(boolean takes) {
            this.takes = takes;
        }

        @NonNull @Override public ItemTargets.Kind kind() {
            return ItemTargets.Kind.DOCK;
        }

        @Override public boolean accepts(@NonNull Payload p) {
            return ItemTargets.takes(kind(), p);
        }

        @Override public boolean hover(@NonNull Payload p, float rawX, float rawY) {
            hovering = under && accepts(p);
            return hovering;
        }

        @Override public void leave() {
            hovering = false;
        }

        @Nullable @Override public Landing landing(@NonNull Payload p, float rawX, float rawY) {
            return hover(p, rawX, rawY) ? Landing.append() : null;
        }

        @Nullable @Override public Landing landingAt(@NonNull Payload p) {
            return accepts(p) ? Landing.append() : null;
        }

        @NonNull @Override public Dropped drop(@NonNull Payload p, @NonNull Landing landing) {
            if (!(p instanceof Payload.App)) return Dropped.REFUSED;
            dropped.add(((Payload.App) p).app.stableId());
            return takes ? Dropped.taken(null) : Dropped.REFUSED;
        }
    }

    /** Home of three pages, the last one shown: Chrome at (0, 0) beside a Clock icon. */
    static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        final LauncherWidgetHostController widgets;
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final int chromeId;
        final HomeAppDrop.Target homeTarget;

        Fixture(@NonNull ItemTarget dock) {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            assertNotNull(repository.addAppAt(CLOCK, 0, cell(1, 0), label("Clock")));
            repository.setPages(3, Collections.emptyList());
            LauncherWidgetRecord chrome = repository.addAppAt(CHROME, 2, cell(0, 0),
                label("Chrome"));
            assertNotNull(chrome);
            // An empty page would be trimmed away as the drag ends: each page holds something.
            assertNotNull(repository.addAppAt(CLOCK, 1, cell(1, 1), label("Clock")));
            assertNotNull(repository.addAppAt(CLOCK, 2, cell(2, 1), label("Clock")));
            chromeId = chrome.appWidgetId;
            widgets = new LauncherWidgetHostController(activity, repository,
                new WidgetTestFixtures.Platform(activity));
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override @Nullable public ItemTarget dockTarget() { return dock; }
            });
            homeTarget = new HomeAppDrop.Target() {
                @Override public boolean canTakeAppDrop() { return controller.canTakeAppDrop(); }
                @Override public void onAppDropStarted(@NonNull HomeAppDrop drop, float rawX,
                                                       float rawY) {
                    controller.onAppDropStarted(drop, rawX, rawY);
                }
            };
            ReflectionHelpers.setField(controller, "currentPage", 2);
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

        float[] screenCentreOf(@NonNull WidgetCellRect cell) {
            Rect bounds = pane.grid().metrics().boundsFor(cell);
            int[] at = new int[2];
            pane.getLocationOnScreen(at);
            return new float[] {at[0] + pane.grid().getLeft() + bounds.exactCenterX(),
                at[1] + pane.grid().getTop() + bounds.exactCenterY()};
        }

        void lift(int id, float[] at) {
            ReflectionHelpers.callInstanceMethod(controller, "liftIcon",
                ClassParameter.from(int.class, id),
                ClassParameter.from(float.class, at[0]), ClassParameter.from(float.class, at[1]),
                ClassParameter.from(float.class, at[0]), ClassParameter.from(float.class, at[1]));
            assertNotNull("the icon lifted", ReflectionHelpers.getField(controller, "edit"));
        }

        void move(float rawX, float rawY) {
            ReflectionHelpers.callInstanceMethod(controller, "moveDrag",
                ClassParameter.from(float.class, rawX), ClassParameter.from(float.class, rawY));
        }

        void release() {
            ReflectionHelpers.callInstanceMethod(controller, "endMoveDrag",
                ClassParameter.from(boolean.class, false));
        }

        /** The Undo notice, if one is up. */
        @Nullable View undoNotice() {
            View notice = com.termux.app.notice.AppNotice.hostFor(activity);
            return notice != null && notice.getVisibility() == View.VISIBLE ? notice : null;
        }

        private static Bundle label(String value) {
            Bundle options = new Bundle();
            options.putString(LauncherWidgetRecord.APP_LABEL, value);
            return options;
        }
    }
}
