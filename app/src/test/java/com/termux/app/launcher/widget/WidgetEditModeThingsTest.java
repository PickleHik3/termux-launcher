package com.termux.app.launcher.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.app.journal.EditJournal;
import com.termux.app.journal.StepStack;
import com.termux.app.launcher.widget.builtin.BuiltinWidgetKind;
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Home's widgets as one edit mode's things, through the real pane controller's provider (the
 * controller builds under Robolectric, as the other pane tests build it): built-in widgets are
 * things like any other, the layout lock holds, every change is one step of the one journal, a
 * resize taken away writes nothing, each widget has its own card, a removal is heard once it is
 * agreed, and a rebuilt window keeps the widgets' steps.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.S, application = Application.class)
public class WidgetEditModeThingsTest {
    private static final int PANE_WIDTH = 600;
    private static final int PANE_HEIGHT = 800;

    @Test public void builtinWidgetIsEditable() {
        Fixture fixture = new Fixture();
        int clock = fixture.repository.allocateBuiltinId();
        assertTrue("a built-in's id is negative", clock < 0);
        assertTrue(fixture.repository.putRecord(LauncherWidgetRecord.builtin(clock, "clock",
            new WidgetCellRect(0, 0, 2, 1), 0, new Bundle())));
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();

        Thing thing = fixture.provider().find(ThingIds.widget(clock));
        assertNotNull("widget:-1 is a thing", thing);
        assertNotNull("a press on it finds it", fixture.provider().hitTest(
            thing.onScreen().left + 4, thing.onScreen().top + 4));
        fixture.select(clock);
        assertTrue("selected: its ring and handles are up", fixture.pane.widgetEditActive());
        ThingCard card = fixture.provider().card(thing);
        assertNotNull("its card opens", card);
        View head = card.build(fixture.activity, thing);
        card.shown(thing);
        assertEquals(thing.label, title(head).getText().toString());

        fixture.moveTo(clock, new WidgetCellRect(0, 0, 2, 1), new WidgetCellRect(0, 2, 2, 3));
        assertEquals("it moves", new WidgetCellRect(0, 2, 2, 3), fixture.repository.get(clock).cell);
        fixture.sizeRightTo(clock, 3, false);
        assertEquals("it sizes", new WidgetCellRect(0, 2, 3, 3), fixture.repository.get(clock).cell);
        assertEquals("two steps in the one Undo", 2, journal.size());
    }

    @Test public void aBuiltinsCardOffersOpacityAndAnAppWidgetsHasNone() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        int glance = fixture.addBuiltin("glance", new WidgetCellRect(0, 2, 2, 3), null);
        int bareClock = fixture.addBuiltin("clock", new WidgetCellRect(2, 0, 4, 1), "bare");
        int solidClock = fixture.addBuiltin("clock", new WidgetCellRect(2, 2, 4, 3), "off");
        fixture.put(1, new WidgetCellRect(3, 4, 4, 5));
        fixture.renderAndLayout();
        fixture.open();

