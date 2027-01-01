package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.termux.app.notice.AppNotice;
import com.termux.app.notice.AppNoticeHostView;

import static org.robolectric.Shadows.shadowOf;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * The two ways out of edit mode that the page's border tab offers: the tick keeps everything, the
 * cross puts the widgets back where the session found them — positions, sizes, pages and the page
 * count with them. Back and the swipe-away are unchanged, and still save.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetEditSessionExitTest {
    private static final int PANE_WIDTH = 600;
    private static final int PANE_HEIGHT = 800;

    @Test public void theTickClosesTheSessionAndKeepsTheMove() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        assertEquals(new WidgetCellRect(1, 0, 2, 1), fixture.repository.get(1).cell);

        fixture.pane.commitWidgetEdit();

        assertFalse(fixture.pane.widgetEditActive());
        assertEquals("the move stayed", new WidgetCellRect(1, 0, 2, 1),
            fixture.repository.get(1).cell);
        assertEquals(List.of(true, false), fixture.announced);
    }

    @Test public void theCrossPutsEveryMoveBack() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        assertEquals(new WidgetCellRect(1, 0, 2, 1), fixture.repository.get(1).cell);

        fixture.pane.discardWidgetEdit();

        assertFalse(fixture.pane.widgetEditActive());
        assertEquals("the widget is back where the session found it",
            new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertEquals(new WidgetCellRect(3, 4, 4, 5), fixture.repository.get(2).cell);
        assertEquals(List.of(true, false), fixture.announced);
    }

    @Test public void theCrossBringsAWidgetBackFromTheOtherPageAndRestoresTheCount() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.repository.trimEmptyPages();
        fixture.renderAndLayout();
        int pagesAtStart = fixture.repository.pageCount();
        assertEquals(1, pagesAtStart);
        fixture.controller.menuEditWidgets();
        fixture.layout();

        // The same crossing a finger makes, without the finger: a page past the last one, and the
        // widget carried onto it.
        assertEquals(1, fixture.repository.addPage());
        assertTrue(fixture.repository.putRecord(fixture.repository.get(1).withPage(1)));
        assertEquals(2, fixture.repository.pageCount());

        fixture.pane.discardWidgetEdit();

        assertEquals("the widget came back to its own page", 0, fixture.repository.get(1).page);
        assertEquals("and so did the page count", pagesAtStart, fixture.repository.pageCount());
    }

    /**
     * A page the user added by hand is part of the layout the session found, so the cross puts it
     * back as an empty page of theirs — not as an empty page the next trim takes away.
     */
    @Test public void theCrossPutsBackAPageAddedByHand() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        assertEquals(1, fixture.repository.addFreshPage());
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();

        // The widget is carried onto it, which spends its freshness.
        assertTrue(fixture.repository.putRecord(fixture.repository.get(1).withPage(1)));
        assertTrue(fixture.repository.freshPages().isEmpty());

        fixture.pane.discardWidgetEdit();

        assertEquals(0, fixture.repository.get(1).page);
        assertEquals(2, fixture.repository.pageCount());
        assertEquals("the empty page is the user's again",
            java.util.Collections.singleton(1), fixture.repository.freshPages());
        fixture.repository.trimEmptyPages();
        assertEquals(2, fixture.repository.pageCount());
    }

    @Test public void backStillSaves() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));

        assertTrue(fixture.controller.onBackPressed());

        assertFalse(fixture.pane.widgetEditActive());
        assertEquals("back is still a save", new WidgetCellRect(1, 0, 2, 1),
            fixture.repository.get(1).cell);
    }

    @Test public void aWidgetBinnedDuringTheSessionIsNotBroughtBack() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        // The bin hands the widget to Android at once; nothing here still holds it.
        assertTrue(fixture.repository.removeRecord(2));

        fixture.pane.discardWidgetEdit();

        assertEquals(1, fixture.repository.records().size());
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
    }

    /** And the page that widget was the last thing on does not come back with the count either. */
    @Test public void theCrossDoesNotBringBackThePageABinnedWidgetOwned() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(0, 0, 1, 1), 1);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        assertEquals(2, fixture.repository.pageCount());

        assertTrue(fixture.repository.removeRecord(2));
        fixture.pane.discardWidgetEdit();

        assertEquals(1, fixture.repository.pageCount());
        assertEquals(0, fixture.repository.get(1).page);
    }

    // The edit bar's Undo and Revert (#506): both keep the session open, and the bar's count follows.

    @Test public void undoPutsBackOnlyTheLastChangeAndEditingGoesOn() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        assertEquals(0, fixture.pane.widgetEditChanges());
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(1, 0, 2, 1), new WidgetCellRect(2, 0, 3, 1));
        fixture.layout();
        assertEquals(2, fixture.pane.widgetEditChanges());

        fixture.pane.undoWidgetEdit();

        assertTrue("still editing", fixture.pane.widgetEditActive());
        assertEquals(new WidgetCellRect(1, 0, 2, 1), fixture.repository.get(1).cell);
        assertEquals(1, fixture.pane.widgetEditChanges());
    }

    @Test public void revertPutsEverythingBackAndEditingGoesOn() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(1, 0, 2, 1), new WidgetCellRect(2, 0, 3, 1));
        fixture.layout();

        fixture.pane.revertWidgetEdit();

        assertTrue("still editing", fixture.pane.widgetEditActive());
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertEquals(0, fixture.pane.widgetEditChanges());
        assertEquals("the host heard the session open, and nothing more", List.of(true),
            fixture.announced);
    }

    @Test public void aPressThatMovesNothingIsNotAChange() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetTo(new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(0, 0, 1, 1));
        assertEquals(0, fixture.pane.widgetEditChanges());
    }

    /** The edit bar's bin takes only the selected widget; its neighbour stays where it was. */
    @Test public void theBinRemovesOnlyThisWidget() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        assertTrue("a widget is selected, so the bar offers its bin",
            fixture.pane.widgetEditSelected());

        fixture.pane.removeWidgetFromEdit();

        assertEquals(1, fixture.repository.records().size());
        assertEquals(new WidgetCellRect(3, 4, 4, 5), fixture.repository.get(2).cell);
    }

    // Letting go of a carried widget on the edit bar's bin.

    @Test public void aWidgetLetGoOnTheBinLeavesHomeAndItsUndoPutsItBack() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();

        fixture.dragWidgetToBin(new WidgetCellRect(0, 0, 1, 1));
        fixture.idle(0);

        assertNull("the widget left Home", fixture.repository.get(1));
        assertFalse("and the session closed", fixture.pane.widgetEditActive());
        assertEquals("the bin was lit under it, and put out", List.of(true, false),
            fixture.binLit);

        fixture.tapTheNotice();
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        fixture.idle(10_000);
        assertEquals("a widget back on Home keeps its Android id", List.of(),
            fixture.platform.deleted);
    }

    @Test public void aBinnedWidgetGoesBackToAndroidOnceItsUndoIsOver() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();

        fixture.dragWidgetToBin(new WidgetCellRect(0, 0, 1, 1));
        fixture.idle(WidgetPaneController.GIVE_BACK_AFTER_MS + 1_000);

        assertEquals(List.of(1), fixture.platform.deleted);
    }

    /** Taken off Home, put back by the notice, then taken off on the edit page: the first removal's end is not the second's. */
    @Test public void aWidgetBinnedAgainOnTheEditPageOutlivesTheFirstRemovalsEnd() {
        for (boolean rebuilt : new boolean[] {false, true}) {
            Fixture fixture = new Fixture();
            fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
            fixture.renderAndLayout();
            fixture.controller.menuEditWidgets();
            fixture.layout();
            fixture.dragWidgetToBin(new WidgetCellRect(0, 0, 1, 1));
            fixture.idle(0);
            fixture.tapTheNotice();
            com.termux.app.journal.EditJournal visit = new com.termux.app.journal.EditJournal();
            fixture.controller.thingProvider().attach(visit);
            org.robolectric.util.ReflectionHelpers.callInstanceMethod(fixture.controller, "removeThing",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, 1));
            assertNull(fixture.repository.get(1));

            if (rebuilt) {
                fixture.controller.thingProvider().park();
                fixture.controller.thingProvider().attach(null);
                fixture.controller.destroy();
                assertEquals("the next window's visit may bring it back", List.of(), fixture.platform.deleted);
                new Fixture().controller.dropParkedEdits();
                continue;
            }
            fixture.idle(WidgetPaneController.GIVE_BACK_AFTER_MS + 1_000);
            assertTrue(visit.undo());
            assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
            assertEquals(List.of(), fixture.platform.deleted);
        }
    }

    /** The second notice waits for the first to leave, and its Undo is good for as long as it shows. */
    @Test public void theUndoOfASecondRemovalOutlivesItsWaitBehindTheFirst() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetToBin(new WidgetCellRect(0, 0, 1, 1));
        fixture.idle(1_500);
        fixture.layout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.dragWidgetToBin(new WidgetCellRect(3, 4, 4, 5));
        fixture.idle(6_500);
        assertNull(fixture.repository.get(2));

        fixture.tapTheNotice();

        assertEquals(new WidgetCellRect(3, 4, 4, 5), fixture.repository.get(2).cell);
        assertEquals("only the first one is Android's again", List.of(1),
            fixture.platform.deleted);
    }

    /** The bar comes up under the finger that holds a widget at the page's foot. */
    @Test public void aWidgetPickedUpWhereTheBinComesUpStaysOnHome() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        Rect at = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        fixture.binTop = at.top;

        fixture.dispatch(MotionEvent.ACTION_DOWN, at.centerX(), at.centerY(), 0L);
        fixture.dispatch(MotionEvent.ACTION_MOVE, at.centerX() + 3, at.centerY(), 20L);
        fixture.dispatch(MotionEvent.ACTION_UP, at.centerX() + 3, at.centerY(), 40L);
        fixture.idle(0);

        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertTrue("still selected", fixture.pane.widgetEditActive());
    }

    /** The first move can come before the bar is laid out, when its bin answers for nothing yet. */
    @Test public void aMoveReadBeforeTheBarIsLaidOutDoesNotPutTheBinOnOffer() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        Rect at = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));

        fixture.dispatch(MotionEvent.ACTION_DOWN, at.centerX(), at.centerY(), 0L);
        fixture.dispatch(MotionEvent.ACTION_MOVE, at.centerX() + 3, at.centerY(), 20L);
        fixture.binTop = at.top;
        fixture.dispatch(MotionEvent.ACTION_MOVE, at.centerX() + 4, at.centerY(), 40L);
        fixture.dispatch(MotionEvent.ACTION_UP, at.centerX() + 4, at.centerY(), 60L);
        fixture.idle(0);

        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
    }

    /** A second finger's swipe turns the page while the widget is over the bin. */
    @Test public void aPageTurnedOverTheBinBringsTheWidgetBackWhole() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(0, 0, 1, 1), 1);
        // Page 0 keeps a widget, so it stays when this one leaves it.
        fixture.put(3, new WidgetCellRect(3, 4, 4, 5), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        Rect start = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        Rect end = fixture.paneBounds(new WidgetCellRect(2, 0, 3, 1));

        fixture.dispatch(MotionEvent.ACTION_DOWN, start.centerX(), start.centerY(), 0L);
        fixture.dispatch(MotionEvent.ACTION_MOVE, Fixture.BIN_X, Fixture.BIN_Y, 20L);
        assertTrue(fixture.controller.swipeDragPage(1));
        fixture.layout();
        fixture.dispatch(MotionEvent.ACTION_MOVE, end.centerX(), end.centerY(), 40L);
        fixture.dispatch(MotionEvent.ACTION_UP, end.centerX(), end.centerY(), 60L);
        fixture.idle(1_000);
        fixture.layout();

        assertEquals(1, fixture.repository.get(1).page);
        View cell = fixture.pane.grid().cellForId(1);
        assertEquals(1f, cell.getAlpha(), 0f);
        assertEquals(1f, cell.getScaleX(), 0f);
        assertFalse("the bin is out", fixture.binLit.get(fixture.binLit.size() - 1));
    }

    @Test public void aWidgetOnlyCarriedAcrossTheBinLandsWhereItIsLetGo() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        Rect start = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        Rect end = fixture.paneBounds(new WidgetCellRect(2, 0, 3, 1));

        fixture.dispatch(MotionEvent.ACTION_DOWN, start.centerX(), start.centerY(), 0L);
        fixture.dispatch(MotionEvent.ACTION_MOVE, Fixture.BIN_X, Fixture.BIN_Y, 20L);
        assertEquals("the bin shows through the widget over it", 0f,
            fixture.pane.grid().cellForId(1).getAlpha(), 0f);
        fixture.dispatch(MotionEvent.ACTION_MOVE, end.centerX(), end.centerY(), 40L);
        fixture.dispatch(MotionEvent.ACTION_UP, end.centerX(), end.centerY(), 60L);
        fixture.idle(0);

        assertEquals(new WidgetCellRect(2, 0, 3, 1), fixture.repository.get(1).cell);
        assertEquals(1f, fixture.pane.grid().cellForId(1).getAlpha(), 0f);
        assertEquals(List.of(true, false), fixture.binLit);
    }

    /** The bin is the carried widget's on whatever page it has been carried to. */
    @Test public void aWidgetCarriedToAnotherPageCanStillBeLetGoOnTheBin() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.put(2, new WidgetCellRect(0, 0, 1, 1), 1);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        Rect start = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));

        fixture.dispatch(MotionEvent.ACTION_DOWN, start.centerX(), start.centerY(), 0L);
        fixture.dispatch(MotionEvent.ACTION_MOVE, PANE_WIDTH - 2, start.centerY(), 20L);
        fixture.idle(WidgetPaneController.EDGE_FLIP_DELAY_MS + 50);
        fixture.layout();
        assertEquals("the page turned under it", 1, fixture.controller.currentPage());
        assertEquals("and the bar's bin is still its own", 1, fixture.pane.widgetEditSelection());
        fixture.dispatch(MotionEvent.ACTION_MOVE, Fixture.BIN_X, Fixture.BIN_Y, 40L);
        fixture.dispatch(MotionEvent.ACTION_UP, Fixture.BIN_X, Fixture.BIN_Y, 60L);
        fixture.idle(0);

        assertNull(fixture.repository.get(1));
        assertEquals(1, fixture.repository.records().size());
    }

    /** A Terminal widget with something running asks first; until the answer it is in its cell. */
    @Test public void aWidgetThatAsksFirstWaitsInItsCell() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1), 0);
        fixture.renderAndLayout();
        fixture.controller.menuEditWidgets();
        fixture.layout();
        fixture.asksFirst = true;

        fixture.dragWidgetToBin(new WidgetCellRect(0, 0, 1, 1));
        fixture.idle(0);
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        View cell = fixture.pane.grid().cellForId(1);
        assertEquals(View.VISIBLE, cell.getVisibility());
        assertEquals(1f, cell.getAlpha(), 0f);

        fixture.agree.run();
        fixture.idle(0);
        assertNull(fixture.repository.get(1));
        assertFalse(fixture.pane.widgetEditActive());
    }

    private static final class Fixture {
        /** A finger on the bin of the stand-in bar, below the grid's cells. */
        static final float BIN_X = 300f, BIN_Y = 795f;
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final LauncherWidgetRepository repository;
        final LauncherWidgetHostController widgets;
        final WidgetTestFixtures.Platform platform;
        final List<Boolean> binLit = new ArrayList<>();
        float binTop = BIN_Y;
        boolean asksFirst;
        Runnable agree;
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        final List<Boolean> announced = new ArrayList<>();

        Fixture() {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            repository = WidgetTestFixtures.repository();
            platform = new WidgetTestFixtures.Platform(activity);
            widgets = new LauncherWidgetHostController(activity, repository, platform);
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public void onWidgetEditSessionChanged(boolean editing) {
                    announced.add(editing);
                }
                @Override public void confirmWidgetRemoval(int appWidgetId, Runnable remove) {
                    if (asksFirst) agree = remove;
                    else remove.run();
                }
            });
            pane.setWidgetBin(new WidgetPaneView.WidgetBin() {
                @Override public boolean isOver(float rawX, float rawY) { return rawY >= binTop; }
                @Override public void light(boolean lit, boolean animate) { binLit.add(lit); }
                @Override public int barTopOnScreen() { return Integer.MAX_VALUE; }
            });
        }

        void put(int appWidgetId, WidgetCellRect cell, int page) {
            while (repository.pageCount() <= page) assertTrue(repository.addPage() >= 0);
            assertTrue(repository.putRecord(new LauncherWidgetRecord(appWidgetId,
                WidgetTestFixtures.PROVIDER, 0, LauncherWidgetRecord.State.PROVIDER_MISSING,
                cell, page, new Bundle(), null)));
        }

        void renderAndLayout() {
            controller.onWidgetRepositoryChanged(
                LauncherWidgetHostController.AddResult.IGNORED);
            layout();
        }

        void layout() {
            pane.measure(View.MeasureSpec.makeMeasureSpec(PANE_WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(PANE_HEIGHT, View.MeasureSpec.EXACTLY));
            pane.layout(0, 0, PANE_WIDTH, PANE_HEIGHT);
        }

        Rect paneBounds(WidgetCellRect cell) {
            Rect bounds = pane.grid().metrics().boundsFor(cell);
            bounds.offset(pane.grid().getLeft(), pane.grid().getTop());
            return bounds;
        }

        /** A whole move drag on the selected widget, through the chrome that carries it. */
        void dragWidgetTo(WidgetCellRect from, WidgetCellRect to) {
            Rect start = paneBounds(from);
            Rect end = paneBounds(to);
            dispatch(MotionEvent.ACTION_DOWN, start.centerX(), start.centerY(), 0L);
            dispatch(MotionEvent.ACTION_MOVE, end.centerX(), end.centerY(), 20L);
            dispatch(MotionEvent.ACTION_UP, end.centerX(), end.centerY(), 40L);
        }

        void dragWidgetToBin(WidgetCellRect from) {
            Rect start = paneBounds(from);
            dispatch(MotionEvent.ACTION_DOWN, start.centerX(), start.centerY(), 0L);
            dispatch(MotionEvent.ACTION_MOVE, BIN_X, BIN_Y, 20L);
            dispatch(MotionEvent.ACTION_UP, BIN_X, BIN_Y, 40L);
        }

        void idle(long ms) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
        }

        void tapTheNotice() {
            AppNoticeHostView notice = AppNotice.hostFor(activity);
            long now = SystemClock.uptimeMillis();
            for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
                MotionEvent event = MotionEvent.obtain(now, now, action, 10f, 10f, 0);
                notice.onTouchEvent(event);
                event.recycle();
            }
            idle(0);
        }

        void dispatch(int action, float x, float y, long time) {
            MotionEvent event = MotionEvent.obtain(0L, time, action, x, y, 0);
            pane.widgetEditOverlay().dispatchTouchEvent(event);
            event.recycle();
        }
    }
}
