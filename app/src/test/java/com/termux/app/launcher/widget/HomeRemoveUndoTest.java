package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.termux.app.launcher.model.AppRef;
import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeHostView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;

import static org.robolectric.Shadows.shadowOf;

/**
 * A Home icon taken off by a drop on Remove, or by the App menu's Remove from Home, comes back to
 * its own cell on its own page when the notice that says so is tapped.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeRemoveUndoTest {
    private static final AppRef CHROME = new AppRef("com.android.chrome",
        "com.google.android.apps.chrome.Main");
    private static final AppRef CLOCK = new AppRef("com.clock", "com.clock.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");
    private static final AppRef NOTES = new AppRef("com.notes", "com.notes.Main");

    private static WidgetCellRect cell(int column, int row) {
        return new WidgetCellRect(column, row, column + 1, row + 1);
    }

    @Test public void theMenusRemoveIsUndoneByTheNotice() {
        Fixture fixture = new Fixture();
        int chrome = fixture.chromeId;

        ReflectionHelpers.callInstanceMethod(fixture.controller, "removeFromHomeByMenu",
            ReflectionHelpers.ClassParameter.from(int.class, chrome));
        idle();
        assertNull("the menu took it off Home", fixture.repository.get(chrome));

        fixture.tapTheNotice();

        fixture.assertChromeBack();
    }

    @Test public void aDropOnRemoveIsUndoneByTheNotice() {
        Fixture fixture = new Fixture();
        int chrome = fixture.chromeId;
        View cell = fixture.pane.grid().cellForId(chrome);
        assertNotNull(cell);
        int[] at = new int[2];
        cell.getLocationOnScreen(at);
        float x = at[0] + cell.getWidth() / 2f, y = at[1] + cell.getHeight() / 2f;

        ReflectionHelpers.callInstanceMethod(fixture.controller, "liftIcon",
            ReflectionHelpers.ClassParameter.from(int.class, chrome),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y));
        Object edit = ReflectionHelpers.getField(fixture.controller, "edit");
        assertNotNull("the icon lifted", edit);
        // The finger over Remove, as the drag's hit test leaves it.
        ReflectionHelpers.setField(edit, "dropTarget", 0);
        ReflectionHelpers.setField(fixture.controller, "dropKinds",
            Collections.singletonList(HomeDropTargets.Target.REMOVE));
        ReflectionHelpers.callInstanceMethod(fixture.controller, "endMoveDrag",
            ReflectionHelpers.ClassParameter.from(boolean.class, false));
        idle();
        assertNull("the drop took it off Home", fixture.repository.get(chrome));

        fixture.tapTheNotice();

        fixture.assertChromeBack();
    }

    @Test public void aShortcutDraggedOverHomeIsOfferedRemoveAndItsRemovalIsUndoneByTheNotice() {
        Fixture fixture = new Fixture();
        LauncherWidgetRepository repository = fixture.repository;
        Bundle options = Fixture.label("New contact");
        options.putString(LauncherWidgetRecord.SHORTCUT_ID, "add-contact");
        LauncherWidgetRecord shortcut = repository.addShortcutAt("com.dialer", 0L, 2, cell(3, 3),
            options);
        assertNotNull(shortcut);
        fixture.controller.onWidgetRepositoryChanged(
            LauncherWidgetHostController.AddResult.IGNORED);
        fixture.layOut();
        View source = fixture.pane.grid().cellForId(shortcut.appWidgetId);
        assertNotNull(source);
        int[] at = new int[2];
        source.getLocationOnScreen(at);
        float x = at[0] + source.getWidth() / 2f, y = at[1] + source.getHeight() / 2f;

        ReflectionHelpers.callInstanceMethod(fixture.controller, "onItemLongPressed",
            ReflectionHelpers.ClassParameter.from(int.class, shortcut.appWidgetId),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y));
        ReflectionHelpers.callInstanceMethod(fixture.controller, "moveDrag",
            ReflectionHelpers.ClassParameter.from(float.class, x - 200f),
            ReflectionHelpers.ClassParameter.from(float.class, y - 200f));
        assertEquals("the drag brings up Remove, and no Uninstall",
            Collections.singletonList(HomeDropTargets.Target.REMOVE),
            ReflectionHelpers.getField(fixture.controller, "dropKinds"));
        ReflectionHelpers.setField(ReflectionHelpers.getField(fixture.controller, "edit"),
            "dropTarget", 0);
        ReflectionHelpers.callInstanceMethod(fixture.controller, "endMoveDrag",
            ReflectionHelpers.ClassParameter.from(boolean.class, false));
        idle();
        assertNull("the drop took it off Home", repository.get(shortcut.appWidgetId));

        fixture.tapTheNotice();

        LauncherWidgetRecord back = repository.get(shortcut.appWidgetId);
        assertNotNull("Undo put it back", back);
        assertEquals("add-contact", back.shortcutId());
        assertEquals(cell(3, 3), back.cell);
        assertEquals(2, back.page);
    }

    @Test public void anAppCarriedOutOfAFolderAndDroppedOnRemoveIsUndoneIntoTheFolder() {
        Fixture fixture = new Fixture();
        LauncherWidgetRepository repository = fixture.repository;
        int folder = repository.allocateBuiltinId();
        assertTrue(repository.putRecord(LauncherWidgetRecord.folder(folder, "Pair",
            java.util.Arrays.asList(new LauncherWidgetRecord.FolderApp(MAIL, "Mail"),
                new LauncherWidgetRecord.FolderApp(NOTES, "Notes")), cell(3, 3), 2)));
        fixture.controller.onWidgetRepositoryChanged(
            LauncherWidgetHostController.AddResult.IGNORED);
        fixture.layOut();
        View source = fixture.pane.grid().cellForId(folder);
        assertNotNull(source);
        int[] at = new int[2];
        source.getLocationOnScreen(at);
        float x = at[0] + source.getWidth() / 2f, y = at[1] + source.getHeight() / 2f;
        Object carried = ReflectionHelpers.callInstanceMethod(fixture.controller,
            "carryOutOfFolder",
            ReflectionHelpers.ClassParameter.from(int.class, folder),
            ReflectionHelpers.ClassParameter.from(String.class, MAIL.stableId()),
            ReflectionHelpers.ClassParameter.from(View.class, source),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y));
        assertTrue("the app came out of the folder", (Boolean) carried);
        assertFalse("taking one of two out dissolved the folder", repository.get(folder).isFolder());
        Object edit = ReflectionHelpers.getField(fixture.controller, "edit");
        ReflectionHelpers.setField(edit, "dropTarget", 0);
        ReflectionHelpers.setField(fixture.controller, "dropKinds",
            Collections.singletonList(HomeDropTargets.Target.REMOVE));
        ReflectionHelpers.callInstanceMethod(fixture.controller, "endMoveDrag",
            ReflectionHelpers.ClassParameter.from(boolean.class, false));
        idle();

        fixture.tapTheNotice();

        LauncherWidgetRecord back = repository.get(folder);
        assertNotNull(back);
        assertTrue("the Undo put the folder back", back.isFolder());
        assertEquals(2, back.folderApps().size());
        assertEquals(MAIL.stableId(), back.folderApps().get(0).stableId());
        for (LauncherWidgetRecord record : repository.records()) {
            AppRef app = record.appRef();
            assertFalse("Mail is not also an icon on Home",
                app != null && MAIL.packageName.equals(app.packageName));
        }
    }

    @Test public void backDuringAFolderCarryCancelsItAndTheAppFliesBackIntoTheFolder() {
        Fixture fixture = new Fixture();
        LauncherWidgetRepository repository = fixture.repository;
        int folder = repository.allocateBuiltinId();
        assertTrue(repository.putRecord(LauncherWidgetRecord.folder(folder, "Pair",
            java.util.Arrays.asList(new LauncherWidgetRecord.FolderApp(MAIL, "Mail"),
                new LauncherWidgetRecord.FolderApp(NOTES, "Notes")), cell(3, 3), 2)));
        fixture.controller.onWidgetRepositoryChanged(
            LauncherWidgetHostController.AddResult.IGNORED);
        fixture.layOut();
        View source = fixture.pane.grid().cellForId(folder);
        assertNotNull(source);
        int[] at = new int[2];
        source.getLocationOnScreen(at);
        float x = at[0] + source.getWidth() / 2f, y = at[1] + source.getHeight() / 2f;
        Object carried = ReflectionHelpers.callInstanceMethod(fixture.controller,
            "carryOutOfFolder",
            ReflectionHelpers.ClassParameter.from(int.class, folder),
            ReflectionHelpers.ClassParameter.from(String.class, MAIL.stableId()),
            ReflectionHelpers.ClassParameter.from(View.class, source),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y));
        assertTrue("the app came out of the folder", (Boolean) carried);

        assertTrue("Back took the carry", fixture.controller.onBackPressed());
        idle();

        LauncherWidgetRecord back = repository.get(folder);
        assertNotNull(back);
        assertTrue("the folder is whole again", back.isFolder());
        assertEquals(2, back.folderApps().size());
        for (LauncherWidgetRecord record : repository.records()) {
            AppRef app = record.appRef();
            assertFalse("Mail is not left as an icon on Home",
                app != null && MAIL.packageName.equals(app.packageName));
        }
    }

    /** The drop that moved it and the folder dissolving are one step: one Undo, one notice. */
    @Test public void anAppCarriedOutOfATwoAppFolderAndDroppedOnACellIsUndoneInOneStep() {
        Fixture fixture = new Fixture();
        LauncherWidgetRepository repository = fixture.repository;
        int folder = repository.allocateBuiltinId();
        assertTrue(repository.putRecord(LauncherWidgetRecord.folder(folder, "Pair",
            java.util.Arrays.asList(new LauncherWidgetRecord.FolderApp(MAIL, "Mail"),
                new LauncherWidgetRecord.FolderApp(NOTES, "Notes")), cell(3, 3), 2)));
        fixture.controller.onWidgetRepositoryChanged(
            LauncherWidgetHostController.AddResult.IGNORED);
        fixture.layOut();
        View source = fixture.pane.grid().cellForId(folder);
        assertNotNull(source);
        int[] at = new int[2];
        source.getLocationOnScreen(at);
        float x = at[0] + source.getWidth() / 2f, y = at[1] + source.getHeight() / 2f;
        assertTrue((Boolean) ReflectionHelpers.callInstanceMethod(fixture.controller,
            "carryOutOfFolder",
            ReflectionHelpers.ClassParameter.from(int.class, folder),
            ReflectionHelpers.ClassParameter.from(String.class, MAIL.stableId()),
            ReflectionHelpers.ClassParameter.from(View.class, source),
            ReflectionHelpers.ClassParameter.from(float.class, x),
            ReflectionHelpers.ClassParameter.from(float.class, y)));
        assertFalse("the folder dissolved into Notes", repository.get(folder).isFolder());
        Object edit = ReflectionHelpers.getField(fixture.controller, "edit");
        int placed = (Integer) ReflectionHelpers.getField(edit, "appWidgetId");
        ReflectionHelpers.setField(edit, "moveCandidate",
            new WidgetEditPolicy.Candidate(cell(0, 2), true));
        ReflectionHelpers.callInstanceMethod(fixture.controller, "endMoveDrag",
            ReflectionHelpers.ClassParameter.from(boolean.class, false));
        idle();
        assertEquals(cell(0, 2), repository.get(placed).cell);

        fixture.tapTheNotice();

        LauncherWidgetRecord back = repository.get(folder);
        assertNotNull(back);
        assertTrue("one Undo put the folder back", back.isFolder());
        assertEquals(2, back.folderApps().size());
        assertEquals(cell(3, 3), back.cell);
        assertEquals(MAIL.stableId(), back.folderApps().get(0).stableId());
        assertFalse("Mail is not also an icon on Home", repository.records().stream().anyMatch(
            r -> r.appRef() != null && MAIL.packageName.equals(r.appRef().packageName)));
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Home of three pages, the last one shown: Chrome at (0, 0) beside a Clock icon. */
    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final LauncherWidgetRepository repository = WidgetTestFixtures.repository();
        final LauncherWidgetHostController widgets;
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final int chromeId;

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            assertNotNull(repository.addAppAt(CLOCK, 0, cell(1, 0), label("Clock")));
            repository.setPages(3, Collections.emptyList());
            LauncherWidgetRecord chrome = repository.addAppAt(CHROME, 2, cell(0, 0),
                label("Chrome"));
            assertNotNull(chrome);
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
            });
            ReflectionHelpers.setField(controller, "currentPage", 2);
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
            layOut();
            assertEquals(3, repository.pageCount());
            assertEquals(2, repository.get(chromeId).page);
            assertNotNull(pane.grid().cellForId(chromeId));
        }

        void layOut() {
            View root = activity.getWindow().getDecorView();
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1080, 2200);
            idle();
        }

        /** A tap on the pill, as a finger makes one. */
        void tapTheNotice() {
            AppNoticeHostView notice = AppNotice.hostFor(activity);
            assertNotNull(notice);
            assertEquals("the notice is up", View.VISIBLE, notice.getVisibility());
            long now = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 10f, 10f, 0);
            MotionEvent up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, 10f, 10f, 0);
            notice.onTouchEvent(down);
            notice.onTouchEvent(up);
            down.recycle();
            up.recycle();
            idle();
            layOut();
        }

        void assertChromeBack() {
            LauncherWidgetRecord back = null;
            for (LauncherWidgetRecord record : repository.records()) {
                AppRef app = record.appRef();
                if (app != null && CHROME.packageName.equals(app.packageName)) back = record;
            }
            assertNotNull("Undo put Chrome back on Home", back);
            assertEquals(2, back.page);
            assertEquals(cell(0, 0), back.cell);
            assertEquals("the page it is on is the one shown", 2, controller.currentPage());
            View view = pane.grid().cellForId(back.appWidgetId);
            assertNotNull("its cell is on the page", view);
            assertEquals(View.VISIBLE, view.getVisibility());
            assertEquals(1f, view.getAlpha(), 0f);
        }

        private static Bundle label(String value) {
            Bundle options = new Bundle();
            options.putString(LauncherWidgetRecord.APP_LABEL, value);
            return options;
        }
    }
}