        View row = glassRow(fixture.cardOf(clock));
        assertEquals("a Clock with glass shows it", View.VISIBLE, row.getVisibility());
        for (int id : new int[] {glance, bareClock, solidClock, 1}) {
            assertEquals("no slider on " + id, View.GONE, glassRow(fixture.cardOf(id)).getVisibility());
        }
    }

    @Test public void theCardsSliderGivesOneWidgetItsOwnOpacityAndTheMarkerGivesItBack() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        int calendar = fixture.addBuiltin("calendar", new WidgetCellRect(0, 2, 2, 3), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        ViewGroup opacity = glassRow(fixture.cardOf(clock));

        assertFalse("it follows the Look until moved", marker(opacity).isClickable());
        assertNull(fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));

        fixture.drag(slider(opacity), 40);
        assertEquals("its own Opacity is stored on its record", "40",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertNull("the neighbour follows the Look",
            fixture.repository.get(calendar).sizeOptions().getString("glass_opacity"));
        assertNull("there is no Blur to hold", fixture.repository.get(clock).sizeOptions().getString("glass_blur"));
        assertTrue("a filled marker offers the way back", marker(opacity).isClickable());
        assertEquals("one drag is one step", 1, journal.size());

        marker(opacity).performClick();
        assertNull("the marker puts Opacity back on the Look",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    @Test public void theCardShowsTheLooksNumberBeforeTheWidgetsViewIsUpAndNotAShippedOne() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.open();
        // No render, no view: the row still reads the Look from the store.
        ViewGroup opacity = glassRow(fixture.cardOf(clock));
        assertEquals(View.VISIBLE, opacity.getVisibility());
        assertNotNull(slider(opacity));
    }

    @Test public void undoAndRevertTakeAWidgetsOwnGlassBackLikeAnyStep() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        ViewGroup row = glassRow(fixture.cardOf(clock));
        fixture.drag(slider(row), 30);
        fixture.drag(slider(row), 70);
        assertEquals("70", fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(2, journal.size());

        journal.undo();
        assertEquals("Undo takes the last drag back", "30",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertNull("Revert takes it back to following",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    @Test public void aDragOfTheSliderTellsEditModeSoItsUndoEnablesAndTakesTheDragBack() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        int[] heard = {0};
        fixture.provider().listen(() -> heard[0]++);
        android.widget.SeekBar slider = slider(glassRow(fixture.cardOf(clock)));
        heard[0] = 0;

        // The slider's own lift: down, a move, up.
        fixture.drag(slider, 40);

        assertTrue("edit mode was told, so its bar's Undo enables", heard[0] > 0);
        assertTrue(journal.canUndo());
        assertEquals("one drag, one step", 1, journal.size());
        assertTrue(journal.undo());
        assertNull("Undo restores the value before the drag",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    /** The widget view's own Opacity now ("" while it follows the Look). */
    private static String shownOpacity(@NonNull View root) {
        com.termux.app.launcher.widget.builtin.BuiltinWidgetView view = builtinViewIn(root);
        assertNotNull(view);
        String held = view.config().getString("glass_opacity");
        return held == null ? "" : held;
    }

    @Nullable
    private static com.termux.app.launcher.widget.builtin.BuiltinWidgetView builtinViewIn(@NonNull View view) {
        if (view instanceof com.termux.app.launcher.widget.builtin.BuiltinWidgetView) {
            return (com.termux.app.launcher.widget.builtin.BuiltinWidgetView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            com.termux.app.launcher.widget.builtin.BuiltinWidgetView found =
                builtinViewIn(((ViewGroup) view).getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }

    private static void pauseFor(long ms) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
    }

    @Before public void seedPacing() {
        // Robolectric reports no RAM, which reads as a weak phone: the pace is seeded, not left to that.
        com.termux.app.editmode.SliderPacing.seedForTest(true);
    }

    @After public void resetPacing() {
        com.termux.app.editmode.SliderPacing.resetForTest();
    }

    @Test public void theOwnOpacityPreviewWaitsForAPauseAndTheLiftCommitsOnce() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        android.widget.SeekBar slider = slider(glassRow(fixture.cardOf(clock)));
        android.widget.SeekBar.OnSeekBarChangeListener listener =
            Shadows.shadowOf(slider).getOnSeekBarChangeListener();

        listener.onStartTrackingTouch(slider);
        for (int progress = 30; progress <= 45; progress++) {
            listener.onProgressChanged(slider, progress, true);
            pauseFor(16);
        }
        assertEquals("no tick re-dressed the widget", "", shownOpacity(fixture.pane));
        pauseFor(200);
        assertEquals("the pause re-dressed it once, with the last tick", "45", shownOpacity(fixture.pane));
        assertNull("nothing is stored before the lift",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        listener.onProgressChanged(slider, 50, true);
        listener.onStopTrackingTouch(slider);
        assertEquals("the lift commits the last value once", "50",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(1, journal.size());
        pauseFor(500);
        assertEquals("nothing fires after the lift", "50",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals("50", shownOpacity(fixture.pane));
    }

    @Test public void theOwnOpacityPreviewFollowsEveryTickOnAFastPhone() {
        com.termux.app.editmode.SliderPacing.seedForTest(false);
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        android.widget.SeekBar slider = slider(glassRow(fixture.cardOf(clock)));
        android.widget.SeekBar.OnSeekBarChangeListener listener =
            Shadows.shadowOf(slider).getOnSeekBarChangeListener();

        listener.onStartTrackingTouch(slider);
        listener.onProgressChanged(slider, 30, true);
        assertEquals("a tick re-dressed the widget at once", "30", shownOpacity(fixture.pane));
        listener.onProgressChanged(slider, 31, true);
        assertEquals("31", shownOpacity(fixture.pane));
        assertNull("nothing is stored before the lift",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        listener.onStopTrackingTouch(slider);
        assertEquals("the lift commits the last value once", "31",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(1, journal.size());
    }

    @Test public void aWidgetCardReleasedMidDragFiresNoPreviewAfterwards() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        fixture.open();
        android.widget.SeekBar slider = slider(glassRow(fixture.cardOf(clock)));
        android.widget.SeekBar.OnSeekBarChangeListener listener =
            Shadows.shadowOf(slider).getOnSeekBarChangeListener();
        listener.onStartTrackingTouch(slider);
        listener.onProgressChanged(slider, 33, true);
        fixture.cards.get(clock).released();
        pauseFor(500);
        assertEquals("nothing re-dressed the widget after the card went", "", shownOpacity(fixture.pane));
    }

    @Test public void aLookPickedEverywherePutsEveryWidgetBackAsOneStep() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        fixture.drag(slider(glassRow(fixture.cardOf(clock))), 55);
        assertTrue("the provider says a pick would clear it", fixture.provider().holdsOwnLook());

        int steps = journal.size();
        fixture.provider().lookPicked();
        assertNull(fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertFalse(fixture.provider().holdsOwnLook());
        assertEquals("one step more", steps + 1, journal.size());
        journal.undo();
        assertEquals("Undo puts it back", "55",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    @Test public void aLookPickedFirstInAVisitIsTakenBackByRevert() {
        Fixture fixture = new Fixture();
        Bundle own = new Bundle();
        own.putString("glass_opacity", "35");
        int clock = fixture.addBuiltinWith(own, new WidgetCellRect(0, 0, 2, 1));
        fixture.renderAndLayout();
        // Own glass from an earlier visit; this visit's first change is the Look pick, with no
        // widget selected and no drag before it.
        EditJournal journal = fixture.open();
        fixture.provider().lookPicked();
        assertNull(fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertEquals("Revert brings the widget's own Opacity back", "35",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    @Test public void aConfirmedLookPickIsOneUndoWithTheLooksStepNotTwo() {
        Fixture fixture = new Fixture();
        Bundle own = new Bundle();
        own.putString("glass_opacity", "35");
        int clock = fixture.addBuiltinWith(own, new WidgetCellRect(0, 0, 2, 1));
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        // The looks domain's step, as EditSession.pick records it, then the widgets going back.
        java.util.List<Long> looksSteps = new java.util.ArrayList<>();
        java.util.List<String> order = new java.util.ArrayList<>();
        EditJournal.Domain looks = new EditJournal.Domain() {
            @Override public String id() { return EditJournal.DOMAIN_LOOKS; }
            @Override public boolean hasStep(long token) { return looksSteps.contains(token); }
            @Override public boolean undoLast() {
                order.add("looks back, widget holds "
                    + fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
                looksSteps.clear();
                return true;
            }
            @Override public boolean revertAsStep() { return true; }
            @Override public boolean revertAll() { return true; }
            @Override public void forget(long token) { looksSteps.remove(Long.valueOf(token)); }
            @Override public boolean survivesRebuild() { return true; }
        };
        journal.register(looks);

        journal.grouped(() -> {
            looksSteps.add(1L);
            journal.recorded(looks, 1L);
            fixture.provider().lookPicked();
        });
        assertEquals("two domains' steps", 2, journal.size());

        assertTrue(journal.undo());
        assertEquals("one Undo took both", 0, journal.size());
        assertEquals("35", fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals("the Look went back only once the widget was back too",
            java.util.Collections.singletonList("looks back, widget holds 35"), order);
    }

    @Test public void aWidgetIsCarriedOnlyAfterAHold() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        fixture.open();
        assertTrue("early travel moves nothing", fixture.provider().carriesOnHold(
            fixture.provider().find(ThingIds.widget(1))));
    }

    @Test public void sharedEditorHonorsLayoutLock() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        com.termux.app.launcher.home.HomeSettings.setLayoutLocked(fixture.activity, true);
        EditJournal journal = fixture.open();
        fixture.select(1);
        // A hold opens no menu in edit mode, so the notice names Settings there.
        String locked = fixture.activity.getString(com.termux.R.string.home_layout_locked_refusal_editing);

        Thing thing = fixture.provider().find(ThingIds.widget(1));
        Rect from = fixture.screenBounds(new WidgetCellRect(0, 0, 1, 1));
        assertFalse("no move", fixture.provider().beginMove(thing, from.centerX(), from.centerY()));
        assertEquals("the lock says so", locked, fixture.noticeText());
        assertTrue("and the widget stays selected", fixture.pane.widgetEditActive());
        assertFalse("no size", fixture.provider().beginSize(
            new ThingProvider.Handle(thing.id, WidgetEditPolicy.Handle.RIGHT.name()), from.right, from.centerY()));
        View head = fixture.provider().card(thing).build(fixture.activity, thing);
        bin(head).performClick();
        assertNull("no removal asked", fixture.pendingRemoval);
        assertNotNull("the widget stays", fixture.repository.get(1));
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertEquals(0, journal.size());

        fixture.controller.unlockLayout();
        assertTrue("unlocked, it moves", fixture.provider().beginMove(thing, from.centerX(), from.centerY()));
        assertFalse("and stays unlocked at the next start",
            com.termux.app.launcher.home.HomeSettings.isLayoutLocked(fixture.activity));
    }

    /** Edit mode's touch owner reads the gestures: the frame round the selected widget lets every press through to it. */
    @Test public void theEditFrameTakesNoTouchWhileEditModeIsOpen() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        fixture.open();
        fixture.select(1);
        Rect widget = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        Rect bare = fixture.paneBounds(new WidgetCellRect(3, 4, 4, 5));
        assertFalse("a press on the widget", pressesFrame(fixture, widget));
        assertFalse("a press beside it", pressesFrame(fixture, bare));
        assertFalse(fixture.pane.widgetEditOverlay().isClickable());
        assertTrue("the widget stays selected", fixture.pane.widgetEditActive());

        fixture.provider().attach(null);
        long now = android.os.SystemClock.uptimeMillis();
        fixture.paneEvent(MotionEvent.ACTION_DOWN, widget.centerX(), widget.centerY(), now, 0L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            android.view.ViewConfiguration.getLongPressTimeout() + 100, TimeUnit.MILLISECONDS);
        fixture.paneEvent(MotionEvent.ACTION_UP, widget.centerX(), widget.centerY(), now, 20L);
        assertTrue("held, it is edited in place", fixture.pane.widgetEditActive());
        assertTrue("outside edit mode the frame is the one that is pressed", fixture.pane.widgetEditOverlay().isClickable());
        assertTrue(pressesFrame(fixture, bare));
        assertFalse("and a press beside the widget ends its edit", fixture.pane.widgetEditActive());
    }

    private static boolean pressesFrame(Fixture fixture, Rect at) {
        MotionEvent down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, at.centerX(), at.centerY(), 0);
        boolean taken = fixture.pane.widgetEditOverlay().onTouchEvent(down);
        down.recycle();
        return taken;
    }

    /** Settings locks the layout while a widget is being edited behind it: the edit closes, its changes kept. */
    @Test public void lockingTheLayoutClosesAnEditUnderWay() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        fixture.open();
        fixture.select(1);
        fixture.controller.onLayoutLockChanged();
        assertTrue("not locked, the edit stays", fixture.pane.widgetEditActive());
        com.termux.app.launcher.home.HomeSettings.setLayoutLocked(fixture.activity, true);
        fixture.controller.onLayoutLockChanged();
        assertFalse(fixture.pane.widgetEditActive());
    }

    @Test public void aHoldOnAWidgetEditsItInPlace() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.put(2, new WidgetCellRect(3, 4, 4, 5));
        fixture.renderAndLayout();
        Rect home = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        // Outside edit mode: the hold picks the widget up where it stands; edit mode stays shut.
        long downTime = android.os.SystemClock.uptimeMillis();
        fixture.paneEvent(MotionEvent.ACTION_DOWN, home.centerX(), home.centerY(), downTime, 0L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            android.view.ViewConfiguration.getLongPressTimeout() + 100, TimeUnit.MILLISECONDS);
        assertEquals("the hold opened no edit mode", 0, fixture.editModeOpens);
        assertNull("no edit mode journal", fixture.journal);
        assertTrue("the widget's own session is up", fixture.pane.widgetEditActive());
        assertTrue("the host put the edit bar up", fixture.sessionShown);
        fixture.paneEvent(MotionEvent.ACTION_MOVE, home.centerX() + home.width(), home.centerY(), downTime, 60L);
        fixture.paneEvent(MotionEvent.ACTION_MOVE, home.centerX() + home.width() + 4, home.centerY(), downTime, 80L);
        fixture.paneEvent(MotionEvent.ACTION_UP, home.centerX() + home.width() + 4, home.centerY(), downTime, 100L);
        WidgetCellRect dropped = fixture.repository.get(1).cell;
        assertTrue("the drop moved it", dropped.left >= 1);
        assertTrue("its handles stay up after the drop", fixture.pane.widgetEditActive());

        assertEquals("one step", 1, fixture.pane.widgetEditChanges());
        fixture.pane.undoWidgetEdit();
        assertEquals("Undo puts the cell back", new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);

        // A press on empty page ends the session, keeping what it did.
        fixture.layout();
        Rect free = fixture.paneBounds(new WidgetCellRect(0, 3, 1, 4));
        long tap = android.os.SystemClock.uptimeMillis();
        fixture.paneEvent(MotionEvent.ACTION_DOWN, free.centerX(), free.centerY(), tap, 0L);
        fixture.paneEvent(MotionEvent.ACTION_UP, free.centerX(), free.centerY(), tap, 40L);
        assertFalse("a tap away closes it", fixture.pane.widgetEditActive());
        assertEquals("still no edit mode", 0, fixture.editModeOpens);
    }

    /**
     * The activity's Back order sees an in-place session and Back keeps its edit, like Done; a
     * close from outside (Home on Home, leaving the screen) does the same at once.
     */
    @Test public void backAndACloseFromOutsideKeepAnInPlaceEdit() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        assertFalse("nothing open", fixture.controller.inPlaceEditOpen());
        Rect home = fixture.paneBounds(new WidgetCellRect(0, 0, 1, 1));
        long downTime = android.os.SystemClock.uptimeMillis();
        fixture.paneEvent(MotionEvent.ACTION_DOWN, home.centerX(), home.centerY(), downTime, 0L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            android.view.ViewConfiguration.getLongPressTimeout() + 100, TimeUnit.MILLISECONDS);
        fixture.paneEvent(MotionEvent.ACTION_MOVE, home.centerX() + home.width(), home.centerY(), downTime, 60L);
        fixture.paneEvent(MotionEvent.ACTION_MOVE, home.centerX() + home.width() + 4, home.centerY(), downTime, 80L);
        fixture.paneEvent(MotionEvent.ACTION_UP, home.centerX() + home.width() + 4, home.centerY(), downTime, 100L);
        WidgetCellRect moved = fixture.repository.get(1).cell;
        assertTrue("the Back order sees the session", fixture.controller.inPlaceEditOpen());
        assertTrue("Back is taken", fixture.controller.onBackPressed());
        assertFalse("Back closed it", fixture.pane.widgetEditActive());
        assertFalse(fixture.controller.inPlaceEditOpen());
        assertFalse("the edit bar went down", fixture.sessionShown);
        assertEquals("Back kept the move", moved, fixture.repository.get(1).cell);

        fixture.layout();
        Rect now = fixture.paneBounds(moved);
        long again = android.os.SystemClock.uptimeMillis();
        fixture.paneEvent(MotionEvent.ACTION_DOWN, now.centerX(), now.centerY(), again, 0L);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(
            android.view.ViewConfiguration.getLongPressTimeout() + 100, TimeUnit.MILLISECONDS);
        fixture.paneEvent(MotionEvent.ACTION_UP, now.centerX(), now.centerY(), again,
            android.view.ViewConfiguration.getLongPressTimeout() + 150L);
        assertTrue(fixture.controller.inPlaceEditOpen());
        fixture.controller.closeInPlaceEditNow();
        assertFalse("a close from outside ends it", fixture.controller.inPlaceEditOpen());
        assertEquals("and keeps the layout", moved, fixture.repository.get(1).cell);
    }

    /** The palette's preview over Home: the selected widget wears no handles meanwhile, and gets them back. */
    @Test public void aCoveredWidgetWearsNoHandlesUntilItIsClearAgain() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        fixture.open();
        Selection selection = new Selection();
        selection.select(ThingIds.widget(1));
        fixture.provider().selectionChanged(selection);
        assertTrue(fixture.pane.widgetEditOverlay().isShowing());

        selection.cover(true);
        fixture.provider().selectionChanged(selection);
        assertFalse(fixture.pane.widgetEditOverlay().isShowing());

        selection.cover(false);
        fixture.provider().selectionChanged(selection);
        assertTrue(fixture.pane.widgetEditOverlay().isShowing());
    }

    @Test public void canceledSharedResizeDoesNotCommit() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.put(2, new WidgetCellRect(1, 0, 2, 1));
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        fixture.select(1);
        Rect before = fixture.pane.widgetEditOverlay().frameBounds();

        fixture.sizeRightTo(1, 2, true);

        assertEquals("no size written", new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertEquals("the neighbour stays", new WidgetCellRect(1, 0, 2, 1), fixture.repository.get(2).cell);
        WidgetCellView neighbour = fixture.pane.grid().cellForId(2);
        assertEquals("its preview went back", 0f, neighbour.getTranslationX(), 0.01f);
        assertEquals("the frame went back", before, fixture.pane.widgetEditOverlay().frameBounds());
        assertEquals("no step", 0, journal.size());
    }

    @Test public void undoTakesBackWhatTheCardChangedAndLeavesTheWidgetsOwnState() {
        Fixture fixture = new Fixture();
        Bundle options = new Bundle();
        options.putString("seconds", com.termux.app.launcher.widget.builtin.BuiltinWidgetView.ConfigField.OFF);
        options.putString("kept_by_the_widget", "before");
        int clock = fixture.addBuiltinWith(options, new WidgetCellRect(0, 0, 2, 1));
        fixture.renderAndLayout();
        fixture.open();
        View card = fixture.cardOf(clock);
        android.widget.CompoundButton seconds = null;
        for (android.widget.CompoundButton toggle : switches(rows(card))) {
            if (fixture.activity.getString(com.termux.R.string.bw_clock_seconds)
                .contentEquals(toggle.getContentDescription())) seconds = toggle;
        }
        assertNotNull("the clock's own settings are on its card", seconds);

        seconds.setChecked(true);
        assertEquals("on", fixture.repository.get(clock).sizeOptions().getString("seconds"));
        Bundle later = new Bundle(fixture.repository.get(clock).sizeOptions());
        later.putString("kept_by_the_widget", "after");
        assertTrue(fixture.widgets.updateBuiltinConfig(clock, later));

        assertTrue(fixture.journal.undo());
        Bundle back = fixture.repository.get(clock).sizeOptions();
        assertEquals("off", back.getString("seconds"));
        assertEquals("after", back.getString("kept_by_the_widget"));
    }

    @NonNull
    private static java.util.List<android.widget.CompoundButton> switches(@NonNull ViewGroup group) {
        java.util.List<android.widget.CompoundButton> found = new java.util.ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof android.widget.CompoundButton) found.add((android.widget.CompoundButton) child);
            else if (child instanceof ViewGroup) found.addAll(switches((ViewGroup) child));
        }
        return found;
    }

    @Test public void reselectingWidgetRebindsVisibleCard() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.put(2, new WidgetCellRect(2, 0, 3, 1));
        fixture.renderAndLayout();
        fixture.open();
        Thing a = named(fixture.provider().find(ThingIds.widget(1)), "A");
        Thing b = named(fixture.provider().find(ThingIds.widget(2)), "B");

        // As edit mode keeps them: one panel per thing, built the first time it shows.
        ThingCard cardA = fixture.provider().card(a);
        View viewA = cardA.build(fixture.activity, a);
        cardA.shown(a);
        ThingCard cardB = fixture.provider().card(b);
        assertNotSame("each widget has its own card", cardA, cardB);
        View viewB = cardB.build(fixture.activity, b);
        cardB.shown(b);
        ThingCard again = fixture.provider().card(a);
        assertSame("A's panel is A's card's", cardA, again);
        again.shown(a);

        assertEquals("A's panel names A", "A", title(viewA).getText().toString());
        assertEquals("B's panel still names B", "B", title(viewB).getText().toString());
        bin(viewA).performClick();
        assertNull("A's bin removes A", fixture.repository.get(1));
        assertNotNull(fixture.repository.get(2));
    }

    @Test public void confirmedRemovalClearsSharedSelection() {
        Fixture fixture = new Fixture();
        fixture.put(1, new WidgetCellRect(0, 0, 1, 1));
        fixture.renderAndLayout();
        fixture.confirmLater = true;
        fixture.open();
        int[] heard = new int[1];
        fixture.provider().listen(() -> heard[0]++);
        fixture.select(1);
        Thing thing = fixture.provider().find(ThingIds.widget(1));
        View head = fixture.provider().card(thing).build(fixture.activity, thing);

        bin(head).performClick();
        assertNotNull("the removal waits to be agreed", fixture.pendingRemoval);
        assertEquals("edit mode hears nothing yet", 0, heard[0]);
        assertTrue("cancel leaves the selection", fixture.pane.widgetEditActive());
        assertNotNull(fixture.repository.get(1));

        fixture.pendingRemoval.run();
        assertNull("agreed: it is gone", fixture.repository.get(1));
        assertEquals("and edit mode hears it", 1, heard[0]);
        assertNull(fixture.provider().find(ThingIds.widget(1)));
        assertFalse(fixture.pane.widgetEditActive());
    }

    /** Every control on every widget's, icon's and folder's card: what it changes on Home is one step, and Undo takes it back. */
    @Test public void whateverACardChangesOnHomeIsOneStep() {
        int changed = 0, bins = 0;
        for (int item = 0; item < BuiltinWidgetKind.values().length + 3; item++) {
            for (int control = 0, controls = 1; control < controls; control++) {
                Fixture f = new Fixture();
                int id = oneItem(f, item);
                f.renderAndLayout();
                EditJournal journal = f.open();
                java.util.List<View> views = new java.util.ArrayList<>();
                controls(f.cardOf(id), views);
                controls = views.size();
                View view = views.get(control);
                String was = stored(f.repository);
                String told = item + ", " + view + " " + view.getContentDescription();
                if (view instanceof android.widget.SeekBar) f.drag((android.widget.SeekBar) view, 1);
                else view.performClick();
                ShadowLooper.idleMainLooper();
                boolean moved = !was.equals(stored(f.repository));
                assertEquals(told, moved ? 1 : 0, journal.changes());
                if (!moved) continue;
                changed++;
                if (f.repository.get(id) == null) bins++;
                assertTrue(told, journal.undo());
                assertEquals(told, was, stored(f.repository));
            }
        }
        assertEquals("the bin on each", BuiltinWidgetKind.values().length + 3, bins);
        assertTrue("and the widgets' own settings: " + changed, changed > 2 * bins);
    }

    /** One of each thing Home holds: the launcher's own widgets, then an app's widget, an icon and a folder. */
    private static int oneItem(@NonNull Fixture f, int item) {
        BuiltinWidgetKind[] kinds = BuiltinWidgetKind.values();
        WidgetCellRect cell = new WidgetCellRect(0, 0, 2, 2);
        if (item < kinds.length) return f.addBuiltin(kinds[item].id, cell, null);
        if (item == kinds.length) {
            f.put(1, cell);
            return 1;
        }
        com.termux.app.launcher.model.AppRef app = new com.termux.app.launcher.model.AppRef("com.example.notes", ".Main");
        int id = f.repository.allocateBuiltinId();
        WidgetCellRect one = new WidgetCellRect(0, 0, 1, 1);
        assertTrue(f.repository.putRecord(item == kinds.length + 1
            ? LauncherWidgetRecord.app(id, app, one, 0, new Bundle())
            : LauncherWidgetRecord.folder(id, "Notes", java.util.Collections.singletonList(
                new LauncherWidgetRecord.FolderApp(app, "Notes")), one, 0)));
        return id;
    }

    private static void controls(@NonNull View view, @NonNull java.util.List<View> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view.hasOnClickListeners() || view instanceof android.widget.SeekBar
            || view instanceof android.widget.CompoundButton) out.add(view);
        if (!(view instanceof android.view.ViewGroup)) return;
        for (int i = 0; i < ((android.view.ViewGroup) view).getChildCount(); i++) {
            controls(((android.view.ViewGroup) view).getChildAt(i), out);
        }
    }

    private static String stored(@NonNull LauncherWidgetRepository repository) {
        StringBuilder out = new StringBuilder();
        for (LauncherWidgetRecord record : repository.records()) {
            out.append(record.appWidgetId).append(record.kind).append(record.page).append(record.cell);
            for (LauncherWidgetRecord.FolderApp app : record.folderApps()) out.append(app.label);
            Bundle options = record.sizeOptions();
            for (String key : new java.util.TreeSet<>(options.keySet())) out.append(' ').append(key).append('=').append(options.get(key));
        }
        return out.toString();
    }

    @Test public void rebuildRetainsWidgetHistory() {
        Fixture first = new Fixture();
        first.put(1, new WidgetCellRect(0, 0, 1, 1));
        first.renderAndLayout();
        EditJournal journal = first.open();
        FakeDomain looks = new FakeDomain();
        journal.register(looks);
        first.select(1);
        first.moveTo(1, new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        looks.record(journal);
        first.moveTo(1, new WidgetCellRect(1, 0, 2, 1), new WidgetCellRect(2, 0, 3, 1));
        assertEquals(3, journal.size());

        // The window is rebuilt: edit mode's carry parks the providers, the old visit ends.
        first.provider().park();
        String saved = journal.save();
        first.provider().attach(null);

        Fixture second = new Fixture(first.repository);
        second.renderAndLayout();
        EditJournal rebuilt = new EditJournal();
        rebuilt.restore(saved);
        rebuilt.register(looks.rebuilt());
        second.provider().attach(rebuilt);

        assertEquals("every step came over", 3, rebuilt.size());
        assertTrue(rebuilt.undo());
        assertEquals("the newest widget step first", new WidgetCellRect(1, 0, 2, 1),
            second.repository.get(1).cell);
        assertTrue(rebuilt.undo());
        assertEquals("then the look's step", 1, looks.undos[0]);
        assertEquals(EditJournal.RevertResult.DONE, rebuilt.revert());
        assertEquals("Revert puts the opening layout back", new WidgetCellRect(0, 0, 1, 1),
            second.repository.get(1).cell);
    }

    @Test public void undoAfterTheRevertButtonBringsTheMovesBack() {
        Fixture f = new Fixture();
        f.put(1, new WidgetCellRect(0, 0, 1, 1));
        f.renderAndLayout();
        EditJournal journal = f.open();
        f.select(1);
        f.moveTo(1, new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));

        assertEquals(EditJournal.RevertResult.DONE, journal.revertAsStep());
        assertEquals(new WidgetCellRect(0, 0, 1, 1), f.repository.get(1).cell);
        assertEquals(0, journal.changes());

        assertTrue(journal.undo());
        assertEquals(new WidgetCellRect(1, 0, 2, 1), f.repository.get(1).cell);
        assertTrue(journal.undo());
        assertEquals("then the move itself", new WidgetCellRect(0, 0, 1, 1), f.repository.get(1).cell);
    }

    @Test public void revertLeavesNoStepAndNothingToUndo() {
        Fixture f = new Fixture();
        f.put(1, new WidgetCellRect(0, 0, 1, 1));
        f.renderAndLayout();
        EditJournal journal = f.open();
        f.select(1);
        f.moveTo(1, new WidgetCellRect(0, 0, 1, 1), new WidgetCellRect(1, 0, 2, 1));
        f.moveTo(1, new WidgetCellRect(1, 0, 2, 1), new WidgetCellRect(2, 0, 3, 1));
        assertEquals(2, journal.size());

        assertEquals(EditJournal.RevertResult.DONE, journal.revert());

        assertEquals(new WidgetCellRect(0, 0, 1, 1), f.repository.get(1).cell);
        assertEquals("Revert is no step of its own", 0, journal.size());
        assertFalse(journal.canUndo());
        assertEquals(EditJournal.RevertResult.NOTHING, journal.revert());
    }

    @NonNull
    private static Thing named(@Nullable Thing thing, @NonNull String label) {
        assertNotNull(thing);
        return new Thing(thing.id, thing.kind, thing.parentId, label, thing::onScreen);
    }

    @NonNull
    private static TextView title(@NonNull View head) {
        return (TextView) ((ViewGroup) ((ViewGroup) head).getChildAt(0)).getChildAt(0);
    }

    @NonNull
    private static ViewGroup glassRow(@NonNull View column) {
        // The rows under the head: Background, Glass, Opacity, then the widget's own.
        return (ViewGroup) rows(column).getChildAt(2);
    }

    @NonNull
    private static ViewGroup rows(@NonNull View column) {
        return (ViewGroup) ((ViewGroup) column).getChildAt(1);
    }

    /** A slider row's slider and the box that takes its marker's tap: the row is head over that line. */
    @NonNull
    private static android.widget.SeekBar slider(@NonNull ViewGroup row) {
        return (android.widget.SeekBar) ((ViewGroup) ((ViewGroup) row).getChildAt(1)).getChildAt(0);
    }

    @NonNull
    private static View marker(@NonNull ViewGroup row) {
        return ((ViewGroup) ((ViewGroup) row).getChildAt(1)).getChildAt(1);
    }

    @NonNull
    private static View bin(@NonNull View head) {
        // The card is the head (name, bin) over its option rows.
        return ((ViewGroup) ((ViewGroup) head).getChildAt(0)).getChildAt(1);
    }

    /** Another domain of the journal (the looks), carried over a rebuild under the same tokens. */
    private static final class FakeDomain implements EditJournal.Domain {
        final StepStack<Integer> steps;
        /** Undos taken, shared with the rebuilt window's instance. */
        final int[] undos;
        FakeDomain() {
            this(new StepStack<>(), new int[1]);
        }

        private FakeDomain(StepStack<Integer> steps, int[] undos) {
            this.steps = steps;
            this.undos = undos;
        }

        void record(@NonNull EditJournal journal) {
            journal.recorded(this, steps.push(1));
        }

        @NonNull FakeDomain rebuilt() {
            return new FakeDomain(steps.copy(), undos);
        }

        @NonNull @Override public String id() {
            return EditJournal.DOMAIN_LOOKS;
        }

        @Override public boolean hasStep(long token) {
            return steps.has(token);
        }

        @Override public boolean undoLast() {
            if (steps.isEmpty()) return false;
            steps.removeLast();
            undos[0]++;
            return true;
        }

        @Override public boolean revertAsStep() {
            return true;
        }

        @Override public boolean revertAll() {
            steps.clear();
            return true;
        }

        @Override public void forget(long token) {
            steps.forget(token);
        }

        @Override public boolean survivesRebuild() {
            return true;
        }
    }

    private static final class Fixture {
        final Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        final LauncherWidgetRepository repository;
        final LauncherWidgetHostController widgets;
        final WidgetPaneView pane;
        final WidgetPaneController controller;
        @Nullable EditJournal journal;
        int editModeOpens;
        /** The last word the host had of the session: true puts the edit bar up and dims the Dock. */
        boolean sessionShown;
        boolean confirmLater;
        @Nullable Runnable pendingRemoval;
        private final int[] paneLocation = new int[2];

        Fixture() {
            this(WidgetTestFixtures.repository());
        }

        Fixture(@NonNull LauncherWidgetRepository repository) {
            activity.setTheme(com.termux.R.style.Theme_TermuxActivity_DayNight_NoActionBar);
            this.repository = repository;
            WidgetTestFixtures.Platform platform = new WidgetTestFixtures.Platform(activity);
            widgets = new LauncherWidgetHostController(activity, repository, platform);
            pane = new WidgetPaneView(activity);
            activity.setContentView(pane);
            controller = new WidgetPaneController(pane, widgets, new WidgetPaneController.Host() {
                @Override public boolean reducedMotion() { return true; }
                @Override public boolean isWidgetSurfaceShowing() { return true; }
                @Override public void captureWidgetSurfaceOrigin() { }
                @Override public void restoreWidgetSurfaceOrigin() { }
                @Override public void onWidgetEditSessionChanged(boolean editing) { sessionShown = editing; }
                @Override @NonNull public com.termux.app.chrome.wallpaper.CardRows cardRows() {
                    return com.termux.app.editmode.EditRows.KIT;
                }
                @Override public boolean openEditModeOn(@Nullable String thingId) {
                    editModeOpens++;
                    open();
                    return true;
                }
                @Override public void confirmWidgetRemoval(int appWidgetId, @NonNull Runnable remove) {
                    if (confirmLater) pendingRemoval = remove;
                    else remove.run();
                }
            });
        }

        @NonNull ThingProvider provider() {
            return controller.thingProvider();
        }

        /** A built-in widget of {@code kind} on page 0, holding {@code glass} as its own Glass choice. */
        int addBuiltin(@NonNull String kind, @NonNull WidgetCellRect cell, @Nullable String glass) {
            int id = repository.allocateBuiltinId();
            Bundle options = new Bundle();
            if (glass != null) options.putString("glass", glass);
            assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(id, kind, cell, 0, options)));
            return id;
        }

        /** A built-in Clock on page 0 holding {@code options} as its settings. */
        int addBuiltinWith(@NonNull Bundle options, @NonNull WidgetCellRect cell) {
            int id = repository.allocateBuiltinId();
            assertTrue(repository.putRecord(LauncherWidgetRecord.builtin(id, "clock", cell, 0, options)));
            return id;
        }

        /** The widget's card, built and shown for its selection. */
        @NonNull View cardOf(int appWidgetId) {
            select(appWidgetId);
            Thing thing = provider().find(ThingIds.widget(appWidgetId));
            assertNotNull(thing);
            ThingCard card = cards.get(appWidgetId);
            if (card == null) {
                card = provider().card(thing);
                cards.put(appWidgetId, card);
                columns.put(appWidgetId, card.build(activity, thing));
            }
            card.shown(thing);
            return columns.get(appWidgetId);
        }

        private final java.util.Map<Integer, ThingCard> cards = new java.util.HashMap<>();
        private final java.util.Map<Integer, View> columns = new java.util.HashMap<>();

        /** A whole drag of {@code slider} to {@code progress}: touch down, move, lift. */
        void drag(@NonNull android.widget.SeekBar slider, int progress) {
            android.widget.SeekBar.OnSeekBarChangeListener listener =
                Shadows.shadowOf(slider).getOnSeekBarChangeListener();
            listener.onStartTrackingTouch(slider);
            slider.setProgress(progress);
            listener.onProgressChanged(slider, progress, true);
            listener.onStopTrackingTouch(slider);
        }

        /** Edit mode opens: its journal attaches the provider. */
        @NonNull EditJournal open() {
            EditJournal opened = new EditJournal();
            journal = opened;
            provider().attach(opened);
            return opened;
        }

        void select(int appWidgetId) {
            Selection selection = new Selection();
            selection.select(ThingIds.widget(appWidgetId));
            provider().selectionChanged(selection);
            layout();
        }

        void put(int appWidgetId, WidgetCellRect cell) {
            assertTrue(repository.putRecord(new LauncherWidgetRecord(appWidgetId,
                WidgetTestFixtures.PROVIDER, 0, LauncherWidgetRecord.State.PROVIDER_MISSING,
                cell, 0, new Bundle(), null)));
        }

        void renderAndLayout() {
            controller.onWidgetRepositoryChanged(LauncherWidgetHostController.AddResult.IGNORED);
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

        Rect screenBounds(WidgetCellRect cell) {
            Rect bounds = paneBounds(cell);
            pane.getLocationOnScreen(paneLocation);
            bounds.offset(paneLocation[0], paneLocation[1]);
            return bounds;
        }

        /** A whole move through edit mode's touch owner: press, travel, drop. */
        void moveTo(int appWidgetId, WidgetCellRect from, WidgetCellRect to) {
            Thing thing = provider().find(ThingIds.widget(appWidgetId));
            assertNotNull(thing);
            Rect start = screenBounds(from);
            Rect end = screenBounds(to);
            assertTrue(provider().beginMove(thing, start.centerX(), start.centerY()));
            provider().move(end.centerX(), end.centerY());
            provider().endMove(false);
            layout();
        }

        /** A drag of the right handle to the right edge of column {@code columns}; taken away when {@code cancel}. */
        void sizeRightTo(int appWidgetId, int columns, boolean cancel) {
            Rect edge = screenBounds(new WidgetCellRect(0, 0, columns, 1));
            int[] overlay = new int[2];
            pane.widgetEditOverlay().getLocationOnScreen(overlay);
            pane.getLocationOnScreen(paneLocation);
            float x = edge.right - paneLocation[0] + overlay[0];
            assertTrue(provider().beginSize(new ThingProvider.Handle(ThingIds.widget(appWidgetId),
                WidgetEditPolicy.Handle.RIGHT.name()), x, edge.centerY()));
            provider().size(x, edge.centerY());
            provider().endSize(cancel);
            layout();
        }

        void paneEvent(int action, float x, float y, long downTime, long offset) {
            MotionEvent event = MotionEvent.obtain(downTime, downTime + offset, action, x, y, 0);
            pane.dispatchTouchEvent(event);
            event.recycle();
        }

        @Nullable String noticeText() {
            TextView notice = pane.findViewById(com.termux.R.id.widget_pane_notice);
            return notice.getVisibility() == View.VISIBLE ? notice.getText().toString() : null;
        }
    }
}
