package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.tiling.PaneKind;
import com.termux.app.tiling.PaneOutcome;
import com.termux.app.tiling.SplitOutcome;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Holding a Dock button: its hint, the slide onto the hint that holds it, and both without hints. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class DockHintTouchTest {

    private static final int CTRL = 0;
    private static final int LEFT = 1;

    private final List<String> heard = new ArrayList<>();
    /** The finger is on the hint's row. */
    private boolean onRow;
    private ControlBarView view;
    private long downTime;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark"); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app"); }
            @Override public void onOverviewAsked() { heard.add("overview"); }
            @Override public void onDockAct(@NonNull DockAct act, boolean hold) {
                heard.add(act.value() + (hold ? " held" : ""));
            }
            @Override public boolean onHint(@NonNull ControlBarView from, @NonNull DockButton button,
                                            @NonNull Rect cell, boolean usable) {
                heard.add("hint " + button.tap().value() + (usable ? "" : " dimmed"));
                return true;
            }
            @Override public boolean onHintMove(float rawX, float rawY) { return onRow; }
            @Override public void onHintLift() { heard.add("lift"); }
            @Override public void onHintGone() { heard.add("gone"); }
        });
        int cells = DockLayout.UNITS / 10;
        view.setRows(ControlBarRows.of(ControlBarFront.workspace(1, PaneKind.SHELL,
            Collections.singletonList(new ControlBarFront.Pane(1, PaneKind.SHELL)), 1)));
        view.setButtonRows(DockButtonRows.of(DockLayout.of(Collections.singletonList(
            DockRow.of(DockRow.Show.ALWAYS, true, Arrays.asList(
                DockItem.button(DockButton.of(DockAct.modifier("ctrl")), 0, cells),
                DockItem.button(DockButton.of(DockAct.key("left")), cells, cells),
                DockItem.button(DockButton.of(DockAct.action("keyboard")), 2 * cells, cells))))),
            ControlBarPlacement.Place.WORKSPACE));
        view.setKeyTarget(true);
        activity.setContentView(view);
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        ShadowLooper.idleMainLooper();
    }

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent event = MotionEvent.obtain(downTime, now, action, x, y + view.contentTopPx(), 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private RectF hold(RectF cell) {
        touch(MotionEvent.ACTION_DOWN, cell.centerX(), cell.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout(), TimeUnit.MILLISECONDS);
        return cell;
    }

    private void lift(RectF cell) {
        touch(MotionEvent.ACTION_UP, cell.centerX(), cell.centerY());
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
    }

    @Test public void aHeldKeyShowsItsHintAndSendsNothing() {
        lift(hold(view.mButtonCells.get(CTRL)));
        lift(hold(view.mButtonCells.get(LEFT)));
        assertEquals(Arrays.asList("hint ctrl", "lift", "hint left", "lift"), heard);
    }

    @Test public void slidingOntoTheHintKeepsAModifierOn() {
        RectF ctrl = hold(view.mButtonCells.get(CTRL));
        onRow = true;
        touch(MotionEvent.ACTION_MOVE, ctrl.centerX(), ctrl.top - 40f);
        touch(MotionEvent.ACTION_MOVE, ctrl.centerX(), ctrl.top - 50f);
        lift(ctrl);
        assertEquals("held once, however long the finger stays", Arrays.asList("hint ctrl", "ctrl held", "lift"), heard);
    }

    @Test public void slidingOntoTheHintRepeatsAnArrowUntilTheLift() {
        RectF left = hold(view.mButtonCells.get(LEFT));
        onRow = true;
        touch(MotionEvent.ACTION_MOVE, left.centerX(), left.top - 40f);
        ShadowLooper.idleMainLooper(80L * 2, TimeUnit.MILLISECONDS);
        lift(left);
        assertEquals(Arrays.asList("hint left", "left", "left", "left", "lift"), heard);
    }

    @Test public void aHeldToolShowsItsHintAndIsNotTapped() {
        lift(hold(view.mToolCells.get(0)));
        assertEquals(Arrays.asList("hint keyboard", "lift"), heard);
    }

    @Test public void aDimmedKeyStillSaysWhatItIs() {
        view.setKeyTarget(false);
        lift(hold(view.mButtonCells.get(LEFT)));
        assertEquals(Arrays.asList("hint left dimmed", "lift"), heard);
    }

    @Test public void withoutHintsAHoldHoldsTheKeyAndALateLiftTapsATool() {
        view.setHints(false);
        lift(hold(view.mButtonCells.get(CTRL)));
        lift(hold(view.mToolCells.get(0)));
        assertEquals(Arrays.asList("ctrl held", "tool KEYBOARD"), heard);
    }

    @Test public void holdingTheDocksEmptyRoomOpensOverviewOnce() {
        view.setOverviewTapEnabled(true);
        RectF tool = view.mToolCells.get(0);
        RectF empty = new RectF(tool.right + 100f, tool.top, tool.right + 140f, tool.bottom);
        hold(empty);
        assertEquals("while the finger is still down", Collections.singletonList("overview"), heard);
        touch(MotionEvent.ACTION_MOVE, empty.centerX(), empty.top - 200f);
        lift(empty);
        assertEquals("the rest of the touch does nothing", Collections.singletonList("overview"), heard);
    }

    /** A screen reader's long press on the Dock itself is the same hold; a keyboard's Enter is not the Dock's. */
    @Test public void aScreenReadersLongPressOpensOverviewAndTheDockTakesNoEnter() {
        view.setOverviewTapEnabled(true);
        assertTrue(view.performAccessibilityAction(
            android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
        assertEquals(Collections.singletonList("overview"), heard);
        assertFalse(view.onKeyDown(android.view.KeyEvent.KEYCODE_ENTER, new android.view.KeyEvent(
            android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)));
    }

    /** The card gives up its pictures past {@link DockHintCard#room}, so the button stays in sight. */
    @Test public void aCardAsTallAsItsRoomClearsTheButtonAndATallerOneDoesNot() {
        Rect screen = new Rect(0, 0, 400, 500);
        Rect cell = new Rect(20, 300, 60, 340);
        int room = DockHintCard.room(cell, screen, 12, 10, false);
        assertFalse(covers(cell, DockHintCard.place(200, room, cell, screen, 12, 10, false), room));
        assertTrue(covers(cell, DockHintCard.place(200, room + 1, cell, screen, 12, 10, false), room + 1));
    }

    private static boolean covers(Rect cell, int[] at, int height) {
        return Rect.intersects(cell, new Rect(at[0], at[1], at[0] + 200, at[1] + height));
    }

    /** A cap's arrow is a glyph of the key font: the hint says it in words. */
    @Test public void aHintNamesAnArrowInWords() {
        assertEquals("Left arrow", view.nameOf(DockAct.key("left")).toString());
        assertEquals("Ctrl+Left arrow", view.nameOf(DockAct.key("ctrl+left")).toString());
    }

    private DockHintText fitHint() {
        DockAct fit = DockAct.action("pane.fit");
        return DockHintText.of(view.getContext(), DockButton.of(fit), "Fit panes", null, true, false,
            DockPreview.of(fit, DockModes.NONE, way -> SplitOutcome.BESIDE, command -> PaneOutcome.DOES, true));
    }

    @Test public void aCardWithNoRoomForItsPicturesShowsItsWordsAlone() {
        DockHintCard card = new DockHintCard(view, hint -> { });
        assertTrue(card.show(fitHint(), new Rect(20, 700, 60, 740), false, null));
        assertNotNull(card.pictures());
        // Little of the screen is free over the button or under it.
        assertTrue(card.show(fitHint(), new Rect(20, 160, 60, 640), false, null));
        assertNull(card.pictures());
    }

    @Test public void theCardsPicturesPlayAgainAndRunNothing() {
        List<DockHintText> chosen = new ArrayList<>();
        DockHintCard card = new DockHintCard(view, chosen::add);
        card.show(fitHint(), new Rect(20, 700, 60, 740), false, null);
        DockPreviewView pictures = card.pictures();
        ShadowLooper.idleMainLooper();
        int[] at = new int[2];
        pictures.getLocationOnScreen(at);
        card.move(20f, 720f);
        card.lift();
        pictures.stand();

        card.move(at[0] + pictures.getWidth() / 2f, at[1] + 10f);
        card.lift();

        assertTrue("lifted on the pictures, they play", pictures.playing());
        assertTrue("and the card stays for them", card.isShowing());
        assertEquals("its row was not chosen", Collections.emptyList(), chosen);
        assertEquals("nor was the button pressed", Collections.emptyList(), heard);
    }

    @Test public void aClosedCardHandsTheScreenReaderBackUnlessItWentOn() {
        List<String> back = new ArrayList<>();
        DockHintCard card = new DockHintCard(view, hint -> { });
        card.show(fitHint(), new Rect(20, 700, 60, 740), false, () -> back.add("back"));
        card.dismiss();
        ShadowLooper.idleMainLooper();
        assertEquals(Collections.singletonList("back"), back);
        card.show(fitHint(), new Rect(20, 700, 60, 740), false, () -> back.add("again"));
        card.leave();
        ShadowLooper.idleMainLooper();
        assertFalse(card.isShowing());
        assertEquals(Collections.singletonList("back"), back);
    }

    @Test public void theCardStandsClearOfItsButton() {
        Rect screen = new Rect(0, 0, 400, 800);
        assertArrayEquals("over a Dock at the foot, inside the edge", new int[] {12, 590},
            DockHintCard.place(200, 100, new Rect(20, 700, 60, 740), screen, 12, 10, false));
        assertArrayEquals("under a bar at the top", new int[] {100, 80},
            DockHintCard.place(200, 100, new Rect(180, 30, 220, 70), screen, 12, 10, false));
        assertArrayEquals("beside a rail on the right", new int[] {140, 270},
            DockHintCard.place(200, 100, new Rect(350, 300, 390, 340), screen, 12, 10, true));
    }
}
