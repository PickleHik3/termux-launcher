package com.termux.app.controlbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;

import com.termux.app.controlbar.dock.model.ControlBarTool;
import com.termux.app.controlbar.dock.model.DockBlock;
import com.termux.app.controlbar.dock.model.DockItem;
import com.termux.app.controlbar.dock.model.DockLayout;
import com.termux.app.controlbar.dock.model.DockRow;
import com.termux.app.launcher.items.ItemTarget;
import com.termux.app.launcher.items.Payload;
import com.termux.app.launcher.model.AppRef;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Trmx's App deck as the dock: a pinned app lifted by a hold and a move, and apps put down on it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = Build.VERSION_CODES.P, application = Application.class, qualifiers = "w400dp-h800dp-mdpi")
public class ControlBarDeckCarryTest {

    private static final int WIDTH = 360;
    private static final int HEIGHT = 120;
    private final List<String> heard = new ArrayList<>();
    private ControlBarView view;
    private long t;
    /** Whether the pins offer to join a carry held on Home. */
    private boolean pickable;

    @Before public void setUp() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ControlBarView(activity, new ControlBarView.Listener() {
            @Override public void onMark(int index) { heard.add("mark " + index); }
            @Override public void onTool(@NonNull ControlBarTool tool) { heard.add("tool " + tool); }
            @Override public void onPinnedApp(int index) { heard.add("app " + index); }
            @Override public void onPinnedAppHeld(int index, @NonNull android.graphics.Rect cell) {
                heard.add("held " + index);
            }
            @Override public boolean onPinnedAppLift(int index, @NonNull Drawable picture, int sizePx,
                                                     float dx, float dy, float rawX, float rawY) {
                heard.add("lift " + index);
                return true;
            }
            @Override public void onPinnedAppCarry(float rawX, float rawY) { heard.add("carry"); }
            @Override public void onPinnedAppCarryEnd(float rawX, float rawY, boolean canceled) {
                heard.add("end " + (canceled ? "cancel" : "release"));
            }
            @Override public boolean pinPickable(int index) { return pickable; }
            @Override public boolean onPinAction(int index, int action) {
                heard.add("action " + index + " " + action);
                return true;
            }
            @NonNull @Override public ItemTarget.Dropped onDeckDrop(@NonNull Payload p,
                                                                    @NonNull ItemTarget.Landing landing) {
                String what = p instanceof Payload.App ? ((Payload.App) p).app.packageName
                    : p.kind().toString().toLowerCase(java.util.Locale.ROOT);
                heard.add(landing.kind.toString().toLowerCase(java.util.Locale.ROOT) + " " + what
                    + " at " + landing.index);
                return ItemTarget.Dropped.taken(null);
            }
        });
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            apps.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        }
        view.setPinnedApps(apps);
        DockTestRows.setRows(view, ControlBarRows.of(ControlBarFront.home(3, 0)));
        activity.setContentView(view, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        view.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, WIDTH, HEIGHT);
        t = SystemClock.uptimeMillis();
    }

    private AppDeckLayout.Geometry deck() {
        return view.deckGeometry();
    }

    /** Slot {@code slot}'s point {@code across} of the way over it, in view x. */
    private float slotX(int slot, float across) {
        return deck().slotLeft(slot) + deck().targetPx * across;
    }

    private void touch(int action, float x, float y, long at) {
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, x, y, 0));
    }

    private void idle(long ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private float rawX(float x) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[0] + x;
    }

    private float rawY(float y) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[1] + view.contentTopPx() + y;
    }

    private void holdIcon(int slot) {
        touch(MotionEvent.ACTION_DOWN, slotX(slot, 0.5f), deck().iconCentreY, 0);
        idle(ViewConfiguration.getLongPressTimeout() + 50L);
    }

    @Test public void aHoldOpensTheMenuAndAMoveThenLiftsThePinAndCarriesIt() {
        holdIcon(1);
        assertEquals(Arrays.asList("held 1"), heard);
        float y = deck().iconCentreY;
        touch(MotionEvent.ACTION_MOVE, slotX(1, 0.5f) + 60f, y, 700L);
        touch(MotionEvent.ACTION_MOVE, slotX(1, 0.5f) + 90f, y, 720L);
        touch(MotionEvent.ACTION_UP, slotX(1, 0.5f) + 90f, y, 740L);
        assertEquals(Arrays.asList("held 1", "lift 1", "carry", "end release"), heard);
    }

    @Test public void aHoldWithoutAMoveLeavesTheMenuAndLiftsNothing() {
        holdIcon(2);
        touch(MotionEvent.ACTION_MOVE, slotX(2, 0.5f) + 1f, deck().iconCentreY, 700L);
        touch(MotionEvent.ACTION_UP, slotX(2, 0.5f) + 1f, deck().iconCentreY, 740L);
        assertEquals(Arrays.asList("held 2"), heard);
    }

    @Test public void aCancelledCarryEndsAsACancel() {
        holdIcon(0);
        touch(MotionEvent.ACTION_MOVE, slotX(0, 0.5f) + 60f, deck().iconCentreY, 700L);
        touch(MotionEvent.ACTION_CANCEL, slotX(0, 0.5f) + 60f, deck().iconCentreY, 720L);
        assertEquals(Arrays.asList("held 0", "lift 0", "end cancel"), heard);
    }

    private static final Payload PROBE = new Payload.App(new AppRef("pkg.probe", "pkg.probe.Main"));

    /** An app carried over the deck at ({@code rawX}, {@code rawY}), as Home drives it. */
    private boolean hoverApp(float rawX, float rawY) {
        return view.deckTarget().hover(PROBE, rawX, rawY);
    }

    /** {@code app} let go over the deck: {@code drop(p, landing(p, x, y))}. */
    private boolean dropApp(@NonNull AppRef app, float rawX, float rawY) {
        Payload p = new Payload.App(app);
        ItemTarget.Landing landing = view.deckTarget().landing(p, rawX, rawY);
        return landing != null && view.deckTarget().drop(p, landing).taken;
    }

    @Test public void aFolderOrAStackLandsInTheGapAndScreenReadersAppend() {
        float y = rawY(deck().iconCentreY);
        Payload folder = new Payload.Folder(
            new com.termux.app.launcher.model.PinnedFolderItem("f", "F"));
        ItemTarget.Landing landing = view.deckTarget().landing(folder, rawX(slotX(1, 0.75f)), y);
        assertEquals(ItemTarget.Landing.insert(2), landing);
        Payload stack = new Payload.Stack(Arrays.asList(PROBE, folder,
            new Payload.Widget(7)));
        assertEquals(ItemTarget.Landing.insert(2),
            view.deckTarget().landing(stack, rawX(slotX(1, 0.75f)), y));
        assertEquals(ItemTarget.Landing.append(), view.deckTarget().landingAt(stack));
        assertFalse("a widget alone is not the deck's",
            view.deckTarget().hover(new Payload.Widget(7), rawX(slotX(1, 0.75f)), y));
    }

    @Test public void anAppFromHomeIsPinnedInTheSlotUnderTheFinger() {
        float y = rawY(deck().iconCentreY);
        assertTrue(view.overDeck(rawX(slotX(1, 0.75f)), y));
        assertTrue(hoverApp(rawX(slotX(1, 0.75f)), y));
        assertTrue(dropApp(new AppRef("pkg.new", "pkg.new.Main"), rawX(slotX(1, 0.75f)), y));
        assertEquals(Arrays.asList("insert pkg.new at 2"), heard);
    }

    /** A platform drag event as the system hands it to a view, at view point (x, y). */
    private static android.view.DragEvent dragEvent(int action, float x, float y, Object local) {
        try {
            Class<?> permissions = Class.forName("com.android.internal.view.IDragAndDropPermissions");
            return org.robolectric.util.ReflectionHelpers.callStaticMethod(android.view.DragEvent.class,
                "obtain",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, action),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, x),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class, y),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Object.class, local),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(
                    android.content.ClipDescription.class, null),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(
                    android.content.ClipData.class, null),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(permissions, null),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(boolean.class, false));
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    @Test public void anAppFromTheDrawerLetGoOnTheBarIsPinnedThere() {
        // The drawer handed its drag to Home; Home follows it as WidgetPaneController does, driving
        // the deck through dockDrop(). Over the bar the platform tells only the bar where the
        // finger is, so the bar must pass every point and the release on.
        com.termux.app.launcher.widget.HomeAppDrop drop = new com.termux.app.launcher.widget.HomeAppDrop(
            new AppRef("pkg.drawer", "pkg.drawer.Main"), "Drawer app", new ColorDrawable(0xFF000000), 48);
        drop.follow(new com.termux.app.launcher.widget.HomeAppDrop.Follower() {
            @Override public void moveTo(float rawX, float rawY) {
                heard.add("over " + hoverApp(rawX, rawY));
            }
            @Override public boolean releaseAt(float rawX, float rawY) {
                return dropApp(drop.app, rawX, rawY);
            }
        });
        float x = slotX(1, 0.75f);
        float y = view.contentTopPx() + deck().iconCentreY;
        assertTrue(view.dispatchDragEvent(dragEvent(android.view.DragEvent.ACTION_DRAG_STARTED, x, y, drop)));
        assertTrue(view.dispatchDragEvent(dragEvent(android.view.DragEvent.ACTION_DRAG_LOCATION, x, y, drop)));
        assertTrue(view.dispatchDragEvent(dragEvent(android.view.DragEvent.ACTION_DROP, x, y, drop)));
        assertEquals(Arrays.asList("over true", "insert pkg.drawer at 2"), heard);
    }

    @Test public void farAboveTheDeckIsHomesNotTheDecks() {
        float y = rawY(deck().deckTop) - 200f;
        assertFalse(view.overDeck(rawX(slotX(1, 0.5f)), y));
        assertFalse(hoverApp(rawX(slotX(1, 0.5f)), y));
    }

    @Test public void theIconsPartAroundTheGapOnceTheFingerSettles() {
        float y = rawY(deck().iconCentreY);
        hoverApp(rawX(slotX(1, 0.75f)), y);
        idle(com.termux.app.launcher.items.carry.DockReorderPolicy.PART_HOVER_MS + 400L);
        assertEquals(0f, view.deckShift(1), 1e-3f);
        assertEquals(deck().targetPx, view.deckShift(2), 1e-3f);
        view.deckTarget().leave();
        idle(400L);
        assertEquals(0f, view.deckShift(2), 1e-3f);
    }

    @Test public void aLiftedPinIsHiddenAndLandsWhereItIsLetGoAlongItsPage() {
        view.beginLift(0);
        assertTrue(view.deckHidden(0));
        int to = view.releaseLifted(rawX(slotX(3, 0.75f)), rawY(deck().iconCentreY));
        assertEquals(3, to);
        view.endDeckCarry();
        assertFalse(view.deckHidden(0));
    }

    @Test public void aLiftedPinLetGoOnItsOwnSlotStays() {
        view.beginLift(2);
        assertEquals(-1, view.releaseLifted(rawX(slotX(2, 0.5f)), rawY(deck().iconCentreY)));
        view.endDeckCarry();
    }

    /** A two-finger event: the carrying finger (id 0) at ({@code x0}, {@code y}), the other (id 1) at {@code x1}. */
    private void touch2(int action, float x0, float x1, float y, long at) {
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[2];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[2];
        for (int i = 0; i < 2; i++) {
            props[i] = new MotionEvent.PointerProperties();
            props[i].id = i;
            props[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            coords[i] = new MotionEvent.PointerCoords();
            coords[i].x = i == 0 ? x0 : x1;
            coords[i].y = y;
        }
        view.onTouchEvent(MotionEvent.obtain(t, t + at, action, 2, props, coords, 0, 0, 1f, 1f, 0, 0,
            0, 0));
    }

    private static int pointer(int action, int index) {
        return action | (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
    }

    @Test public void aSecondFingersSwipeTurnsTheDeckUnderACarriedPin() {
        assertTrue(deck().pages > 1);
        holdIcon(1);
        float y = deck().iconCentreY;
        float x = slotX(1, 0.5f);
        touch(MotionEvent.ACTION_MOVE, x + 60f, y, 700L);
        touch2(pointer(MotionEvent.ACTION_POINTER_DOWN, 1), x + 60f, 300f, y, 720L);
        touch2(MotionEvent.ACTION_MOVE, x + 60f, 200f, y, 740L);
        touch2(pointer(MotionEvent.ACTION_POINTER_UP, 1), x + 60f, 100f, y, 760L);
        assertEquals(1, view.appPage());
        assertEquals(Arrays.asList("held 1", "lift 1", "carry"), heard);
        touch(MotionEvent.ACTION_UP, x + 60f, y, 800L);
        assertEquals(Arrays.asList("held 1", "lift 1", "carry", "end release"), heard);
    }

    @Test public void theCarryingFingerLiftingFirstLetsThePinGo() {
        holdIcon(1);
        float y = deck().iconCentreY;
        float x = slotX(1, 0.5f);
        touch(MotionEvent.ACTION_MOVE, x + 60f, y, 700L);
        touch2(pointer(MotionEvent.ACTION_POINTER_DOWN, 1), x + 60f, 300f, y, 720L);
        touch2(pointer(MotionEvent.ACTION_POINTER_UP, 0), x + 60f, 300f, y, 740L);
        assertEquals(Arrays.asList("held 1", "lift 1", "end release"), heard);
        // The finger left behind does nothing: no tap, no page swipe.
        touch(MotionEvent.ACTION_MOVE, 100f, y, 760L);
        touch(MotionEvent.ACTION_UP, 100f, y, 780L);
        assertEquals(Arrays.asList("held 1", "lift 1", "end release"), heard);
        assertEquals(0, view.appPage());
    }

    private List<CharSequence> actionLabels(int id) {
        androidx.core.view.accessibility.AccessibilityNodeInfoCompat node =
            androidx.core.view.accessibility.AccessibilityNodeInfoCompat.obtain();
        view.populateMarkNodeForTest(id, node);
        List<CharSequence> labels = new ArrayList<>();
        for (androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat a
                : node.getActionList()) {
            if (a.getId() >= ControlBarView.PIN_ACTION_BASE) labels.add(a.getLabel());
        }
        return labels;
    }

    /** These pins have no catalogue entry, so Home has nothing to take: no Move to Home. */
    @Test public void eachPinOffersTheMovesADragMakes() {
        assertEquals(Arrays.asList("Move right", "Remove from dock"),
            actionLabels(ControlBarView.APP_BASE));
        assertEquals(Arrays.asList("Move left", "Move right", "Remove from dock"),
            actionLabels(ControlBarView.APP_BASE + 1));
    }

    /** A short deck spreads one cell an app; an app carried in from Home opens one more to land in. */
    @Test public void anAppCarriedOverAShortDeckOpensOneMoreCellAndClosesItOnLeaving() {
        List<ControlBarView.PinnedApp> three = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            three.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        }
        view.setPinnedApps(three);
        assertEquals(3, deck().cells);
        float spread = deck().targetPx;
        float y = rawY(deck().iconCentreY);
        assertTrue(hoverApp(rawX(slotX(1, 0.6f)), y));
        assertEquals(4, deck().cells);
        assertTrue(deck().targetPx < spread);
        idle(com.termux.app.launcher.items.carry.DockReorderPolicy.PART_HOVER_MS + 400L);
        // The finger is at the start of the third of four cells now: the last icon parts into the new one.
        assertEquals(deck().targetPx, view.deckShift(2), 1e-3f);
        assertTrue(deck().slotLeft(3) + deck().targetPx <= deck().deckRight + 1e-3f);
        view.deckTarget().leave();
        assertEquals(3, deck().cells);
        assertEquals(spread, deck().targetPx, 1e-3f);
    }

    private void pins(int count) {
        List<ControlBarView.PinnedApp> some = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            some.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "App " + i, "app" + i));
        }
        view.setPinnedApps(some);
    }

    /** The cell opening and closing moves every pin's place: the pins slide there and never jump. */
    @Test public void aCellOpenedForACarriedAppMovesNoPinAtOnce() {
        pins(3);
        float[] before = view.pinDrawnAt(0);
        assertTrue(hoverApp(rawX(slotX(1, 0.6f)), rawY(deck().iconCentreY)));
        assertArrayEquals(before, view.pinDrawnAt(0), 1e-2f);
        idle(com.termux.app.launcher.items.carry.DockReorderPolicy.SLIDE_MS + 50L);
        float[] open = view.pinDrawnAt(0);
        assertTrue("it stands in its narrower slot", open[0] < before[0] - 1f);
        view.deckTarget().leave();
        assertArrayEquals(open, view.pinDrawnAt(0), 1e-2f);
        idle(com.termux.app.launcher.items.carry.DockReorderPolicy.SLIDE_MS + 50L);
        assertArrayEquals(before, view.pinDrawnAt(0), 1e-2f);
    }

    /** A pinned item two lines tall with one row full: a carried app opens the second, and the first slides up to its line. */
    @Test public void aSecondRowOpenedForACarriedAppMovesNoPinAtOnce() {
        view.setButtonRows(DockButtonRows.of(DockLayout.of(Arrays.asList(
            DockRow.of(DockRow.Show.ALWAYS, true,
                Arrays.asList(DockItem.block(
                    DockBlock.PINNED_APPS, 0,
                    DockLayout.UNITS).withHeight(2))).withLines(2))),
            ControlBarPlacement.Place.HOME));
        int full = 1;
        for (pins(full); deck().rowsShown == 1 && full < 12; pins(full)) full++;
        pins(full - 1);
        assertEquals(1, deck().rowsShown);
        float[] before = view.pinDrawnAt(0);
        assertTrue(hoverApp(rawX(slotX(0, 0.9f)), rawY(before[1])));
        assertEquals(2, deck().rowsShown);
        assertArrayEquals(before, view.pinDrawnAt(0), 1e-2f);
        idle(com.termux.app.launcher.items.carry.DockReorderPolicy.SLIDE_MS + 50L);
        assertTrue("it stands in the upper row", view.pinDrawnAt(0)[1] < before[1] - 1f);
    }

    @Test public void whileHomeCarriesAnIconEachPinOffersToJoinIt() {
        pickable = true;
        assertEquals(Arrays.asList("Move right", "Remove from dock", "Add to moving items"),
            actionLabels(ControlBarView.APP_BASE));
        assertTrue(view.performNodeActionForTest(ControlBarView.APP_BASE,
            ControlBarView.PIN_ACTION_BASE + ControlBarView.Listener.PIN_ADD_TO_MOVING));
        assertEquals(Arrays.asList("action 0 4"), heard);
    }

    /** Twelve folder tiles: pins with a store key, as the deck's picks and places need. */
    private void keyedPins(boolean reversed) {
        List<ControlBarView.PinnedApp> apps = new ArrayList<>();
        for (int n = 0; n < 12; n++) {
            int i = reversed ? 11 - n : n;
            apps.add(new ControlBarView.PinnedApp(new ColorDrawable(0xFF336699), "F " + i, null,
                null, "f" + i));
        }
        view.setPinnedApps(apps);
    }

    @Test public void aPickedPinShowsEmptyInItsPlaceUntilItIsShownAgain() {
        keyedPins(false);
        String key = view.pinnedKey(2);
        assertNotNull(key);
        view.setPinPicked(key, true);
        assertTrue(view.deckPicked(2));
        assertFalse(view.deckPicked(1));
        // The pins change under the pick: the empty place follows the pin, not the index.
        keyedPins(true);
        assertFalse(view.deckPicked(2));
        assertTrue(view.deckPicked(9));
        view.setPinPicked(key, false);
        assertFalse(view.deckPicked(9));
    }

    @Test public void aLiftedPinsPlaceIsItsSlotOnScreen() {
        keyedPins(false);
        android.graphics.Rect place = new android.graphics.Rect();
        assertTrue(view.pinPlaceOnScreen(view.pinnedKey(0), place));
        assertFalse(place.isEmpty());
        assertEquals(place.width(), place.height());
        assertFalse(view.pinPlaceOnScreen("nothing", place));
    }

    @Test public void aDragThatIsNotAnAppFromTheDrawerIsNotTheBars() {
        assertFalse(view.dispatchDragEvent(dragEvent(android.view.DragEvent.ACTION_DRAG_STARTED,
            10f, 10f, "something else")));
    }
}
