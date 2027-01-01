package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;

import com.termux.app.launcher.model.AppRef;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Predicate;

/**
 * One finger over Home, and whatever can happen to Home meanwhile, in any order: {@link HomeDrag} is the one memory of what
 * the finger carries. Home drawing itself again (an app was updated, a widget landed) takes nothing out of the hand, and once
 * the hand is empty nothing of the drag is left on screen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class HomeDragMixTest {
    private static final AppRef CAMERA = new AppRef("com.camera", "com.camera.Main");
    private static final AppRef NOTES = new AppRef("com.notes", "com.notes.Main");
    private static final AppRef MAIL = new AppRef("com.mail", "com.mail.Main");

    private static WidgetCellRect cell(int column, int row) { return WidgetDropSettleTest.cell(column, row); }

    @Test public void aHeldIconStillLandsWhereItIsLetGoAfterHomeDrewItself() {
        World home = new World();
        home.finger.editAndHold(home.finger.chromeId);
        home.finger.dragTo(cell(2, 2));
        home.redraws();
        home.finger.dragTo(cell(2, 3));
        home.letGo(false);
        home.finger.assertSettledOn(home.finger.chromeId, 1, cell(2, 3));
        home.agrees("let go");
    }

    @Test public void aLiftedIconStillLandsWhereItIsLetGoAfterHomeDrewItself() {
        World home = new World();
        home.finger.lift(home.finger.chromeId);
        home.finger.dragTo(cell(1, 2));
        home.redraws();
        assertTrue("it is under the finger still", home.item().candidate != null);
        // Let go without another move: where the finger was is where it goes.
        home.letGo(false);
        assertEquals(cell(1, 2), home.finger.repository.get(home.finger.chromeId).cell);
        assertNull("the lift ended with its drop", ReflectionHelpers.getField(home.finger.controller, "edit"));
        home.agrees("let go");
    }

    @Test public void anIconOverTheDockStaysOverItAfterHomeDrewItself() {
        World home = new World();
        home.finger.lift(home.finger.chromeId);
        home.dock.under = true;
        home.finger.dragTo(cell(1, 3));
        home.redraws();
        assertTrue("the Dock keeps its gap", home.dock.hovering);
        home.letGo(false);
        assertEquals("the Dock took it", 1, home.dock.dropped.size());
        assertNull("and it left Home", home.finger.repository.get(home.finger.chromeId));
        home.agrees("let go");
    }

    @Test public void theHeldAppGoingFromThePhoneEndsTheDrag() {
        for (boolean lift : new boolean[] {false, true}) {
            World home = new World();
            if (lift) home.finger.lift(home.finger.chromeId); else home.finger.editAndHold(home.finger.chromeId);
            home.finger.dragTo(cell(2, 2));
            home.goes(home.finger.chromeId);
            assertNull("the hand is empty", home.held());
            home.agrees("gone, lifted " + lift);
            home.finger.dragTo(cell(2, 3));
            home.letGo(false);
            home.agrees("the finger moved on, lifted " + lift);
            assertTrue("the next app can be carried in", home.finger.controller.canTakeAppDrop());
        }
    }

    /** Back puts the icon back while the finger is down: the finger's own lift then settles nothing a second time. */
    @Test public void aDragThatBackEndedIsNotEndedAgainByTheFinger() {
        World home = new World();
        home.finger.editAndHold(home.finger.chromeId);
        home.finger.dragTo(cell(2, 2));
        assertTrue(home.finger.controller.onBackPressed());
        home.finger.dragTo(cell(2, 3));
        home.letGo(false);
        home.finger.assertSettledOn(home.finger.chromeId, 1, cell(0, 0));
        home.agrees("Back, then the finger");
    }

    /** A widget's lower edge is pulled: Home drawing itself does not take the handle out of the finger either. */
    @Test public void aWidgetStillGetsTheSizeItsHandleWasPulledToAfterHomeDrewItself() {
        World home = new World();
        int clock = home.finger.repository.allocateBuiltinId();
        assertTrue(home.finger.repository.putRecord(LauncherWidgetRecord.builtin(clock, "clock",
            new WidgetCellRect(0, 2, 2, 3), 1, new Bundle())));
        home.redraws();
        home.finger.editAndHold(clock);
        home.letGo(false);
        WidgetEditOverlayView overlay = home.finger.pane.widgetEditOverlay();
        Rect frame = home.finger.pane.grid().metrics().boundsFor(new WidgetCellRect(0, 2, 2, 3));
        frame.offset(home.finger.pane.grid().getLeft(), home.finger.pane.grid().getTop());
        float ring = WidgetEditChrome.RING_OFFSET_DP * overlay.getResources().getDisplayMetrics().density;
        float x = frame.exactCenterX(), y = frame.bottom + ring;
        assertEquals("the lower handle", WidgetEditPolicy.Handle.BOTTOM, overlay.handleAt(x, y));
        com.termux.app.touch.Fingers fingers = new com.termux.app.touch.Fingers(overlay);
        fingers.down(0, x, y).move(0, x, y + frame.height());
        home.redraws();
        assertEquals("the frame stays where the finger has it", home.finger.activity.getString(
            com.termux.R.string.widget_grid_size_tab, 2, 2), overlay.sizeLabel());
        fingers.up(0);
        WidgetDropSettleTest.idle();
        assertEquals(new WidgetCellRect(0, 2, 2, 4), home.finger.repository.get(clock).cell);
        // The pull is over: another redraw asks for nothing more.
        home.redraws();
        assertEquals(new WidgetCellRect(0, 2, 2, 4), home.finger.repository.get(clock).cell);
        home.agrees("resized");
    }

    /** An icon rests on another until the outline says "a folder": that stays so after a redraw, and the release merges. */
    @Test public void anIconLetGoOnAnotherMakesAFolderAlsoAfterHomeDrewItself() {
        World home = new World();
        home.finger.editAndHold(home.finger.chromeId);
        home.restOn(cell(1, 1));
        Rect over = home.finger.pane.widgetEditOverlay().ghostBounds();
        assertNotNull("the outline is on the other icon", over);
        home.redraws();
        assertEquals("and still is", over, home.finger.pane.widgetEditOverlay().ghostBounds());
        home.letGo(false);
        LauncherWidgetRecord folder = home.finger.repository.get(home.finger.mapsId);
        assertTrue("one folder", folder.isFolder());
        assertEquals(2, folder.folderApps().size());
        assertNull(home.finger.repository.get(home.finger.chromeId));
        home.agrees("merged");
    }

    /** An app carried out of its folder and let go on an icon: Undo puts it back into the folder it came from. */
    @Test public void anAppOutOfAFolderLetGoOnAnIconMergesAndUndoesIntoItsFolder() {
        World home = new World();
        int folder = home.folder(cell(3, 3), CAMERA, NOTES, MAIL);
        assertTrue(ReflectionHelpers.callInstanceMethod(home.finger.controller, "carryOutOfFolder",
            ClassParameter.from(int.class, folder), ClassParameter.from(String.class, NOTES.stableId()),
            ClassParameter.from(View.class, home.finger.pane),
            ClassParameter.from(float.class, home.finger.screenCentreOf(cell(3, 3))[0]),
            ClassParameter.from(float.class, home.finger.screenCentreOf(cell(3, 3))[1])));
        home.restOn(cell(0, 0));
        home.letGo(false);
        assertTrue("it merged", home.finger.repository.get(home.finger.chromeId).isFolder());
        assertEquals(2, home.finger.repository.get(folder).folderApps().size());
        home.agrees("merged");

        home.undoes();
        assertFalse("the icon alone again", home.finger.repository.get(home.finger.chromeId).isFolder());
        assertEquals("back in the folder it came from", 3, home.finger.repository.get(folder).folderApps().size());
    }

    /** One of its two apps goes from the phone while the folder is held: the Dock gets the app that is left. */
    @Test public void aFolderThatLostAnAppInTheHandReachesTheDockAsItIsNow() {
        World home = new World();
        int folder = home.folder(cell(3, 3), CAMERA, NOTES);
        home.finger.editAndHold(folder);
        home.dock.under = true;
        home.finger.dragTo(cell(2, 3));
        assertTrue("over the Dock", home.dock.hovering);
        ReflectionHelpers.callInstanceMethod(home.finger.controller, "dropApps", ClassParameter.from(Predicate.class,
            (Predicate<AppRef>) ref -> ref.stableId().equals(NOTES.stableId())));
        WidgetDropSettleTest.idle();
        home.letGo(false);
        assertEquals(java.util.Collections.singletonList(CAMERA.stableId()), home.dock.dropped);
        assertNull("it left Home", home.finger.repository.get(folder));
    }

    @Test public void anyOrderLeavesNothingBehind() {
        for (int seed = 0; seed < 60; seed++) {
            Random random = new Random(seed);
            World home = new World();
            StringBuilder did = new StringBuilder("seed " + seed + ":");
            for (int step = 0; step < 24; step++) {
                did.append(' ').append(home.does(random));
                home.agrees(did.toString());
            }
            home.letGo(true);
            home.agrees(did + " end");
            assertNull(did + " the hand is empty", home.held());
        }
    }

    /** Home with a Dock below it. */
    private static final class World {
        final HomeDockMoveTest.FakeDock dock = new HomeDockMoveTest.FakeDock(true);
        final WidgetDropSettleTest.Fixture finger;
        final EditBarTold bar;
        private HomeAppDrop drop;

        World() {
            dock.under = false;
            finger = new WidgetDropSettleTest.Fixture(true, dock);
            bar = new EditBarTold(finger.pane);
        }

        HomeDrag held() { return ReflectionHelpers.getField(finger.controller, "inHand"); }

        HomeDrag.Item item() { return held() instanceof HomeDrag.Item ? (HomeDrag.Item) held() : null; }

        /** What Home does when its store, or the phone's list of apps, says that something changed. */
        void redraws() {
            finger.controller.onPackageOrProfileChanged();
            WidgetDropSettleTest.idle();
        }

        void goes(int id) {
            assertTrue(finger.repository.removeRecord(id));
            finger.controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.REMOVED);
            WidgetDropSettleTest.idle();
        }

        /** A folder of {@code apps} on the page in front. */
        int folder(WidgetCellRect where, AppRef... apps) {
            List<LauncherWidgetRecord.FolderApp> held = new ArrayList<>();
            for (AppRef app : apps) held.add(new LauncherWidgetRecord.FolderApp(app, app.packageName));
            LauncherWidgetRecord folder = finger.repository.addFolderAt("Folder", held, 1, where, new Bundle());
            assertNotNull(folder);
            redraws();
            return folder.appWidgetId;
        }

        /** The finger rests on what stands at {@code where} for as long as making a folder takes. */
        void restOn(WidgetCellRect where) {
            finger.dragTo(where);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(HomeFolderPolicy.MERGE_HOVER_MS + 50));
        }

        /** Undo, on the notice. */
        void undoes() {
            View notice = com.termux.app.notice.AppNotice.hostFor(finger.activity);
            assertNotNull("Undo is offered", notice);
            assertTrue(notice.performClick());
            WidgetDropSettleTest.idle();
        }

        void letGo(boolean canceled) {
            if (held() instanceof HomeDrag.NewApp) {
                HomeAppDrop.Follower follower = drop.follower();
                if (canceled) follower.cancel(); else follower.releaseAt(held().lastRawX, held().lastRawY);
            } else {
                finger.release(canceled);
            }
            WidgetDropSettleTest.idle();
        }

        private int anyOnPage(Random random) {
            List<LauncherWidgetRecord> here = finger.repository.recordsOnPage(finger.controller.homePageIndex());
            return here.isEmpty() ? 0 : here.get(random.nextInt(here.size())).appWidgetId;
        }

        /** One thing the finger, the phone or a second finger does; says what. */
        String does(Random random) {
            WidgetCellRect where = cell(random.nextInt(4), random.nextInt(4));
            switch (random.nextInt(14)) {
                case 0: case 1: {
                    int id = anyOnPage(random);
                    if (held() != null || id == 0) return "-";
                    finger.editAndHold(id);
                    return "hold " + id;
                }
                case 2: {
                    int id = anyOnPage(random);
                    if (held() != null || id == 0) return "-";
                    finger.lift(id);
                    return "lift " + id;
                }
                case 3:
                    if (!finger.controller.canTakeAppDrop()) return "-";
                    drop = new HomeAppDrop(CAMERA, "Camera", new ColorDrawable(0xFF00FF00), 48);
                    float[] from = finger.screenCentreOf(where);
                    finger.controller.onAppDropStarted(drop, from[0], from[1]);
                    return "app " + where;
                case 4: case 5: case 6:
                    dock.under = random.nextInt(4) == 0;
                    if (held() instanceof HomeDrag.NewApp) {
                        float[] to = finger.screenCentreOf(where);
                        drop.follower().moveTo(to[0], to[1]);
                    } else {
                        finger.dragTo(where);
                    }
                    return (dock.under ? "over the Dock " : "move ") + where;
                case 7: {
                    if (held() == null) return "-";
                    int direction = random.nextBoolean() ? 1 : -1;
                    return "turn " + direction + (finger.controller.swipeDragPage(direction) ? "" : " (not)");
                }
                case 8:
                    redraws();
                    return "redraw";
                case 9: {
                    int id = anyOnPage(random);
                    if (id == 0 || finger.repository.records().size() < 3) return "-";
                    goes(id);
                    return "gone " + id;
                }
                case 10: {
                    int id = anyOnPage(random);
                    return "pick " + id + (finger.controller.pickIntoStack(id) ? "" : " (not)");
                }
                case 11:
                    if (random.nextBoolean()) return "Back " + finger.controller.onBackPressed();
                    finger.controller.closeInPlaceEditNow();
                    return "close";
                default:
                    boolean canceled = random.nextInt(3) == 0;
                    letGo(canceled);
                    return canceled ? "cancel" : "let go";
            }
        }

        /** What is on screen says the same as what is in the hand. */
        void agrees(String after) {
            bar.showsWhatIsSo(after);
            WidgetDropSettleTest.idle();
            HomeDrag held = held();
            HomeDrag.Item item = item();
            assertEquals(after + ": the Dock's gap", held != null && held.overDock, dock.hovering);
            assertEquals(after + ": the drag layer's picture", held instanceof HomeDrag.NewApp || item != null && item.lifted,
                finger.pane.widgetDragLayer().isLifted());
            assertEquals(after + ": the cell kept for the finger", item != null && item.lifted ? item.id : 0,
                (int) ReflectionHelpers.getField(finger.pane.grid(), "dragPinnedId"));
            int page = finger.controller.homePageIndex();
            for (LauncherWidgetRecord record : finger.repository.recordsOnPage(page)) {
                WidgetCellView cell = finger.pane.grid().cellForId(record.appWidgetId);
                String which = after + ": " + record.appWidgetId + " ";
                boolean carried = item != null && item.id == record.appWidgetId;
                boolean picked = item != null && item.stack != null && item.stack.contains(record.appWidgetId);
                assertEquals(which + "is in its place", carried && item.lifted || picked ? View.INVISIBLE : View.VISIBLE,
                    cell.getVisibility());
                if (carried && !item.lifted) {
                    assertEquals(which + "is under the finger", item.travelX(), cell.getTranslationX(), 0.5f);
                    assertEquals(which + "is under the finger", item.travelY(), cell.getTranslationY(), 0.5f);
                    assertEquals(which + "is drawn once", item.inOverlay ? 0f : 1f, cell.getAlpha(), 0f);
                } else if (held == null) {
                    assertEquals(which + "stands", 0f, cell.getTranslationX(), 0f);
                    assertEquals(which + "stands", 0f, cell.getTranslationY(), 0f);
                    assertEquals(which + "shows", 1f, cell.getAlpha(), 0f);
                }
            }
            if (held != null) return;
            assertFalse(after + ": no targets", overlayCarries());
            Rect ghost = finger.pane.widgetDragLayer().ghostBounds();
            assertNull(after + ": no place is outlined", ghost);
            List<Integer> empty = new ArrayList<>();
            for (int i = 0; i < finger.repository.pageCount(); i++) {
                if (finger.repository.recordsOnPage(i).isEmpty()) empty.add(i);
            }
            assertTrue(after + ": a page nobody uses stays: " + empty, empty.isEmpty());
        }

        private boolean overlayCarries() {
            LiftOverlay overlay = ReflectionHelpers.getField(finger.controller, "liftOverlay");
            return overlay != null && overlay.isCarrying();
        }
    }
}
