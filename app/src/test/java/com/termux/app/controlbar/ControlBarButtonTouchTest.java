package com.termux.app.controlbar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.controlbar.dock.DockAct;
import com.termux.app.controlbar.dock.DockButton;
import com.termux.app.controlbar.dock.DockItem;
import com.termux.app.controlbar.dock.DockLayout;
import com.termux.app.controlbar.dock.DockLayoutDefaults;
import com.termux.app.controlbar.dock.DockTestHomes;
import com.termux.app.controlbar.dock.DockLayouts;
import com.termux.app.controlbar.dock.DockRow;
import com.termux.app.terminal.extrakeys.ExtraKeyModifiers;
import com.termux.app.tiling.Place;
import com.termux.app.tiling.TilingPane;
import com.termux.app.tiling.desktop.TilingDesktop;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.SpecialButton;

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

/**
 * A press on the Dock's button rows (ADR 0051, "A button's gestures") reaches the sender as the
 * old strip's key of that name would: tap, swipe up, hold and repeat, modifiers shared with the
 * keyboards, text, actions and apps; a dimmed key sends nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarButtonTouchTest {

    private static final String MAIL = "org.example.mail";

    private Activity activity;
    private ControlBar bar;
    private ControlBarView view;
    private final ExtraKeyModifiers modifiers = new ExtraKeyModifiers();
    /** What reached the sender, in order: "key ESC", "key CTRL c (ctrl)", "app pkg". */
    private final List<String> sent = new ArrayList<>();
    private final List<String> heard = new ArrayList<>();
    private boolean target = true;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        bar = new ControlBar(activity, new FakeHost(), new FakeDesktop());
        view = (ControlBarView) bar.view();
        // Every hold here is the key's own; the hints' are DockHintTouchTest's.
        bar.setHints(false);
        bar.setModifiers(modifiers);
        bar.setHomeKeyTarget(() -> target);
        bar.setDockSender(new ControlBar.DockSender() {
            @Override public void sendKey(@NonNull ExtraKeyButton key) {
                // As the terminal reads them: an armed Ctrl is spent by the key it joins.
                boolean ctrl = modifiers.read(SpecialButton.CTRL, true);
                sent.add("key " + key.getKey() + (ctrl ? " (ctrl)" : ""));
            }

            @Override public void openApp(@NonNull String packageName, @Nullable String activity) {
                sent.add("app " + packageName);
            }
        });
    }

    private static DockItem button(DockButton button, int first) {
        return DockItem.button(button, first * (DockLayout.UNITS / 10), DockLayout.UNITS / 10);
    }

    /** Home's shipped rows and one row of {@code items}, shown {@code show}. */
    private void showRow(@NonNull DockRow.Show show, DockItem... items) {
        List<DockRow> rows = new ArrayList<>(DockTestHomes.home(true, false, false).rows());
        rows.add(DockRow.of(show, true, Arrays.asList(items)));
        bar.onFrontChanged();
        bar.setDockLayouts(DockLayouts.linked(DockLayout.of(rows), DockLayoutDefaults.terminal()));
        lay();
    }

    private void lay() {
        int height = view.morphBoundsPx();
        view.measure(View.MeasureSpec.makeMeasureSpec(388, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 388, height);
        ShadowLooper.idleMainLooper();
    }

    private long downTime;

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent event = MotionEvent.obtain(downTime, now, action, x, y + view.contentTopPx(), 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    /** Sliding onto the hint promises the modifier stays on: one already armed is locked, not let go. */
    @Test public void slidingOntoTheHintKeepsAnArmedModifierOn() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 400));
        bar.setHints(true);
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.modifier("ctrl")), 0));
        tap(0);
        assertEquals(ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));

        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 50, TimeUnit.MILLISECONDS);
        assertEquals("the hint alone changes nothing", ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));
        // The card stands over the button or, with no room there, under it.
        for (int away = 20; away <= 80 && modifiers.state(SpecialButton.CTRL) != ExtraKeyModifiers.State.LOCKED; away += 20) {
            touch(MotionEvent.ACTION_MOVE, c.centerX(), c.top - away);
        }
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
        touch(MotionEvent.ACTION_UP, c.centerX(), c.top - 80);
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
    }

    /** What {@link ControlBar.ItemMoves} was handed: Home's last row after each move. */
    private final List<List<DockItem>> moves = new ArrayList<>();

    /** Esc, tab and left on Home with hints on, and esc held and slid along to beyond tab. */
    private RectF carryEsc() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 400));
        bar.setHints(true);
        bar.setItemMoves(new ControlBar.ItemMoves() {
            @Override public boolean moved(@NonNull DockLayouts before, @NonNull DockLayouts after) {
                List<DockRow> rows = after.of(com.termux.app.controlbar.dock.DockLayoutKind.HOME).rows();
                moves.add(rows.get(rows.size() - 1).pages().get(0));
                return true;
            }
            @Override public void refused(@NonNull com.termux.app.controlbar.dock.edit.DockEdit.Result why) {
                heard.add("refused");
            }
        });
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0),
            button(DockButton.of(DockAct.key("tab")), 1), button(DockButton.of(DockAct.key("left")), 2));
        RectF from = new RectF(cell(0));
        touch(MotionEvent.ACTION_DOWN, from.centerX(), from.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 50, TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_MOVE, from.centerX() + from.width() * 0.6f, from.centerY());
        touch(MotionEvent.ACTION_MOVE, from.centerX() + from.width() * 1.1f, from.centerY());
        return from;
    }

    /** A window's mark or another front asks for the same Dock again: the button stays under the finger. */
    @Test public void aHeldButtonSlidAlongTheDockMovesOnceThoughTheFrontIsAskedAgain() {
        RectF from = carryEsc();
        bar.onFrontChanged();
        touch(MotionEvent.ACTION_MOVE, from.centerX() + from.width() * 1.2f, from.centerY());
        touch(MotionEvent.ACTION_UP, from.centerX() + from.width() * 1.2f, from.centerY());
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        assertEquals(Collections.singletonList(Arrays.asList(button(DockButton.of(DockAct.key("tab")), 0),
            button(DockButton.of(DockAct.key("esc")), 1), button(DockButton.of(DockAct.key("left")), 2))), moves);
        assertEquals("the press itself sent nothing", Collections.<String>emptyList(), sent);
    }

    @Test public void aCarryTakenAwayPutsTheButtonBackAndTheDockTakesTheNextTouch() {
        RectF from = carryEsc();
        touch(MotionEvent.ACTION_CANCEL, from.centerX(), from.centerY());
        tap(0);
        assertEquals(Collections.singletonList("key ESC"), sent);

        // The layouts change under the finger: what is left of that touch moves nothing.
        touch(MotionEvent.ACTION_DOWN, from.centerX(), from.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 50, TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_MOVE, from.centerX() + from.width(), from.centerY());
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("tab")), 0));
        touch(MotionEvent.ACTION_MOVE, from.centerX() + from.width() * 2f, from.centerY());
        touch(MotionEvent.ACTION_UP, from.centerX() + from.width() * 2f, from.centerY());
        assertEquals(Collections.<List<DockItem>>emptyList(), moves);
        tap(0);
        assertEquals(Arrays.asList("key ESC", "key TAB"), sent);
    }

    private RectF cell(int index) {
        return view.mButtonCells.get(index);
    }

    private void tap(int index) {
        RectF c = cell(index);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
    }

    /** A swipe on a button that the system takes away (its back gesture, say) leaves the navigation glyph at rest. */
    @Test public void aSwipeTakenAwayFromAButtonLetsTheNavigationGlyphGo() {
        bar.setSwipeNavigates(true);
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0),
            button(DockButton.of(DockAct.action("navigation")), 1));
        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_MOVE, c.centerX() + 20f, c.centerY());
        assertEquals(JoystickSteps.Dir.LEFT, view.navHeading());
        touch(MotionEvent.ACTION_CANCEL, c.centerX() + 20f, c.centerY());
        assertEquals(JoystickSteps.Dir.NONE, view.navHeading());
    }

    @Test
    public void aKeySequenceSendsItsKeysInTurnOnTapAndOnSwipeUp() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.keys(Arrays.asList("ctrl+b", "d")))
            .withUp(DockAct.keys(Arrays.asList("ctrl+b", "c"))), 0));
        tap(0);
        assertEquals(Arrays.asList("key CTRL b", "key d"), sent);
        sent.clear();
        RectF c = cell(0);
        float fire = 24f * activity.getResources().getDisplayMetrics().density;
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_MOVE, c.centerX(), c.centerY() - fire / 2f);
        touch(MotionEvent.ACTION_MOVE, c.centerX(), c.centerY() - fire - 2f);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY() - fire - 2f);
        assertEquals(Arrays.asList("key CTRL b", "key c"), sent);
    }

    @Test
    public void swipeUpSendsTheSecondKeyAndAShortSlideTheTap() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")).withUp(DockAct.key("tab")), 0));
        RectF c = cell(0);
        float fire = 24f * activity.getResources().getDisplayMetrics().density;
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_MOVE, c.centerX(), c.centerY() - fire / 2f);
        touch(MotionEvent.ACTION_MOVE, c.centerX(), c.centerY() - fire - 2f);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY() - fire - 2f);
        assertEquals(Collections.singletonList("key TAB"), sent);

        int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_MOVE, c.centerX(), c.centerY() - slop - 2f);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY() - slop - 2f);
        assertEquals(Arrays.asList("key TAB", "key ESC"), sent);
    }

    @Test
    public void sidewaysPastTheSlopSendsNothing() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0));
        RectF c = cell(0);
        int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        touch(MotionEvent.ACTION_MOVE, c.centerX() + slop + 4f, c.centerY());
        touch(MotionEvent.ACTION_UP, c.centerX() + slop + 4f, c.centerY());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void holdRepeatsAnArrowAndStopsOnUp() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("left")), 0));
        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout(), TimeUnit.MILLISECONDS);
        assertEquals(1, sent.size());
        ShadowLooper.idleMainLooper(80L * 3, TimeUnit.MILLISECONDS);
        assertEquals(4, sent.size());
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        assertEquals(4, sent.size());
        for (String s : sent) assertEquals("key LEFT", s);
    }

    @Test
    public void aModifierArmsIsSpentLocksAndReleases() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.modifier("ctrl")), 0),
            button(DockButton.of(DockAct.key("c")), 1));
        tap(0);
        assertEquals(ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));
        tap(1);
        assertEquals(Collections.singletonList("key c (ctrl)"), sent);
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));

        // Tap, tap again: armed and let go.
        tap(0);
        tap(0);
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));

        // Held: locked, and the next keys do not spend it; a tap releases it.
        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout(), TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
        tap(1);
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
        tap(0);
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));
    }

    @Test
    public void textIsTypedWithAndWithoutEnter() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.text("ls", true)), 0),
            button(DockButton.of(DockAct.text("ab", false)), 1));
        tap(0);
        assertEquals(Arrays.asList("key l", "key s", "key ENTER"), sent);
        sent.clear();
        tap(1);
        assertEquals(Arrays.asList("key a", "key b"), sent);
    }

    @Test
    public void aPressEndsWhenItsLayoutIsSwapped() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0));
        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        assertTrue(view.buttonPressActive());
        // Another layout comes in front under the finger, with a key where Esc stood.
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("f1")), 0));
        assertFalse(view.buttonPressActive());
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
        assertTrue(sent.isEmpty());
    }

    @Test
    public void aPressEndsWhenTheKeyboardOrTheTargetChanges() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("left")), 0));
        RectF c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout(), TimeUnit.MILLISECONDS);
        assertEquals(1, sent.size());
        bar.setTyping(true);
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
        assertEquals(1, sent.size());

        bar.setTyping(false);
        lay();
        c = cell(0);
        touch(MotionEvent.ACTION_DOWN, c.centerX(), c.centerY());
        // Another terminal takes the focus while the finger is down.
        bar.onKeyTargetMaybeChanged();
        ShadowLooper.idleMainLooper(1000L, TimeUnit.MILLISECONDS);
        touch(MotionEvent.ACTION_UP, c.centerX(), c.centerY());
        assertEquals(1, sent.size());
    }

    @Test
    public void actionsRunAsTheToolsRowAndAppsOpen() {
        showRow(DockRow.Show.ALWAYS,
            button(DockButton.of(DockAct.action(ControlBarToolOrder.id(ControlBarTool.SEARCH))), 0),
            button(DockButton.of(DockAct.action("pane.zoom")), 1),
            button(DockButton.of(DockAct.app(MAIL)), 2));
        // Search is the tool's own cell (its slide up and hold too), in the cell before the zoom.
        RectF zoom = cell(0);
        touch(MotionEvent.ACTION_DOWN, zoom.centerX() - zoom.width(), zoom.centerY());
        touch(MotionEvent.ACTION_UP, zoom.centerX() - zoom.width(), zoom.centerY());
        assertEquals(Collections.singletonList("search"), heard);
        tap(0);
        tap(1);
        assertEquals(Arrays.asList("key tool:pane.zoom", "app " + MAIL), sent);
    }

    @Test
    public void aDimmedKeySendsNothing() {
        target = false;
        bar.onKeyTargetMaybeChanged();
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0),
            button(DockButton.of(DockAct.modifier("ctrl")), 1),
            button(DockButton.of(DockAct.textField()), 2));
        tap(0);
        tap(1);
        tap(2);
        assertTrue(sent.isEmpty());
        assertEquals(ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));

        // The float takes the focus: the same key now goes.
        target = true;
        bar.onKeyTargetMaybeChanged();
        assertTrue(view.keyTarget());
        tap(0);
        assertEquals(Collections.singletonList("key ESC"), sent);
    }

    @Test
    public void aTypingRowOnHomeWithTheKeyboardUpTakesItsPress() {
        showRow(DockRow.Show.TYPING, button(DockButton.of(DockAct.key("f1")), 0));
        assertTrue(view.mButtonItems.isEmpty());
        bar.setTyping(true);
        view.setForm(ControlBarForm.ONE_ROW);
        view.setFold(1f);
        lay();
        assertEquals("f1", view.mButtonItems.get(0).button().tap().value());
        tap(0);
        assertEquals(Collections.singletonList("key F1"), sent);
    }

    @Test
    public void buttonsAreNodesWithTheirActions() {
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")).withUp(DockAct.key("tab")), 0),
            button(DockButton.of(DockAct.modifier("ctrl")), 1));
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        int esc = ControlBarView.BUTTON_BASE;
        int ctrl = ControlBarView.BUTTON_BASE + 1;
        assertEquals(esc, view.virtualViewAt(cell(0).centerX(), cell(0).centerY()));
        AccessibilityNodeInfo node = provider.createAccessibilityNodeInfo(esc);
        assertEquals("Esc", String.valueOf(node.getContentDescription()));
        assertTrue(node.isClickable());
        boolean second = false;
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getId() == ControlBarView.SECOND_KEY_ACTION) second = true;
        }
        assertTrue("the second key is an action of its own", second);

        assertTrue(provider.performAction(esc, AccessibilityNodeInfo.ACTION_CLICK, null));
        assertTrue(provider.performAction(esc, ControlBarView.SECOND_KEY_ACTION, null));
        assertEquals(Arrays.asList("key ESC", "key TAB"), sent);

        // A modifier: click arms, long click locks one that is armed too, and the node says which.
        assertTrue(provider.performAction(ctrl, AccessibilityNodeInfo.ACTION_CLICK, null));
        assertEquals(ExtraKeyModifiers.State.ARMED, modifiers.state(SpecialButton.CTRL));
        assertTrue(provider.performAction(ctrl, AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
        AccessibilityNodeInfo locked = provider.createAccessibilityNodeInfo(ctrl);
        assertTrue(locked.isLongClickable());
        assertEquals(activity.getString(com.termux.shared.R.string.a11y_special_key_latched_on),
            String.valueOf(androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(locked).getStateDescription()));
        assertFalse(provider.performAction(esc, AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
    }

    /** The label of {@code action} on node {@code id}, or null when the node does not offer it. */
    @Nullable
    private String offered(int id, int action) {
        AccessibilityNodeInfo node = view.getAccessibilityNodeProvider().createAccessibilityNodeInfo(id);
        for (AccessibilityNodeInfo.AccessibilityAction each : node.getActionList()) {
            if (each.getId() == action) return String.valueOf(each.getLabel());
        }
        return null;
    }

    /** What a screen reader's hold is goes by the kind of button: a modifier's keeps it on, any other says what it does. */
    @Test public void aScreenReadersHoldGoesByTheKindOfButton() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 400));
        bar.setHints(true);
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0),
            button(DockButton.of(DockAct.modifier("ctrl")), 1), button(DockButton.of(DockAct.key("left")), 2));
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        int esc = ControlBarView.BUTTON_BASE;
        int ctrl = esc + 1;
        int left = esc + 2;
        int hold = AccessibilityNodeInfo.ACTION_LONG_CLICK;
        String see = activity.getString(R.string.dock_hint_see);
        assertEquals(see, offered(esc, hold));
        assertEquals(see, offered(left, hold));
        assertEquals(activity.getString(R.string.dock_button_lock), offered(ctrl, hold));
        assertEquals("a modifier says it beside its hold", see, offered(ctrl, ControlBarView.HINT_ACTION));

        // Asked for, the card stays until it is closed, and offers nothing that needs a finger.
        assertTrue(provider.performAction(left, hold, null));
        ShadowLooper.idleMainLooper(2 * DockHintCard.STAY_MS, TimeUnit.MILLISECONDS);
        assertEquals(activity.getString(R.string.dock_hint_edit), String.valueOf(bar.hintForTest().row));
        assertFalse(bar.hintForTest().holds);

        assertTrue(provider.performAction(ctrl, ControlBarView.HINT_ACTION, null));
        assertEquals(activity.getString(R.string.dock_hint_keep_on), String.valueOf(bar.hintForTest().row));
        assertEquals("asking changes nothing", ExtraKeyModifiers.State.OFF, modifiers.state(SpecialButton.CTRL));
        // The keyboard comes, and the Dock goes up on it: the card would be left by no button.
        bar.setTyping(true);
        assertNull(bar.hintForTest());
        assertTrue(provider.performAction(ctrl, hold, null));
        assertEquals(ExtraKeyModifiers.State.LOCKED, modifiers.state(SpecialButton.CTRL));
        assertTrue("nothing was sent", sent.isEmpty());

        // With nothing to act on, a modifier's hold can only say when it works.
        target = false;
        bar.onFrontChanged();
        lay();
        assertEquals(see, offered(ctrl, hold));
        assertTrue(provider.performAction(ctrl, hold, null));
        assertEquals(activity.getString(R.string.dock_hint_no_target), String.valueOf(bar.hintForTest().line));
        assertFalse("its row is Edit Dock, not Keep it on", bar.hintForTest().locks);
    }

    /** An asked card stays until it is closed, but never over a Dock that has moved on. */
    @Test public void anAskedCardGoesWithTheNextActionAndWithAnotherFront() {
        activity.addContentView(view, new android.view.ViewGroup.LayoutParams(388, 400));
        bar.setHints(true);
        showRow(DockRow.Show.ALWAYS, button(DockButton.of(DockAct.key("esc")), 0),
            button(DockButton.of(DockAct.key("left")), 1));
        AccessibilityNodeProvider provider = view.getAccessibilityNodeProvider();
        int esc = ControlBarView.BUTTON_BASE;
        int hold = AccessibilityNodeInfo.ACTION_LONG_CLICK;
        assertTrue(provider.performAction(esc + 1, hold, null));
        assertNotNull(bar.hintForTest());
        assertTrue(provider.performAction(esc, AccessibilityNodeInfo.ACTION_CLICK, null));
        assertNull(bar.hintForTest());
        assertEquals(Collections.singletonList("key ESC"), sent);

        assertTrue(provider.performAction(esc + 1, hold, null));
        inFront = Place.workspace(1);
        bar.onFrontChanged();
        assertNull(bar.hintForTest());
    }

    private Place inFront = Place.home(0);

    private final class FakeDesktop implements ControlBar.Desktop {
        @Override public void setFrontListener(@Nullable TilingDesktop.FrontListener listener) { }
        @NonNull @Override public Place front() { return inFront; }
        @NonNull @Override public List<TilingPane> frontPanes() { return Collections.emptyList(); }
        @Nullable @Override public TilingPane frontMainPane() { return null; }
        @Override public long frontFocusedPaneId() { return -1; }
        @Override public boolean focusPane(long paneId) { return true; }
        @Override public void split() { }
        @Override public void newTerminal() { heard.add("new terminal"); }
        @Override public boolean toggleFrontKeyboard() { return false; }
        @Override public boolean toggleFrontMouseMode() { return false; }
        @Override public boolean frontFullScreen() { return false; }
        @Override public boolean setFrontFullScreen(boolean value) { return false; }
    }

    private final class FakeHost implements ControlBar.Host {
        @Override public int homePageCount() { return 1; }
        @Override public int homePageInFront() { return 0; }
        @Override public void showHomePage(int page) { }
        @NonNull @Override public List<ControlBarView.PinnedApp> pinnedApps() { return Collections.emptyList(); }
        @Override public void openPinnedApp(int index) { }
        @Override public void holdPinnedApp(int index, @NonNull View anchor) { }
        @Override public void openSearch() { heard.add("search"); }
        @Override public void openDrawer() { }
        @Override public void openOverview() { }
        @Override public boolean drawerToolShown() { return false; }
        @Nullable @Override public Drawable glass(float radiusPx, @NonNull View anchor) { return null; }
        @Override public float cornerRadiusPx() { return 0f; }
        @Override public int ink() { return 0xFFFFFFFF; }
        @Override public int accent() { return 0xFF00FF00; }
    }
}
