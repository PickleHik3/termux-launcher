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
import com.termux.app.things.Selection;
import com.termux.app.things.Thing;
import com.termux.app.things.ThingCard;
import com.termux.app.things.ThingIds;
import com.termux.app.things.ThingProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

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

    @Test public void aBuiltinsCardOffersOpacityAndBlurAndAnAppWidgetsHasNone() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        int glance = fixture.addBuiltin("glance", new WidgetCellRect(0, 2, 2, 3), null);
        int bareClock = fixture.addBuiltin("clock", new WidgetCellRect(2, 0, 4, 1), "bare");
        int solidClock = fixture.addBuiltin("clock", new WidgetCellRect(2, 2, 4, 3), "off");
        fixture.put(1, new WidgetCellRect(3, 4, 4, 5));
        fixture.renderAndLayout();
        fixture.open();

        ViewGroup rows = glassRows(fixture.cardOf(clock));
        assertEquals("a Clock with glass shows them", View.VISIBLE, rows.getVisibility());
        assertEquals("Opacity then Blur", 2, rows.getChildCount());
        for (int id : new int[] {glance, bareClock, solidClock, 1}) {
            assertEquals("no sliders on " + id, View.GONE, glassRows(fixture.cardOf(id)).getVisibility());
        }
    }

    @Test public void theCardsSlidersGiveOneWidgetItsOwnGlassAndTheMarkerGivesItBack() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        int calendar = fixture.addBuiltin("calendar", new WidgetCellRect(0, 2, 2, 3), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        ViewGroup rows = glassRows(fixture.cardOf(clock));
        ViewGroup opacity = (ViewGroup) rows.getChildAt(0);
        ViewGroup blur = (ViewGroup) rows.getChildAt(1);

        assertFalse("it follows the Look until moved", marker(opacity).isClickable());
        assertNull(fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));

        fixture.drag(slider(opacity), 40);
        assertEquals("its own Opacity is stored on its record", "40",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertNull("the neighbour follows the Look",
            fixture.repository.get(calendar).sizeOptions().getString("glass_opacity"));
        assertTrue("a filled marker offers the way back", marker(opacity).isClickable());
        assertFalse("Blur still follows", marker(blur).isClickable());
        assertEquals("one drag is one step", 1, journal.size());

        fixture.drag(slider(blur), 5);
        String stored = fixture.repository.get(clock).sizeOptions().getString("glass_blur");
        assertNotNull("its own Blur is stored, as one of Blur's stops", stored);
        assertEquals(stored, Integer.toString(com.termux.app.look.TrmxProperty.BLUR.fit(Integer.parseInt(stored))));
        assertEquals("Opacity stays where it was", "40",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));

        marker(opacity).performClick();
        assertNull("the marker puts Opacity back on the Look",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertNotNull("and leaves Blur", fixture.repository.get(clock).sizeOptions().getString("glass_blur"));
    }

    @Test public void undoAndRevertTakeAWidgetsOwnGlassBackLikeAnyStep() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        ViewGroup rows = glassRows(fixture.cardOf(clock));
        fixture.drag(slider((ViewGroup) rows.getChildAt(0)), 30);
        fixture.drag(slider((ViewGroup) rows.getChildAt(0)), 70);
        assertEquals("70", fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(2, journal.size());

        journal.undo();
        assertEquals("Undo takes the last drag back", "30",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
        assertEquals(EditJournal.RevertResult.DONE, journal.revert());
        assertNull("Revert takes it back to following",
            fixture.repository.get(clock).sizeOptions().getString("glass_opacity"));
    }

    @Test public void aLookPickedEverywherePutsEveryWidgetBackAsOneStep() {
        Fixture fixture = new Fixture();
        int clock = fixture.addBuiltin("clock", new WidgetCellRect(0, 0, 2, 1), null);
        fixture.renderAndLayout();
        EditJournal journal = fixture.open();
        fixture.drag(slider((ViewGroup) glassRows(fixture.cardOf(clock)).getChildAt(0)), 55);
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
        fixture.controller.setLayoutLocked(true);
        EditJournal journal = fixture.open();
        fixture.select(1);
        String locked = fixture.activity.getString(com.termux.R.string.home_layout_locked_refusal);

        Thing thing = fixture.provider().find(ThingIds.widget(1));
        Rect from = fixture.screenBounds(new WidgetCellRect(0, 0, 1, 1));
        assertFalse("no move", fixture.provider().beginMove(thing, from.centerX(), from.centerY()));
        assertEquals("the lock says so", locked, fixture.noticeText());
        assertFalse("no size", fixture.provider().beginSize(
            new ThingProvider.Handle(thing.id, WidgetEditPolicy.Handle.RIGHT.name()), from.right, from.centerY()));
        View head = fixture.provider().card(thing).build(fixture.activity, thing);
        bin(head).performClick();
        assertNull("no removal asked", fixture.pendingRemoval);
        assertNotNull("the widget stays", fixture.repository.get(1));
        assertEquals(new WidgetCellRect(0, 0, 1, 1), fixture.repository.get(1).cell);
        assertEquals(0, journal.size());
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
    private static ViewGroup glassRows(@NonNull View column) {
        // Head, Card or Bare, Opacity and Blur, size.
        return (ViewGroup) ((ViewGroup) column).getChildAt(2);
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
        // The card is the head (name, replace, gear, bin) over its option rows.
        return ((ViewGroup) ((ViewGroup) head).getChildAt(0)).getChildAt(3);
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
